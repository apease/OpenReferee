package org.openreferee.venue;

import jakarta.validation.constraints.Size;

/** Changes to a venue's settings; null fields are left unchanged. */
public record UpdateVenueRequest(
        @Size(min = 1, max = 300) String name,
        @Size(max = 10000) String description,
        VenueAnonymity anonymity,
        Boolean submissionsOpen) {}
