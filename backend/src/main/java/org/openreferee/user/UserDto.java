package org.openreferee.user;

import java.time.Instant;
import java.util.List;
import org.openreferee.venue.UserVenueRoleDto;

/** A user as administrators see it, with the roles they hold in venues. */
public record UserDto(
        long id,
        String email,
        String displayName,
        boolean systemAdmin,
        boolean enabled,
        Instant createdAt,
        List<UserVenueRoleDto> venueRoles) {

    /** A user who holds no venue roles yet, such as one just created. */
    public static UserDto of(AppUser u) {
        return of(u, List.of());
    }

    public static UserDto of(AppUser u, List<UserVenueRoleDto> venueRoles) {
        return new UserDto(
                u.getId(),
                u.getEmail(),
                u.getDisplayName(),
                u.isSystemAdmin(),
                u.isEnabled(),
                u.getCreatedAt(),
                venueRoles);
    }
}
