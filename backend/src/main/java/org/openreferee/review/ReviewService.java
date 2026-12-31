package org.openreferee.review;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.common.Errors;
import org.openreferee.notification.NotificationKind;
import org.openreferee.notification.NotificationService;
import org.openreferee.review.ReviewDtos.AssignmentSummaryDto;
import org.openreferee.review.ReviewDtos.EditorAssignmentDto;
import org.openreferee.review.ReviewDtos.ReviewDto;
import org.openreferee.review.ReviewDtos.ReviewRequest;
import org.openreferee.review.ReviewDtos.ReviewerAssignmentDto;
import org.openreferee.review.ReviewDtos.RoundDto;
import org.openreferee.review.ReviewDtos.RoundsDto;
import org.openreferee.security.AccessService;
import org.openreferee.security.AppUserPrincipal;
import org.openreferee.submission.AuthorRepository;
import org.openreferee.submission.ConflictService;
import org.openreferee.submission.ConflictSource;
import org.openreferee.submission.PaperVersion;
import org.openreferee.submission.Submission;
import org.openreferee.submission.SubmissionAccess;
import org.openreferee.submission.SubmissionDtos.AuthorDto;
import org.openreferee.submission.SubmissionService;
import org.openreferee.submission.SubmissionStatus;
import org.openreferee.user.AppUser;
import org.openreferee.user.AppUserRepository;
import org.openreferee.user.UserService;
import org.openreferee.venue.ReviewCriterion;
import org.openreferee.venue.Venue;
import org.openreferee.venue.VenueAnonymity;
import org.openreferee.venue.VenueRole;
import org.openreferee.venue.VenueService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Review rounds, reviewer invitations and deadlines, and the reviews themselves. */
@Service
public class ReviewService {

    private final ReviewRoundRepository rounds;
    private final ReviewAssignmentRepository assignments;
    private final ReviewRepository reviews;
    private final SubmissionService submissions;
    private final SubmissionAccess submissionAccess;
    private final ConflictService conflicts;
    private final AuthorRepository authors;
    private final VenueService venues;
    private final UserService userService;
    private final AppUserRepository users;
    private final AccessService access;
    private final AuditService audit;
    private final NotificationService notifications;

    public ReviewService(
            ReviewRoundRepository rounds,
            ReviewAssignmentRepository assignments,
            ReviewRepository reviews,
            SubmissionService submissions,
            SubmissionAccess submissionAccess,
            ConflictService conflicts,
            AuthorRepository authors,
            VenueService venues,
            UserService userService,
            AppUserRepository users,
            AccessService access,
            AuditService audit,
            NotificationService notifications) {
        this.rounds = rounds;
        this.assignments = assignments;
        this.reviews = reviews;
        this.submissions = submissions;
        this.submissionAccess = submissionAccess;
        this.conflicts = conflicts;
        this.authors = authors;
        this.venues = venues;
        this.userService = userService;
        this.users = users;
        this.access = access;
        this.audit = audit;
        this.notifications = notifications;
    }

    // ---- Editor actions ----

    /** Sends a submitted or screened paper out for review, opening a round for its current version. */
    @Transactional
    public RoundsDto startRound(long submissionId) {
        Submission s = submissions.get(submissionId);
        submissionAccess.requireEditor(s, "send to review");
        if (!canStartRound(s)) {
            throw Errors.conflict("This paper cannot be sent to review now");
        }
        openRoundFor(s);
        Venue venue = venues.get(s.getVenueId());
        return roundsView(s, venue);
    }

    /** Opens the next round for the paper's current version. Callers check access and state. */
    ReviewRound openRoundFor(Submission s) {
        Venue venue = venues.get(s.getVenueId());
        int roundNo = (int) rounds.countBySubmissionId(s.getId()) + 1;
        ReviewRound round = rounds.save(
                new ReviewRound(s.getId(), roundNo, s.getCurrentVersion(), venue.getReviewCriteriaJson()));
        submissions.changeStatus(s, SubmissionStatus.UNDER_REVIEW);
        audit.record(AuditAction.REVIEW_ROUND_STARTED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("round", roundNo, "version", round.getVersionNo()));
        return round;
    }

    @Transactional
    public RoundsDto rounds(long submissionId) {
        Submission s = submissions.get(submissionId);
        submissionAccess.requireEditor(s, "view reviews of");
        return roundsView(s, venues.get(s.getVenueId()));
    }

    /**
     * Invites a registered user to review the open round. Anyone with a conflict of interest is
     * refused. The invitee is given the reviewer role in the venue if they lack it.
     */
    @Transactional
    public EditorAssignmentDto invite(long roundId, String email, Instant dueAt) {
        ReviewRound round = openRound(roundId);
        Submission s = submissions.get(round.getSubmissionId());
        AppUserPrincipal editor = submissionAccess.requireEditor(s, "invite reviewers to");
        AppUser reviewer = userService.getByEmail(email);
        if (!reviewer.isEnabled()) {
            throw Errors.conflict("This account is disabled");
        }
        if (submissionAccess.hasConflict(s, reviewer.getId(), reviewer.getEmail())) {
            throw Errors.conflict("This person has a conflict of interest with the paper");
        }
        Instant due = dueAt != null ? dueAt : defaultDue(s);
        checkFuture(due);
        ReviewAssignment a = createInvitation(round, s, reviewer, due, editor.id());
        return editorView(a, reviewer, null);
    }

    Instant defaultDue(Submission s) {
        return Instant.now().plus(venues.get(s.getVenueId()).getReviewDays(), ChronoUnit.DAYS);
    }

    /**
     * Invites a reviewer to an open round, or invites them again after a decline or cancellation,
     * and notifies them. Callers check access, conflicts and the deadline.
     */
    ReviewAssignment createInvitation(ReviewRound round, Submission s, AppUser reviewer, Instant due, long editorId) {
        ReviewAssignment a = assignments.findByRoundIdAndReviewerId(round.getId(), reviewer.getId())
                .map(existing -> {
                    if (existing.getStatus() != AssignmentStatus.DECLINED
                            && existing.getStatus() != AssignmentStatus.CANCELLED) {
                        throw Errors.conflict("This person has already been invited");
                    }
                    existing.reinvite(editorId, due);
                    return existing;
                })
                .orElseGet(() -> assignments.save(new ReviewAssignment(round.getId(), reviewer.getId(), editorId, due)));
        venues.ensureRole(s.getVenueId(), reviewer.getId(), VenueRole.REVIEWER, editorId);
        audit.record(AuditAction.REVIEWER_INVITED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("assignment", a.getId(), "reviewer", reviewer.getId(), "dueAt", due.toString()));
        Venue venue = venues.get(s.getVenueId());
        PaperVersion v = submissions.version(s, round.getVersionNo());
        notifications.notify(reviewer, NotificationKind.REVIEW_INVITATION, "Invitation to review for " + venue.getName(),
                """
                You are invited to review "%s" for %s. The review is due by %s.

                Abstract:
                %s

                Please accept or decline the invitation in OpenReferee."""
                        .formatted(v.getTitle(), venue.getName(), day(due), v.getAbstractText()),
                reviewPath(a));
        return a;
    }

    @Transactional
    public EditorAssignmentDto cancel(long assignmentId) {
        ReviewAssignment a = assignment(assignmentId);
        Submission s = submissionFor(a);
        submissionAccess.requireEditor(s, "cancel a review of");
        if (a.getStatus() != AssignmentStatus.INVITED && a.getStatus() != AssignmentStatus.ACCEPTED) {
            throw Errors.conflict("Only open invitations can be cancelled");
        }
        cancelAndNotify(a, s);
        audit.record(AuditAction.INVITATION_CANCELLED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("assignment", a.getId()));
        return editorView(a, userService.get(a.getReviewerId()), null);
    }

    @Transactional
    public EditorAssignmentDto changeDeadline(long assignmentId, Instant dueAt) {
        ReviewAssignment a = assignment(assignmentId);
        Submission s = submissionFor(a);
        submissionAccess.requireEditor(s, "change a review deadline of");
        if (a.getStatus() != AssignmentStatus.INVITED && a.getStatus() != AssignmentStatus.ACCEPTED) {
            throw Errors.conflict("The deadline of a finished review cannot be changed");
        }
        checkFuture(dueAt);
        a.setDueAt(dueAt);
        audit.record(AuditAction.REVIEW_DEADLINE_CHANGED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("assignment", a.getId(), "dueAt", dueAt.toString()));
        AppUser reviewer = userService.get(a.getReviewerId());
        notifications.notify(reviewer, NotificationKind.DEADLINE_CHANGED, "New review deadline: " + day(dueAt),
                "The deadline for your review of \"%s\" is now %s."
                        .formatted(titleOf(a), day(dueAt)),
                reviewPath(a));
        return editorView(a, reviewer, null);
    }

    /**
     * Ends the open round and moves the paper to the decision stage. Invitations still outstanding
     * are cancelled and their reviewers told; submitted reviews are kept.
     */
    @Transactional
    public RoundsDto closeRound(long submissionId) {
        Submission s = submissions.get(submissionId);
        submissionAccess.requireEditor(s, "close review of");
        if (s.getStatus() != SubmissionStatus.UNDER_REVIEW) {
            throw Errors.conflict("This paper is not under review");
        }
        ReviewRound round = rounds.findBySubmissionIdAndClosedAtIsNull(submissionId)
                .orElseThrow(() -> Errors.conflict("There is no open review round"));
        assignments.findByRoundIdAndStatusIn(round.getId(),
                        EnumSet.of(AssignmentStatus.INVITED, AssignmentStatus.ACCEPTED))
                .forEach(a -> cancelAndNotify(a, s));
        round.close(Instant.now());
        submissions.changeStatus(s, SubmissionStatus.DECISION);
        audit.record(AuditAction.REVIEW_ROUND_CLOSED, s.getVenueId(), "SUBMISSION", submissionId,
                Map.of("round", round.getRoundNo()));
        return roundsView(s, venues.get(s.getVenueId()));
    }

    /** The most recent round of the paper's current version, if it has been reviewed. */
    public java.util.Optional<ReviewRound> latestRoundForCurrentVersion(Submission s) {
        List<ReviewRound> list = rounds.findBySubmissionIdOrderByRoundNoAsc(s.getId());
        return list.isEmpty() || list.getLast().getVersionNo() != s.getCurrentVersion()
                ? java.util.Optional.empty()
                : java.util.Optional.of(list.getLast());
    }

    private void cancelAndNotify(ReviewAssignment a, Submission s) {
        a.setStatus(AssignmentStatus.CANCELLED);
        notifications.notify(userService.get(a.getReviewerId()), NotificationKind.INVITATION_CANCELLED,
                "Review no longer needed: " + titleOf(a),
                "Your review of \"%s\" is no longer needed. Thank you for your time.".formatted(titleOf(a)), null);
    }

    private void notifyInviter(
            ReviewAssignment a, Submission s, NotificationKind kind, String subject, String body) {
        if (a.getInvitedBy() == null) {
            return;
        }
        users.findById(a.getInvitedBy())
                .filter(AppUser::isEnabled)
                .ifPresent(editor -> notifications.notify(editor, kind, subject, body, "/submissions/" + s.getId()));
    }

    String titleOf(ReviewAssignment a) {
        ReviewRound round = rounds.findById(a.getRoundId()).orElseThrow();
        return submissions.version(submissions.get(round.getSubmissionId()), round.getVersionNo()).getTitle();
    }

    static String reviewPath(ReviewAssignment a) {
        return "/reviews/" + a.getId();
    }

    static String day(Instant when) {
        return java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy")
                .format(when.atZone(java.time.ZoneOffset.UTC)) + " (UTC)";
    }

    // ---- Reviewer actions ----

    @Transactional(readOnly = true)
    public List<AssignmentSummaryDto> mine() {
        AppUserPrincipal user = access.currentUser();
        List<ReviewAssignment> list = assignments.findByReviewerIdAndStatusInOrderByDueAtAsc(user.id(),
                EnumSet.of(AssignmentStatus.INVITED, AssignmentStatus.ACCEPTED, AssignmentStatus.SUBMITTED));
        Instant now = Instant.now();
        return list.stream().map(a -> {
            ReviewRound round = rounds.findById(a.getRoundId()).orElseThrow();
            Submission s = submissions.get(round.getSubmissionId());
            PaperVersion v = submissions.version(s, round.getVersionNo());
            return new AssignmentSummaryDto(a.getId(), s.getId(), venues.get(s.getVenueId()).getName(), v.getTitle(),
                    round.getRoundNo(), a.getStatus(), a.getDueAt(), a.isOverdue(now));
        }).toList();
    }

    @Transactional(readOnly = true)
    public ReviewerAssignmentDto view(long assignmentId) {
        return reviewerView(ownAssignment(assignmentId));
    }

    @Transactional
    public ReviewerAssignmentDto accept(long assignmentId) {
        ReviewAssignment a = ownAssignment(assignmentId);
        requireStatus(a, AssignmentStatus.INVITED);
        ReviewRound round = openRound(a.getRoundId());
        Submission s = submissions.get(round.getSubmissionId());
        AppUserPrincipal user = access.currentUser();
        if (submissionAccess.hasConflict(s, user)) {
            throw Errors.conflict("You have a conflict of interest with this paper");
        }
        a.respond(AssignmentStatus.ACCEPTED, null);
        audit.record(AuditAction.INVITATION_ACCEPTED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("assignment", a.getId()));
        notifyInviter(a, s, NotificationKind.INVITATION_RESPONSE, user.displayName() + " accepted a review invitation",
                "%s accepted the invitation to review \"%s\", due %s."
                        .formatted(user.displayName(), titleOf(a), day(a.getDueAt())));
        return reviewerView(a);
    }

    /** Declines an invitation. Declaring a conflict also bars the reviewer from future rounds. */
    @Transactional
    public ReviewerAssignmentDto decline(long assignmentId, String reason, boolean conflict) {
        ReviewAssignment a = ownAssignment(assignmentId);
        requireStatus(a, AssignmentStatus.INVITED);
        Submission s = submissionFor(a);
        AppUserPrincipal user = access.currentUser();
        a.respond(AssignmentStatus.DECLINED, reason == null || reason.isBlank() ? null : reason.strip());
        if (conflict) {
            conflicts.record(s, user.email(), ConflictSource.REVIEWER, reason, user.id());
        }
        audit.record(AuditAction.INVITATION_DECLINED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("assignment", a.getId(), "conflict", conflict));
        notifyInviter(a, s, NotificationKind.INVITATION_RESPONSE, user.displayName() + " declined a review invitation",
                "%s declined the invitation to review \"%s\".%s%s".formatted(user.displayName(), titleOf(a),
                        conflict ? " They declared a conflict of interest." : "",
                        a.getDeclineReason() == null ? "" : "\n\nReason: " + a.getDeclineReason()));
        return reviewerView(a);
    }

    /** Saves a draft of the review. Scores given must belong to the round's form and be in range. */
    @Transactional
    public ReviewerAssignmentDto saveReview(long assignmentId, ReviewRequest req) {
        ReviewAssignment a = ownAssignment(assignmentId);
        requireStatus(a, AssignmentStatus.ACCEPTED);
        ReviewRound round = openRound(a.getRoundId());
        Map<String, Integer> scores = req.scores() == null ? Map.of() : req.scores();
        checkScores(round.getCriteria(), scores);
        Review review = reviews.findByAssignmentId(a.getId()).orElseGet(() -> new Review(a.getId()));
        review.update(scores, req.recommendation(), req.commentsToAuthor(), req.confidentialComments());
        reviews.save(review);
        return reviewerView(a);
    }

    /** Submits the review. It must score every criterion, recommend, and comment to the author. */
    @Transactional
    public ReviewerAssignmentDto submitReview(long assignmentId) {
        ReviewAssignment a = ownAssignment(assignmentId);
        requireStatus(a, AssignmentStatus.ACCEPTED);
        ReviewRound round = openRound(a.getRoundId());
        Review review = reviews.findByAssignmentId(a.getId())
                .orElseThrow(() -> Errors.badRequest("Save the review before submitting it"));
        List<String> missing = round.getCriteria().stream()
                .map(ReviewCriterion::key)
                .filter(k -> !review.getScores().containsKey(k))
                .toList();
        if (!missing.isEmpty()) throw Errors.badRequest("Scores are missing for: " + String.join(", ", missing));
        if (review.getRecommendation() == null) throw Errors.badRequest("A recommendation is required");
        if (review.getCommentsToAuthor().isBlank()) throw Errors.badRequest("Comments to the author are required");
        review.markSubmitted(Instant.now());
        a.setStatus(AssignmentStatus.SUBMITTED);
        Submission s = submissions.get(round.getSubmissionId());
        audit.record(AuditAction.REVIEW_SUBMITTED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("assignment", a.getId(), "recommendation", review.getRecommendation()));
        String reviewerName = access.currentUser().displayName();
        notifyInviter(a, s, NotificationKind.REVIEW_SUBMITTED, "Review submitted: " + titleOf(a),
                "%s submitted a review of \"%s\" (round %d).".formatted(reviewerName, titleOf(a), round.getRoundNo()));
        return reviewerView(a);
    }

    // ---- Helpers ----

    boolean canStartRound(Submission s) {
        return (s.getStatus() == SubmissionStatus.SUBMITTED || s.getStatus() == SubmissionStatus.SCREENING)
                && rounds.findBySubmissionIdAndClosedAtIsNull(s.getId()).isEmpty();
    }

    private RoundsDto roundsView(Submission s, Venue venue) {
        List<ReviewRound> list = rounds.findBySubmissionIdOrderByRoundNoAsc(s.getId());
        List<ReviewAssignment> all = assignments.findByRoundIdInOrderByInvitedAtAsc(
                list.stream().map(ReviewRound::getId).toList());
        Map<Long, AppUser> reviewers = users.findAllById(all.stream().map(ReviewAssignment::getReviewerId).toList())
                .stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
        Map<Long, Review> submitted = reviews.findByAssignmentIdIn(all.stream().map(ReviewAssignment::getId).toList())
                .stream()
                .filter(Review::isSubmitted)
                .collect(Collectors.toMap(Review::getAssignmentId, Function.identity()));
        List<RoundDto> dtos = list.stream()
                .map(r -> new RoundDto(r.getId(), r.getRoundNo(), r.getVersionNo(), r.getCreatedAt(), r.getClosedAt(),
                        r.getCriteria(),
                        all.stream()
                                .filter(a -> a.getRoundId().equals(r.getId()))
                                .map(a -> editorView(a, reviewers.get(a.getReviewerId()), submitted.get(a.getId())))
                                .toList()))
                .toList();
        return new RoundsDto(canStartRound(s), venue.getReviewDays(), dtos);
    }

    private static EditorAssignmentDto editorView(ReviewAssignment a, AppUser reviewer, Review submittedReview) {
        return new EditorAssignmentDto(a.getId(), reviewer.getId(), reviewer.getDisplayName(), reviewer.getEmail(),
                a.getStatus(), a.getInvitedAt(), a.getRespondedAt(), a.getDueAt(), a.isOverdue(Instant.now()),
                a.getDeclineReason(), submittedReview == null ? null : ReviewDto.of(submittedReview));
    }

    private ReviewerAssignmentDto reviewerView(ReviewAssignment a) {
        ReviewRound round = rounds.findById(a.getRoundId()).orElseThrow();
        Submission s = submissions.get(round.getSubmissionId());
        Venue venue = venues.get(s.getVenueId());
        PaperVersion v = submissions.version(s, round.getVersionNo());
        boolean hidden = venue.getAnonymity() == VenueAnonymity.DOUBLE_BLIND;
        List<AuthorDto> byline = hidden ? List.of()
                : authors.findBySubmissionIdOrderByPositionAsc(s.getId()).stream().map(AuthorDto::of).toList();
        boolean active = a.getStatus() == AssignmentStatus.ACCEPTED || a.getStatus() == AssignmentStatus.SUBMITTED;
        ReviewDto review = reviews.findByAssignmentId(a.getId()).map(ReviewDto::of).orElse(null);
        return new ReviewerAssignmentDto(a.getId(), a.getStatus(), a.getInvitedAt(), a.getDueAt(),
                a.isOverdue(Instant.now()), venue.getName(), venue.getAnonymity(), s.getId(), round.getRoundNo(),
                round.getVersionNo(), v.getTitle(), v.getAbstractText(), v.getKeywords(), v.getResponseToReviewers(),
                hidden, byline,
                active && v.hasFile(), round.getCriteria(), review,
                a.getStatus() == AssignmentStatus.INVITED && round.isOpen(),
                a.getStatus() == AssignmentStatus.ACCEPTED && round.isOpen());
    }

    private ReviewAssignment assignment(long id) {
        return assignments.findById(id).orElseThrow(() -> Errors.notFound("Review assignment"));
    }

    /** The current user's own, non-cancelled assignment. Others' assignments are reported as missing. */
    private ReviewAssignment ownAssignment(long id) {
        ReviewAssignment a = assignment(id);
        if (a.getReviewerId() != access.currentUser().id() || a.getStatus() == AssignmentStatus.CANCELLED) {
            throw new AccessDeniedException("Not your review assignment");
        }
        return a;
    }

    private Submission submissionFor(ReviewAssignment a) {
        return submissions.get(rounds.findById(a.getRoundId()).orElseThrow().getSubmissionId());
    }

    private ReviewRound openRound(long roundId) {
        ReviewRound round = rounds.findById(roundId).orElseThrow(() -> Errors.notFound("Review round"));
        if (!round.isOpen()) {
            throw Errors.conflict("This review round is closed");
        }
        return round;
    }

    private static void requireStatus(ReviewAssignment a, AssignmentStatus expected) {
        if (a.getStatus() != expected) {
            throw Errors.conflict("This review is " + a.getStatus().name().toLowerCase());
        }
    }

    static void checkFuture(Instant dueAt) {
        if (!dueAt.isAfter(Instant.now())) {
            throw Errors.badRequest("The deadline must be in the future");
        }
    }

    static void checkScores(List<ReviewCriterion> criteria, Map<String, Integer> scores) {
        Map<String, ReviewCriterion> byKey = criteria.stream()
                .collect(Collectors.toMap(ReviewCriterion::key, Function.identity()));
        scores.forEach((key, value) -> {
            ReviewCriterion c = byKey.get(key);
            if (c == null) throw Errors.badRequest("Unknown review criterion: " + key);
            if (value == null || value < c.min() || value > c.max()) {
                throw Errors.badRequest(c.label() + " must be between " + c.min() + " and " + c.max());
            }
        });
    }
}
