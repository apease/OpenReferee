package org.openreferee.venue;

import java.time.Instant;
import java.util.List;

public record VenueDto(
        long id,
        String slug,
        String name,
        VenueKind kind,
        String description,
        VenueAnonymity anonymity,
        boolean submissionsOpen,
        int reviewDays,
        boolean holdDecisions,
        List<ReviewCriterion> reviewCriteria,
        boolean hasImage,
        Instant createdAt) {

    public static VenueDto of(Venue v) {
        return new VenueDto(v.getId(), v.getSlug(), v.getName(), v.getKind(), v.getDescription(), v.getAnonymity(),
                v.isSubmissionsOpen(), v.getReviewDays(), v.isHoldDecisions(), v.getReviewCriteria(),
                v.getImageKey() != null, v.getCreatedAt());
    }
}
