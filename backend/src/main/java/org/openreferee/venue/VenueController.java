package org.openreferee.venue;

import jakarta.validation.Valid;
import java.util.List;
import org.openreferee.security.AccessService;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/venues")
public class VenueController {

    private final VenueRepository venues;
    private final VenueService venueService;
    private final AccessService access;

    public VenueController(VenueRepository venues, VenueService venueService, AccessService access) {
        this.venues = venues;
        this.venueService = venueService;
        this.access = access;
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
