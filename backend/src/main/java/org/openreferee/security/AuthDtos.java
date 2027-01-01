package org.openreferee.security;

import jakarta.validation.constraints.Email;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.openreferee.venue.VenueKind;
import org.openreferee.venue.VenueRole;

/** Request and response bodies for the authentication endpoints. */
public final class AuthDtos {

    private AuthDtos() {}

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {}

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 320) String email,
            @NotBlank @Size(max = 200) String displayName,
            @NotBlank String password) {}

    public record ChangePasswordRequest(@NotBlank String currentPassword, @NotBlank String newPassword) {}

    public record CsrfTokenDto(String headerName, String token) {}

    public record VenueRoleDto(
            long venueId, String venueSlug, String venueName, VenueKind venueKind, boolean venueHasImage, VenueRole role) {}

    public record ViewAsRequest(@NotNull Long venueId, @NotNull VenueRole role) {}

    /** The role an administrator is viewing the site as. */
    public record ViewAsDto(long venueId, String venueName, VenueRole role) {}

    /**
     * The signed-in user and every venue role they hold. While an administrator views the site as
     * another role, {@code systemAdmin} is false, {@code roles} holds just that role, and
     * {@code viewingAs} says which it is.
     */
    public record MeDto(
            long id,
            String email,
            String displayName,
            boolean systemAdmin,
            List<VenueRoleDto> roles,
            @Schema(nullable = true) ViewAsDto viewingAs) {}
}
