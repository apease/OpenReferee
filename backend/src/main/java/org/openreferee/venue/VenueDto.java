package org.openreferee.venue;

import java.time.Instant;

public record VenueDto(long id, String slug, String name, VenueKind kind, Instant createdAt) {

    public static VenueDto of(Venue v) {
        return new VenueDto(v.getId(), v.getSlug(), v.getName(), v.getKind(), v.getCreatedAt());
    }
}
