package org.openreferee.venue;

import jakarta.validation.Valid;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.openreferee.file.FileStorage;
import org.openreferee.security.AccessService;
import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.Sort;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/venues")
public class VenueController {

    private final VenueRepository venues;
    private final VenueService venueService;
    private final AccessService access;
    private final FileStorage storage;

    public VenueController(
            VenueRepository venues, VenueService venueService, AccessService access, FileStorage storage) {
        this.venues = venues;
        this.venueService = venueService;
        this.access = access;
        this.storage = storage;
    }

    /** Lists all venues. Any signed-in user may see which venues exist. */
    @GetMapping
    public List<VenueDto> listVenues() {
        access.currentUser();
        return venues.findAll(Sort.by("name")).stream().map(VenueDto::of).toList();
    }

    @GetMapping("/{venueId}")
    public VenueDto getVenue(@PathVariable long venueId) {
        access.currentUser();
        return VenueDto.of(venueService.get(venueId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VenueDto createVenue(@Valid @RequestBody CreateVenueRequest req) {
        return VenueDto.of(venueService.create(req));
    }

    @PatchMapping("/{venueId}")
    public VenueDto updateVenue(@PathVariable long venueId, @Valid @RequestBody UpdateVenueRequest req) {
        return VenueDto.of(venueService.update(venueId, req));
    }

    @PostMapping(value = "/{venueId}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public VenueDto setVenueImage(@PathVariable long venueId, @RequestPart("file") MultipartFile file)
            throws IOException {
        return VenueDto.of(venueService.setImage(venueId, file));
    }

    @DeleteMapping("/{venueId}/image")
    public VenueDto removeVenueImage(@PathVariable long venueId) {
        return VenueDto.of(venueService.removeImage(venueId));
    }

    /**
     * The venue's image as PNG. Browsers revalidate it on each use and get a 304 while it is
     * unchanged, so a replaced image shows at once.
     */
    @GetMapping(value = "/{venueId}/image", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<InputStreamResource> getVenueImage(@PathVariable long venueId, WebRequest request) {
        String key = venueService.imageKey(venueId);
        String etag = "\"" + key.substring(key.lastIndexOf('/') + 1) + "\"";
        if (request.checkNotModified(etag)) {
            return null;
        }
        InputStream in = storage.get(key);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.noCache().cachePrivate())
                .eTag(etag)
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(in));
    }

    @GetMapping("/{venueId}/roles")
    public List<RoleAssignmentDto> listVenueRoles(@PathVariable long venueId) {
        return venueService.listRoles(venueId);
    }

    @PostMapping("/{venueId}/roles")
    @ResponseStatus(HttpStatus.CREATED)
    public RoleAssignmentDto grantVenueRole(@PathVariable long venueId, @Valid @RequestBody GrantRoleRequest req) {
        return venueService.grant(venueId, req);
    }

    @DeleteMapping("/{venueId}/roles/{assignmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeVenueRole(@PathVariable long venueId, @PathVariable long assignmentId) {
        venueService.revoke(venueId, assignmentId);
    }
}
