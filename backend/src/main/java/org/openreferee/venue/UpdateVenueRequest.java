package org.openreferee.venue;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Changes to a venue's settings; null fields are left unchanged. A new review form applies to
 * review rounds opened afterwards.
 */
public record UpdateVenueRequest(
        @Size(min = 1, max = 300) String name,
        @Size(max = 10000) String description,
        VenueAnonymity anonymity,
        Boolean submissionsOpen,
        @Min(1) @Max(365) Integer reviewDays,
        Boolean holdDecisions,
        @Size(min = 1, max = 20) List<@Valid ReviewCriterion> reviewCriteria) {}
