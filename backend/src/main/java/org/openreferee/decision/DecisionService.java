package org.openreferee.decision;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.common.Errors;
import org.openreferee.decision.DecisionDtos.AuthorReviewDto;
import org.openreferee.decision.DecisionDtos.DecisionDto;
import org.openreferee.notification.NotificationKind;
import org.openreferee.notification.NotificationService;
import org.openreferee.review.AssignmentStatus;
import org.openreferee.review.Review;
import org.openreferee.review.ReviewAssignment;
import org.openreferee.review.ReviewAssignmentRepository;
import org.openreferee.review.ReviewRepository;
import org.openreferee.review.ReviewRound;
import org.openreferee.review.ReviewRoundRepository;
import org.openreferee.review.ReviewService;
import org.openreferee.security.AppUserPrincipal;
import org.openreferee.submission.Author;
import org.openreferee.submission.AuthorRepository;
import org.openreferee.submission.PaperVersion;
import org.openreferee.submission.PaperVersionRepository;
import org.openreferee.submission.Submission;
import org.openreferee.submission.SubmissionAccess;
import org.openreferee.submission.SubmissionService;
import org.openreferee.submission.SubmissionStatus;
import org.openreferee.user.AppUser;
import org.openreferee.user.AppUserRepository;
import org.openreferee.venue.Venue;
import org.openreferee.venue.VenueAnonymity;
import org.openreferee.venue.VenueService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Editors' decisions and the letters that announce them. A revision decision opens a new paper
 * version for the authors; earlier versions stay as they were.
 */
@Service
public class DecisionService {

    private final DecisionRepository decisions;
    private final SubmissionService submissions;
    private final SubmissionAccess submissionAccess;
    private final ReviewService reviewService;
    private final ReviewRoundRepository rounds;
    private final ReviewAssignmentRepository assignments;
    private final ReviewRepository reviews;
    private final PaperVersionRepository versions;
    private final AuthorRepository authors;
    private final AppUserRepository users;
    private final VenueService venues;
    private final NotificationService notifications;
    private final AuditService audit;

    public DecisionService(
            DecisionRepository decisions,
            SubmissionService submissions,
            SubmissionAccess submissionAccess,
            ReviewService reviewService,
            ReviewRoundRepository rounds,
            ReviewAssignmentRepository assignments,
            ReviewRepository reviews,
            PaperVersionRepository versions,
            AuthorRepository authors,
            AppUserRepository users,
            VenueService venues,
            NotificationService notifications,
            AuditService audit) {
        this.decisions = decisions;
        this.submissions = submissions;
        this.submissionAccess = submissionAccess;
        this.reviewService = reviewService;
        this.rounds = rounds;
        this.assignments = assignments;
        this.reviews = reviews;
        this.versions = versions;
        this.authors = authors;
        this.users = users;
        this.venues = venues;
        this.notifications = notifications;
        this.audit = audit;
    }

    /** The outcomes open to the editor now. Before review, a paper can only be rejected. */
    @Transactional
    public List<DecisionOutcome> options(long submissionId) {
        Submission s = submissions.get(submissionId);
        submissionAccess.requireEditor(s, "view decision options for");
        return options(s);
    }

    private static List<DecisionOutcome> options(Submission s) {
        return switch (s.getStatus()) {
            case DECISION -> List.of(DecisionOutcome.values());
            case SUBMITTED, SCREENING -> List.of(DecisionOutcome.REJECT);
            default -> List.of();
        };
    }

    /** A starting point for the decision letter, which the editor edits before sending. */
    @Transactional
    public String draftLetter(long submissionId, DecisionOutcome outcome) {
        Submission s = submissions.get(submissionId);
        AppUserPrincipal editor = submissionAccess.requireEditor(s, "draft a decision letter for");
        PaperVersion v = submissions.currentVersion(s);
        Venue venue = venues.get(s.getVenueId());
        List<String> names = authors.findBySubmissionIdOrderByPositionAsc(s.getId()).stream()
                .filter(Author::isCorresponding)
                .map(Author::getName)
                .toList();
        String greeting = names.isEmpty() ? "Dear authors," : "Dear " + String.join(" and ", names) + ",";
        String body = switch (outcome) {
            case ACCEPT -> "I am pleased to tell you that your paper has been accepted.";
            case MINOR_REVISION -> "Your paper can be accepted after minor revisions. Please revise it in light of"
                    + " the reviewers' comments and submit the revised version.";
            case MAJOR_REVISION -> "Your paper needs major revisions before it can be considered further. Please"
                    + " revise it in light of the reviewers' comments and submit the revised version together with"
                    + " a response explaining how you addressed each comment.";
            case REJECT -> "I regret to tell you that we are unable to accept your paper.";
        };
        boolean reviewed = s.getStatus() == SubmissionStatus.DECISION;
        return """
                %s

                Thank you for submitting "%s" to %s. %s
                %s
                Sincerely,
                %s
                %s
                """.formatted(greeting, v.getTitle(), venue.getName(), body,
                reviewed ? "\nThe reviewers' comments are included below.\n" : "",
                editor.displayName(), venue.getName());
    }

    /**
     * Records and releases a decision, moves the paper to its new status, and notifies the
     * submitter and corresponding authors with the letter and the reviewers' comments.
     */
    @Transactional
    public DecisionDto decide(long submissionId, DecisionOutcome outcome, String letter) {
        Submission s = submissions.get(submissionId);
        AppUserPrincipal editor = submissionAccess.requireEditor(s, "decide on");
        if (!options(s).contains(outcome)) {
            throw Errors.conflict(s.getStatus() == SubmissionStatus.UNDER_REVIEW
                    ? "Close the review round before deciding"
                    : "This decision is not available for a paper that is " + s.getStatus().name().toLowerCase());
        }
        Long roundId = s.getStatus() == SubmissionStatus.DECISION
                ? reviewService.latestRoundForCurrentVersion(s).map(ReviewRound::getId).orElse(null)
                : null;
        Decision d = new Decision(s.getId(), roundId, s.getCurrentVersion(), outcome, letter, editor.id());
        d.release(Instant.now());
        decisions.save(d);
        submissions.changeStatus(s, outcome.resultingStatus());
        if (outcome.requestsRevision()) {
            openRevision(s);
        }
        audit.record(AuditAction.DECISION_RECORDED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("outcome", outcome, "version", d.getVersionNo()));
        DecisionDto dto = toDto(d, venues.get(s.getVenueId()));
        notifyAuthors(s, dto);
        return dto;
    }

    /** The paper's decisions: all of them for editors, released ones for the submitter. */
    @Transactional
    public List<DecisionDto> list(long submissionId) {
        Submission s = submissions.get(submissionId);
        AppUserPrincipal user = submissionAccess.requireViewer(s, "view decisions on");
        boolean owner = submissionAccess.isOwner(s, user);
        Venue venue = venues.get(s.getVenueId());
        return decisions.findBySubmissionIdOrderByDecidedAtAsc(s.getId()).stream()
                .filter(d -> !owner || d.isReleased())
                .map(d -> toDto(d, venue))
                .toList();
    }

    private void openRevision(Submission s) {
        PaperVersion previous = submissions.currentVersion(s);
        PaperVersion next = new PaperVersion(s.getId(), previous.getVersionNo() + 1);
        next.setContent(previous.getTitle(), previous.getAbstractText(), previous.getKeywords());
        versions.save(next);
        s.setCurrentVersion(next.getVersionNo());
    }

    private DecisionDto toDto(Decision d, Venue venue) {
        ReviewRound round = d.getRoundId() == null ? null : rounds.findById(d.getRoundId()).orElseThrow();
        return new DecisionDto(d.getId(), d.getVersionNo(), round == null ? null : round.getRoundNo(), d.getOutcome(),
                d.getLetter(), d.getDecidedAt(), d.getReleasedAt(), round == null ? List.of() : authorReviews(round, venue));
    }

    /** The round's submitted reviews as authors see them, numbered in the order they were invited. */
    private List<AuthorReviewDto> authorReviews(ReviewRound round, Venue venue) {
        List<ReviewAssignment> done = assignments.findByRoundIdInOrderByInvitedAtAsc(List.of(round.getId())).stream()
                .filter(a -> a.getStatus() == AssignmentStatus.SUBMITTED)
                .sorted(Comparator.comparing(ReviewAssignment::getId))
                .toList();
        Map<Long, Review> byAssignment = new java.util.HashMap<>();
        reviews.findByAssignmentIdIn(done.stream().map(ReviewAssignment::getId).toList())
                .forEach(r -> byAssignment.put(r.getAssignmentId(), r));
        boolean named = venue.getAnonymity() == VenueAnonymity.OPEN;
        List<AuthorReviewDto> out = new ArrayList<>();
        for (ReviewAssignment a : done) {
            Review r = byAssignment.get(a.getId());
            if (r == null || !r.isSubmitted()) continue;
            String name = named ? users.findById(a.getReviewerId()).map(AppUser::getDisplayName).orElse(null) : null;
            out.add(new AuthorReviewDto("Reviewer " + (out.size() + 1), name, r.getCommentsToAuthor()));
        }
        return out;
    }

    private void notifyAuthors(Submission s, DecisionDto d) {
        List<String> recipients = new ArrayList<>();
        users.findById(s.getSubmitterId()).ifPresent(u -> recipients.add(u.getEmail()));
        authors.findBySubmissionIdOrderByPositionAsc(s.getId()).stream()
                .filter(a -> a.isCorresponding() && a.getEmail() != null)
                .forEach(a -> recipients.add(a.getEmail()));
        StringBuilder body = new StringBuilder(d.letter());
        for (AuthorReviewDto r : d.reviews()) {
            body.append("\n\n----- ").append(r.label());
            if (r.reviewerName() != null) body.append(" (").append(r.reviewerName()).append(")");
            body.append(" -----\n\n").append(r.commentsToAuthor());
        }
        String title = versions.findBySubmissionIdAndVersionNo(s.getId(), d.versionNo()).orElseThrow().getTitle();
        notifications.notifyEmails(recipients, NotificationKind.DECISION, "Decision on your submission: " + title,
                body.toString(), "/submissions/" + s.getId());
    }
}
