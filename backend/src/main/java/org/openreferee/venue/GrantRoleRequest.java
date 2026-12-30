package org.openreferee.venue;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Grants a role to the registered user with this email. */
public record GrantRoleRequest(@NotBlank @Email String email, @NotNull VenueRole role) {}
