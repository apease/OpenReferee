package org.openreferee.decision;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class DecisionDtos {

    private DecisionDtos() {}

    public record DecisionRequest(@NotNull DecisionOutcome outcome, @NotBlank @Size(max = 50000) String letter) {}

    public record LetterDto(String letter) {}

    /**
     * A review as the authors see it: the comments meant for them, labelled "Reviewer 1", "Reviewer
     * 2" and so on. The reviewer is named only at venues with open review.
     */
    public record AuthorReviewDto(String label, @Schema(nullable = true) String reviewerName, String commentsToAuthor) {}

    public record DecisionDto(
            long id,
            int versionNo,
            @Schema(nullable = true) Integer roundNo,
            DecisionOutcome outcome,
            String letter,
            Instant decidedAt,
            @Schema(nullable = true) Instant releasedAt,
            List<AuthorReviewDto> reviews) {}

    /**
     * What the editor may decide now: any outcome after review, or only rejection before it. At a
     * venue that holds decisions, a decision awaiting release is returned for editing instead.
     */
    public record DecisionOptionsDto(
            List<DecisionOutcome> outcomes, boolean held, @Schema(nullable = true) DecisionDto pending) {}

    /** A decision awaiting release, as listed for the venue's editors. */
    public record PendingDecisionDto(
            long decisionId,
            long submissionId,
            String title,
            @Schema(nullable = true) Long trackId,
            @Schema(nullable = true) String trackName,
            DecisionOutcome outcome,
            Instant decidedAt,
            String decidedBy) {}

    /** Releases the listed decisions, or every pending one in the venue (or track) when none are listed. */
    public record ReleaseRequest(List<Long> decisionIds, Long trackId) {}

    public record ReleaseResultDto(int released, int skippedForConflict) {}
}
