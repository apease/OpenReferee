package org.openreferee.user;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import org.openreferee.venue.UserVenueRoleDto;

/**
 * A user as administrators see it, with the roles they hold in venues.
 *
 * @param lockedAt when repeated failed sign-ins locked the account, or null
 * @param unlockRequestedAt when the owner of a locked account set a new password that awaits
 *     approval, or null
 */
public record UserDto(
        long id,
        String email,
        String displayName,
        boolean systemAdmin,
        boolean enabled,
        Instant createdAt,
        List<UserVenueRoleDto> venueRoles,
        @Schema(nullable = true) Instant lockedAt,
        @Schema(nullable = true) Instant unlockRequestedAt) {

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
                venueRoles,
                u.getLockedAt(),
                u.getUnlockRequestedAt());
    }
}
