package org.openreferee.review;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.openreferee.submission.SubmissionDtos.AuthorDto;
import org.openreferee.venue.ReviewCriterion;
import org.openreferee.venue.VenueAnonymity;

/** Request and response bodies for reviewing. */
public final class ReviewDtos {

    private ReviewDtos() {}

    /** Invites a registered user to review. Without a deadline, the venue's usual review period applies. */
    public record InviteRequest(@NotBlank @Email String email, Instant dueAt) {}

    public record DeadlineRequest(@NotNull Instant dueAt) {}

    public record DeclineRequest(@Size(max = 2000) String reason, Boolean conflict) {}

    /** A review in progress or complete. Every field may be partial until it is submitted. */
    public record ReviewRequest(
            Map<String, Integer> scores,
            Recommendation recommendation,
            @Size(max = 50000) String commentsToAuthor,
            @Size(max = 50000) String confidentialComments) {}

    public record ReviewDto(
            Map<String, Integer> scores,
            @Schema(nullable = true) Recommendation recommendation,
            String commentsToAuthor,
            String confidentialComments,
            Instant updatedAt,
            @Schema(nullable = true) Instant submittedAt) {

        static ReviewDto of(Review r) {
            return new ReviewDto(r.getScores(), r.getRecommendation(), r.getCommentsToAuthor(),
                    r.getConfidentialComments(), r.getUpdatedAt(), r.getSubmittedAt());
        }
    }

    /** An assignment as the handling editor sees it. Draft reviews are not shown. */
    public record EditorAssignmentDto(
            long id,
            long reviewerId,
            String reviewerName,
            String reviewerEmail,
            AssignmentStatus status,
            Instant invitedAt,
            @Schema(nullable = true) Instant respondedAt,
            Instant dueAt,
            boolean overdue,
            @Schema(nullable = true) String declineReason,
            @Schema(nullable = true) ReviewDto review) {}

    public record RoundDto(
            long id,
            int roundNo,
            int versionNo,
            Instant createdAt,
            @Schema(nullable = true) Instant closedAt,
            List<ReviewCriterion> criteria,
            List<EditorAssignmentDto> assignments) {}

    public record RoundsDto(boolean canStartRound, int defaultReviewDays, List<RoundDto> rounds) {}

    /** A reviewer's task list entry. */
    public record AssignmentSummaryDto(
            long id,
            long submissionId,
            String venueName,
            String title,
            int roundNo,
            AssignmentStatus status,
            Instant dueAt,
            boolean overdue) {}

    /**
     * What a reviewer sees. Under double-blind review the authors are withheld; the PDF becomes
     * available once the invitation is accepted.
     */
    public record ReviewerAssignmentDto(
            long id,
            AssignmentStatus status,
            Instant invitedAt,
            Instant dueAt,
            boolean overdue,
            String venueName,
            VenueAnonymity anonymity,
            long submissionId,
            int roundNo,
            int versionNo,
            String title,
            String abstractText,
            List<String> keywords,
            String responseToReviewers,
            boolean authorsHidden,
            List<AuthorDto> authors,
            boolean fileAvailable,
            List<ReviewCriterion> criteria,
            @Schema(nullable = true) ReviewDto review,
            boolean canRespond,
            boolean canEditReview) {}
}
