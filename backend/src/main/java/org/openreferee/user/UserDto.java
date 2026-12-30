package org.openreferee.user;

import java.time.Instant;

/** A user as administrators see it. */
public record UserDto(
        long id, String email, String displayName, boolean systemAdmin, boolean enabled, Instant createdAt) {

    public static UserDto of(AppUser u) {
        return new UserDto(
                u.getId(), u.getEmail(), u.getDisplayName(), u.isSystemAdmin(), u.isEnabled(), u.getCreatedAt());
    }
}
