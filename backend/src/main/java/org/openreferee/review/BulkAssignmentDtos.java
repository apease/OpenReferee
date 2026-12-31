package org.openreferee.review;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class BulkAssignmentDtos {

    private BulkAssignmentDtos() {}

    /**
     * Assigns reviewers to many papers at once.
     *
     * @param submissionIds the papers; empty means every paper in the venue (or track) ready for review
     * @param reviewerEmails the pool; empty means everyone with the reviewer role in the venue
     * @param reviewersPerPaper how many active reviewers each paper should end up with
     * @param dueAt the deadline; empty means the venue's usual review period
     * @param apply false to preview the plan without inviting anyone
     */
    public record BulkAssignmentRequest(
            @Size(max = 1000) List<Long> submissionIds,
            Long trackId,
            @Size(max = 1000) List<String> reviewerEmails,
            @NotNull @Min(1) @Max(10) Integer reviewersPerPaper,
            Instant dueAt,
            Boolean apply) {}

    public record ProposedReviewerDto(long userId, String name, String email) {}

    /** The plan for one paper: reviewers it already has, reviewers added, and slots left unfilled. */
    public record PaperPlanDto(
            long submissionId,
            String title,
            @Schema(nullable = true) String trackName,
            int existing,
            List<ProposedReviewerDto> added,
            int unfilled,
            @Schema(nullable = true) String skipped) {}

    /** A reviewer's count of open review requests in the venue before and after the plan. */
    public record ReviewerLoadDto(long userId, String name, String email, int before, int after) {}

    public record BulkAssignmentDto(boolean applied, List<PaperPlanDto> papers, List<ReviewerLoadDto> reviewers) {}
}
