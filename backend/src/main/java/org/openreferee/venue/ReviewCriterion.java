package org.openreferee.venue;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** One scored question on a venue's review form, rated on an integer scale from min to max. */
public record ReviewCriterion(
        @NotBlank @Pattern(regexp = "^[a-z][a-z0-9_]{0,39}$") String key,
        @NotBlank @Size(max = 100) String label,
        @Size(max = 500) String description,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @Min(0) @Max(100) int min,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @Min(1) @Max(100) int max) {}
