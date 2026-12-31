package org.openreferee.review;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.review.BulkAssignmentDtos.BulkAssignmentDto;
import org.openreferee.review.BulkAssignmentDtos.BulkAssignmentRequest;
import org.openreferee.review.BulkAssignmentDtos.PaperPlanDto;
import org.openreferee.review.BulkAssignmentDtos.ProposedReviewerDto;
import org.openreferee.review.BulkAssignmentDtos.ReviewerLoadDto;
import org.openreferee.security.AccessService;
import org.openreferee.security.AppUserPrincipal;
import org.openreferee.submission.Submission;
import org.openreferee.submission.SubmissionAccess;
import org.openreferee.submission.SubmissionRepository;
import org.openreferee.submission.SubmissionService;
import org.openreferee.submission.SubmissionStatus;
import org.openreferee.user.AppUser;
import org.openreferee.user.AppUserRepository;
import org.openreferee.user.UserService;
import org.openreferee.venue.RoleAssignment;
import org.openreferee.venue.RoleAssignmentRepository;
import org.openreferee.venue.Track;
import org.openreferee.venue.TrackRepository;
import org.openreferee.venue.VenueRole;
import org.openreferee.venue.VenueService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Assigns reviewers to many papers at once, as conferences need. Papers with the fewest eligible
 * reviewers are staffed first, and each slot goes to the eligible reviewer with the fewest open
 * requests in the venue. Nobody conflicted, or already invited to the paper's round, is chosen.
 * Running it again tops papers up to the target rather than adding more.
 */
@Service
public class BulkAssignmentService {

    private static final Set<SubmissionStatus> READY =
            EnumSet.of(SubmissionStatus.SUBMITTED, SubmissionStatus.SCREENING, SubmissionStatus.UNDER_REVIEW);
    private static final Set<AssignmentStatus> OPEN = EnumSet.of(AssignmentStatus.INVITED, AssignmentStatus.ACCEPTED);
    private static final Set<AssignmentStatus> COUNTING =
            EnumSet.of(AssignmentStatus.INVITED, AssignmentStatus.ACCEPTED, AssignmentStatus.SUBMITTED);

    private final ReviewService reviews;
    private final ReviewRoundRepository rounds;
    private final ReviewAssignmentRepository assignments;
    private final SubmissionRepository submissionRepository;
    private final SubmissionService submissions;
    private final SubmissionAccess submissionAccess;
    private final RoleAssignmentRepository roles;
    private final AppUserRepository users;
    private final UserService userService;
    private final TrackRepository tracks;
    private final VenueService venues;
    private final AccessService access;
    private final AuditService audit;

    public BulkAssignmentService(
            ReviewService reviews,
            ReviewRoundRepository rounds,
            ReviewAssignmentRepository assignments,
            SubmissionRepository submissionRepository,
            SubmissionService submissions,
            SubmissionAccess submissionAccess,
            RoleAssignmentRepository roles,
            AppUserRepository users,
            UserService userService,
            TrackRepository tracks,
            VenueService venues,
            AccessService access,
            AuditService audit) {
        this.reviews = reviews;
        this.rounds = rounds;
        this.assignments = assignments;
        this.submissionRepository = submissionRepository;
        this.submissions = submissions;
        this.submissionAccess = submissionAccess;
        this.roles = roles;
        this.users = users;
        this.userService = userService;
        this.tracks = tracks;
        this.venues = venues;
        this.access = access;
        this.audit = audit;
    }

    /** One paper's working state while planning. */
    private static final class Slot {
        final Submission submission;
        ReviewRound round;
        String skipped;
        int existing;
        int need;
        List<AppUser> eligible = List.of();
        final List<AppUser> picked = new ArrayList<>();

        Slot(Submission submission) {
            this.submission = submission;
        }
    }

    @Transactional
    public BulkAssignmentDto assign(long venueId, BulkAssignmentRequest req) {
        venues.get(venueId);
        AppUserPrincipal actor = access.requireVenueRole(venueId, "assign reviewers in bulk", VenueRole.EDITOR);
        int target = req.reviewersPerPaper();
        boolean apply = Boolean.TRUE.equals(req.apply());
        if (apply && req.dueAt() != null) {
            ReviewService.checkFuture(req.dueAt());
        }

        List<AppUser> pool = pool(venueId, req.reviewerEmails());
        Map<Long, Integer> load = new HashMap<>();
        pool.forEach(u -> load.put(u.getId(), 0));
        for (Object[] row : assignments.countOpenByReviewer(venueId, OPEN)) {
            load.computeIfPresent((Long) row[0], (k, v) -> ((Long) row[1]).intValue());
        }
        Map<Long, Integer> before = new HashMap<>(load);

        List<Slot> slots = papers(venueId, req).stream().map(Slot::new).toList();
        for (Slot slot : slots) {
            plan(slot, actor, pool, target);
        }
        slots.stream()
                .filter(slot -> slot.skipped == null && slot.need > 0)
                .sorted(Comparator.comparingInt((Slot slot) -> slot.eligible.size())
                        .thenComparing(slot -> slot.submission.getId()))
                .forEach(slot -> slot.eligible.stream()
                        .sorted(Comparator.comparingInt((AppUser u) -> load.get(u.getId())).thenComparing(AppUser::getId))
                        .limit(slot.need)
                        .forEach(u -> {
                            slot.picked.add(u);
                            load.merge(u.getId(), 1, Integer::sum);
                        }));

        if (apply) {
            int invited = 0;
            for (Slot slot : slots) {
                if (slot.picked.isEmpty()) continue;
                Submission s = slot.submission;
                ReviewRound round = slot.round != null ? slot.round : reviews.openRoundFor(s);
                Instant due = req.dueAt() != null ? req.dueAt() : reviews.defaultDue(s);
                for (AppUser reviewer : slot.picked) {
                    reviews.createInvitation(round, s, reviewer, due, actor.id());
                    invited++;
                }
            }
            audit.record(AuditAction.BULK_ASSIGNMENT, venueId, "VENUE", venueId,
                    Map.of("papers", slots.size(), "invitations", invited, "reviewersPerPaper", target));
        }
        return new BulkAssignmentDto(apply, slots.stream().map(this::toDto).toList(),
                pool.stream()
                        .map(u -> new ReviewerLoadDto(u.getId(), u.getDisplayName(), u.getEmail(), before.get(u.getId()),
                                load.get(u.getId())))
                        .toList());
    }

    private void plan(Slot slot, AppUserPrincipal actor, List<AppUser> pool, int target) {
        Submission s = slot.submission;
        if (!READY.contains(s.getStatus())) {
            slot.skipped = "Not ready for review (" + s.getStatus().name().toLowerCase().replace('_', ' ') + ")";
            return;
        }
        if (submissionAccess.hasConflict(s, actor)) {
            slot.skipped = "You have a conflict of interest with this paper";
            return;
        }
        slot.round = rounds.findBySubmissionIdAndClosedAtIsNull(s.getId()).orElse(null);
        if (slot.round == null && !reviews.canStartRound(s)) {
            slot.skipped = "Cannot be sent to review now";
            return;
        }
        List<ReviewAssignment> inRound = slot.round == null ? List.of() : assignments.findByRoundId(slot.round.getId());
        Set<Long> alreadyAsked = inRound.stream().map(ReviewAssignment::getReviewerId).collect(Collectors.toSet());
        slot.existing = (int) inRound.stream().filter(a -> COUNTING.contains(a.getStatus())).count();
        slot.need = Math.max(0, target - slot.existing);
        slot.eligible = pool.stream()
                .filter(u -> !alreadyAsked.contains(u.getId()))
                .filter(u -> !submissionAccess.hasConflict(s, u.getId(), u.getEmail()))
                .toList();
    }

    private List<AppUser> pool(long venueId, List<String> emails) {
        List<AppUser> found = emails == null || emails.isEmpty()
                ? users.findAllById(roles.findByVenueIdAndRole(venueId, VenueRole.REVIEWER).stream()
                        .map(RoleAssignment::getUserId)
                        .toList())
                : emails.stream().map(userService::getByEmail).toList();
        Map<Long, AppUser> unique = new LinkedHashMap<>();
        found.stream().filter(AppUser::isEnabled).sorted(Comparator.comparing(AppUser::getId))
                .forEach(u -> unique.putIfAbsent(u.getId(), u));
        return List.copyOf(unique.values());
    }

    private List<Submission> papers(long venueId, BulkAssignmentRequest req) {
        List<Submission> list = req.submissionIds() == null || req.submissionIds().isEmpty()
                ? submissionRepository.findByVenueIdAndStatusIn(venueId, READY)
                : submissionRepository.findByIdInAndVenueId(req.submissionIds(), venueId);
        return list.stream()
                .filter(s -> req.trackId() == null || req.trackId().equals(s.getTrackId()))
                .sorted(Comparator.comparing(Submission::getId))
                .toList();
    }

    private PaperPlanDto toDto(Slot slot) {
        Submission s = slot.submission;
        String track = s.getTrackId() == null ? null : tracks.findById(s.getTrackId()).map(Track::getName).orElse(null);
        return new PaperPlanDto(s.getId(), submissions.currentVersion(s).getTitle(), track, slot.existing,
                slot.picked.stream().map(u -> new ProposedReviewerDto(u.getId(), u.getDisplayName(), u.getEmail())).toList(),
                slot.skipped == null ? slot.need - slot.picked.size() : 0, slot.skipped);
    }
}
