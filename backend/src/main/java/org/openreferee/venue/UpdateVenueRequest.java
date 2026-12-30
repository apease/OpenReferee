package org.openreferee.venue;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateVenueRequest(@NotBlank @Size(max = 300) String name) {}
