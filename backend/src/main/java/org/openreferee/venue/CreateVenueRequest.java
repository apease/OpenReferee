package org.openreferee.venue;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A new venue. Anonymity defaults to double-blind; submissions start closed unless opened here. */
public record CreateVenueRequest(
        @NotBlank @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,63}$",
                message = "must be 2-64 lower-case letters, digits or hyphens") String slug,
        @NotBlank @Size(max = 300) String name,
        @NotNull VenueKind kind,
        @Size(max = 10000) String description,
        VenueAnonymity anonymity,
        Boolean submissionsOpen) {}
