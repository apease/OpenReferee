package org.openreferee.venue;

/** One role a user holds, with the venue it applies to. */
public record UserVenueRoleDto(long venueId, String venueName, VenueRole role) {}
