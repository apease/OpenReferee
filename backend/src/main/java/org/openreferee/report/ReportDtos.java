package org.openreferee.report;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.openreferee.venue.VenueKind;

public final class ReportDtos {

    private ReportDtos() {}

    public record NamedCountDto(String name, long count) {}

    public record ReviewerLoadRowDto(String name, String email, long open, long completed) {}

    /**
     * Figures for one venue. Rates and medians are null until there is data to compute them from.
     * Acceptance rate is accepted papers over accepted plus rejected.
     */
    public record VenueReportDto(
            long venueId,
            String venueName,
            Map<String, Long> submissionsByStatus,
            List<NamedCountDto> submissionsByTrack,
            Map<String, Long> releasedDecisions,
            @Schema(nullable = true) Double acceptanceRate,
            @Schema(nullable = true) Double medianDaysToFirstDecision,
            long invitations,
            long invitationsAccepted,
            long invitationsDeclined,
            long reviewsSubmitted,
            @Schema(nullable = true) Double medianDaysToReview,
            long overdueReviews,
            long decisionsAwaitingRelease,
            List<ReviewerLoadRowDto> reviewerLoad) {}

    public record VenueSummaryDto(
            long id, String name, VenueKind kind, long submissions, long underReview, long awaitingRelease) {}

    public record FailedMailDto(
            long id, String toEmail, String subject, int attempts, @Schema(nullable = true) String lastError,
            Instant failedAt) {}

    public record MailQueueDto(long pending, long failed, long sentLast24Hours, List<FailedMailDto> failedItems) {}

    public record SystemReportDto(long users, long enabledUsers, List<VenueSummaryDto> venues, MailQueueDto mail) {}
}
