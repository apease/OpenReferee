package org.openreferee.venue;

import java.util.List;
import java.util.Map;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.common.Errors;
import org.openreferee.security.AccessService;
import org.openreferee.security.AppUserPrincipal;
import org.openreferee.venue.TrackDtos.TrackRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Conference tracks, managed by the venue's editors and administrators. */
@Service
public class TrackService {

    private final TrackRepository tracks;
    private final VenueService venues;
    private final AccessService access;
    private final AuditService audit;

    public TrackService(TrackRepository tracks, VenueService venues, AccessService access, AuditService audit) {
        this.tracks = tracks;
        this.venues = venues;
        this.access = access;
        this.audit = audit;
    }

    public List<Track> list(long venueId) {
        venues.get(venueId);
        return tracks.findByVenueIdOrderByNameAsc(venueId);
    }

    public Track get(long trackId) {
        return tracks.findById(trackId).orElseThrow(() -> Errors.notFound("Track"));
    }

    @Transactional
    public Track create(long venueId, TrackRequest req) {
        Venue venue = venues.get(venueId);
        requireManager(venueId);
        if (venue.getKind() != VenueKind.CONFERENCE) {
            throw Errors.badRequest("Only conferences have tracks");
        }
        if (tracks.existsByVenueIdAndNameIgnoreCase(venueId, req.name().strip())) {
            throw Errors.conflict("A track with this name already exists");
        }
        Track t = new Track(venueId, req.name());
        apply(t, req);
        tracks.save(t);
        audit.record(AuditAction.TRACK_CREATED, venueId, "TRACK", t.getId(), Map.of("name", t.getName()));
        return t;
    }

    @Transactional
    public Track update(long trackId, TrackRequest req) {
        Track t = get(trackId);
        requireManager(t.getVenueId());
        if (!t.getName().equalsIgnoreCase(req.name().strip())
                && tracks.existsByVenueIdAndNameIgnoreCase(t.getVenueId(), req.name().strip())) {
            throw Errors.conflict("A track with this name already exists");
        }
        t.setName(req.name());
        apply(t, req);
        audit.record(AuditAction.TRACK_UPDATED, t.getVenueId(), "TRACK", trackId,
                Map.of("name", t.getName(), "submissionDeadline", String.valueOf(t.getSubmissionDeadline())));
        return t;
    }

    /** Deletes a track that has no submissions. */
    @Transactional
    public void delete(long trackId) {
        Track t = get(trackId);
        requireManager(t.getVenueId());
        try {
            tracks.delete(t);
            tracks.flush();
        } catch (DataIntegrityViolationException e) {
            throw Errors.conflict("This track has submissions and cannot be deleted");
        }
        audit.record(AuditAction.TRACK_DELETED, t.getVenueId(), "TRACK", trackId, Map.of("name", t.getName()));
    }

    private static void apply(Track t, TrackRequest req) {
        t.setDescription(req.description());
        t.setSubmissionDeadline(req.submissionDeadline());
    }

    private void requireManager(long venueId) {
        AppUserPrincipal user = access.currentUser();
        if (!user.systemAdmin() && !access.hasVenueRole(user.id(), venueId, VenueRole.EDITOR)) {
            throw new AccessDeniedException("Not permitted in this venue");
        }
    }
}
