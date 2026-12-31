package org.openreferee.venue;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class TrackDtos {

    private TrackDtos() {}

    /** A track's settings. A null deadline means submissions stay open until the venue closes them. */
    public record TrackRequest(
            @NotBlank @Size(max = 200) String name,
            @Size(max = 5000) String description,
            Instant submissionDeadline) {}

    public record TrackDto(
            long id,
            long venueId,
            String name,
            String description,
            @Schema(nullable = true) Instant submissionDeadline,
            boolean closed) {

        public static TrackDto of(Track t) {
            return new TrackDto(t.getId(), t.getVenueId(), t.getName(), t.getDescription(), t.getSubmissionDeadline(),
                    t.isClosed(Instant.now()));
        }
    }
}
