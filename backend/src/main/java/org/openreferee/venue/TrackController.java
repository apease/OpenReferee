package org.openreferee.venue;

import jakarta.validation.Valid;
import java.util.List;
import org.openreferee.security.AccessService;
import org.openreferee.venue.TrackDtos.TrackDto;
import org.openreferee.venue.TrackDtos.TrackRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TrackController {

    private final TrackService service;
    private final AccessService access;

    public TrackController(TrackService service, AccessService access) {
        this.service = service;
        this.access = access;
    }

    /** A venue's tracks. Any signed-in user may see them, to choose one when submitting. */
    @GetMapping("/api/venues/{venueId}/tracks")
    public List<TrackDto> listTracks(@PathVariable long venueId) {
        access.currentUser();
        return service.list(venueId).stream().map(TrackDto::of).toList();
    }

    @PostMapping("/api/venues/{venueId}/tracks")
    @ResponseStatus(HttpStatus.CREATED)
    public TrackDto createTrack(@PathVariable long venueId, @Valid @RequestBody TrackRequest req) {
        return TrackDto.of(service.create(venueId, req));
    }

    @PutMapping("/api/tracks/{trackId}")
    public TrackDto updateTrack(@PathVariable long trackId, @Valid @RequestBody TrackRequest req) {
        return TrackDto.of(service.update(trackId, req));
    }

    @DeleteMapping("/api/tracks/{trackId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTrack(@PathVariable long trackId) {
        service.delete(trackId);
    }
}
