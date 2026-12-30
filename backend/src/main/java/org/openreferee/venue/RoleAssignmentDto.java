package org.openreferee.venue;

import java.time.Instant;

public record RoleAssignmentDto(
        long id, long userId, String userEmail, String userDisplayName, long venueId, VenueRole role,
        Instant grantedAt) {}
