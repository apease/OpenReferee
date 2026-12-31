package org.openreferee.venue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.common.Errors;
import org.openreferee.file.FileStorage;
import org.openreferee.security.AccessService;
import org.openreferee.security.AppUserPrincipal;
import org.openreferee.user.AppUser;
import org.openreferee.user.AppUserRepository;
import org.openreferee.user.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Venues and the roles people hold in them. */
@Service
public class VenueService {

    private final VenueRepository venues;
    private final RoleAssignmentRepository roles;
    private final AppUserRepository users;
    private final UserService userService;
    private final AccessService access;
    private final AuditService audit;
    private final FileStorage storage;

    /** The largest image file accepted; it is shrunk before storing, so this only bounds the upload. */
    static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;

    public VenueService(
            VenueRepository venues,
            RoleAssignmentRepository roles,
            AppUserRepository users,
            UserService userService,
            AccessService access,
            AuditService audit,
            FileStorage storage) {
        this.venues = venues;
        this.roles = roles;
        this.users = users;
        this.userService = userService;
        this.access = access;
        this.audit = audit;
        this.storage = storage;
    }

    public Venue get(long venueId) {
        return venues.findById(venueId).orElseThrow(() -> Errors.notFound("Venue"));
    }

    @Transactional
    public Venue create(CreateVenueRequest req) {
        access.requireAdmin();
        if (venues.existsBySlug(req.slug())) {
            throw Errors.conflict("A venue with this short code already exists");
        }
        Venue venue = new Venue(req.slug(), req.name(), req.kind());
        if (req.description() != null) venue.setDescription(req.description());
        if (req.anonymity() != null) venue.setAnonymity(req.anonymity());
        venue.setSubmissionsOpen(Boolean.TRUE.equals(req.submissionsOpen()));
        venues.save(venue);
        audit.record(AuditAction.VENUE_CREATED, venue.getId(), "VENUE", venue.getId(),
                Map.of("slug", venue.getSlug(), "kind", venue.getKind(), "anonymity", venue.getAnonymity()));
        return venue;
    }

    /** Changes a venue's settings. Administrators and the venue's editors may do this. */
    @Transactional
    public Venue update(long venueId, UpdateVenueRequest req) {
        Venue venue = get(venueId);
        requireEditorOrAdmin(venueId);
        Map<String, Object> changes = new LinkedHashMap<>();
        if (req.name() != null && !req.name().isBlank()) {
            venue.setName(req.name());
            changes.put("name", venue.getName());
        }
        if (req.description() != null) {
            venue.setDescription(req.description());
            changes.put("description", "changed");
        }
        if (req.anonymity() != null) {
            venue.setAnonymity(req.anonymity());
            changes.put("anonymity", req.anonymity());
        }
        if (req.submissionsOpen() != null) {
            venue.setSubmissionsOpen(req.submissionsOpen());
            changes.put("submissionsOpen", req.submissionsOpen());
        }
        if (req.holdDecisions() != null) {
            venue.setHoldDecisions(req.holdDecisions());
            changes.put("holdDecisions", req.holdDecisions());
        }
        if (req.reviewDays() != null) {
            venue.setReviewDays(req.reviewDays());
            changes.put("reviewDays", req.reviewDays());
        }
        if (req.reviewCriteria() != null) {
            checkCriteria(req.reviewCriteria());
            venue.setReviewCriteria(req.reviewCriteria());
            changes.put("reviewCriteria", req.reviewCriteria().stream().map(ReviewCriterion::key).toList());
        }
        audit.record(AuditAction.VENUE_UPDATED, venueId, "VENUE", venueId, changes);
        return venue;
    }

    /**
     * Sets the venue's image, replacing any earlier one. Accepts PNG, JPEG or GIF up to
     * {@link #MAX_IMAGE_BYTES}; it is stored as a PNG no larger than {@link VenueImages#MAX_SIDE}
     * pixels on its longest side. Administrators and the venue's editors may do this.
     */
    @Transactional
    public Venue setImage(long venueId, MultipartFile file) throws IOException {
        Venue venue = get(venueId);
        requireEditorOrAdmin(venueId);
        if (file.isEmpty()) {
            throw Errors.badRequest("The file is empty");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "The image must be 5 MB or smaller");
        }
        byte[] png;
        try (InputStream in = file.getInputStream()) {
            png = VenueImages.toPng(in);
        } catch (VenueImages.UnsupportedImageException e) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, e.getMessage());
        }
        String key = "venues/%d/image-%s.png".formatted(venueId, UUID.randomUUID());
        storage.put(key, new ByteArrayInputStream(png), png.length, "image/png");
        String previous = venue.getImageKey();
        venue.setImageKey(key);
        venues.flush();
        if (previous != null) {
            storage.delete(previous);
        }
        audit.record(AuditAction.VENUE_UPDATED, venueId, "VENUE", venueId, Map.of("image", "replaced"));
        return venue;
    }

    /** Removes the venue's image, if it has one. Administrators and the venue's editors may do this. */
    @Transactional
    public Venue removeImage(long venueId) {
        Venue venue = get(venueId);
        requireEditorOrAdmin(venueId);
        String previous = venue.getImageKey();
        if (previous != null) {
            venue.setImageKey(null);
            venues.flush();
            storage.delete(previous);
            audit.record(AuditAction.VENUE_UPDATED, venueId, "VENUE", venueId, Map.of("image", "removed"));
        }
        return venue;
    }

    /** The storage key of the venue's image, for any signed-in user; 404 if it has none. */
    @Transactional(readOnly = true)
    public String imageKey(long venueId) {
        access.currentUser();
        String key = get(venueId).getImageKey();
        if (key == null) {
            throw Errors.notFound("Venue image");
        }
        return key;
    }

    private void requireEditorOrAdmin(long venueId) {
        AppUserPrincipal actor = access.currentUser();
        if (!actor.systemAdmin() && !access.hasVenueRole(actor.id(), venueId, VenueRole.EDITOR)) {
            throw new AccessDeniedException("Not permitted in this venue");
        }
    }

    private static void checkCriteria(List<ReviewCriterion> criteria) {
        if (criteria.stream().map(ReviewCriterion::key).distinct().count() != criteria.size()) {
            throw Errors.badRequest("Review criteria must have distinct keys");
        }
        if (criteria.stream().anyMatch(c -> c.min() >= c.max())) {
            throw Errors.badRequest("Each review criterion's minimum must be below its maximum");
        }
    }

    /** Lists a venue's role holders. Editors of the venue and administrators may see them. */
    @Transactional(readOnly = true)
    public List<RoleAssignmentDto> listRoles(long venueId) {
        get(venueId);
        AppUserPrincipal actor = access.currentUser();
        if (!actor.systemAdmin() && !access.hasVenueRole(actor.id(), venueId, VenueRole.EDITOR)) {
            throw new AccessDeniedException("Not permitted in this venue");
        }
        List<RoleAssignment> assignments = roles.findByVenueIdOrderByRoleAscGrantedAtAsc(venueId);
        Map<Long, AppUser> byId = users.findAllById(assignments.stream().map(RoleAssignment::getUserId).toList())
                .stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
        return assignments.stream().map(a -> toDto(a, byId.get(a.getUserId()))).toList();
    }

    /**
     * The venue roles each of the given users holds, ordered by venue name and then role. Users
     * with no roles are absent from the map. Callers check permission.
     */
    @Transactional(readOnly = true)
    public Map<Long, List<UserVenueRoleDto>> rolesOfUsers(Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        List<RoleAssignment> assignments = roles.findByUserIdIn(userIds);
        Map<Long, String> venueNames = venues.findAllById(
                        assignments.stream().map(RoleAssignment::getVenueId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(Venue::getId, Venue::getName));
        Comparator<UserVenueRoleDto> order = Comparator.comparing(UserVenueRoleDto::venueName)
                .thenComparingLong(UserVenueRoleDto::venueId)
                .thenComparing(UserVenueRoleDto::role);
        return assignments.stream()
                .collect(Collectors.groupingBy(
                        RoleAssignment::getUserId,
                        Collectors.mapping(
                                a -> new UserVenueRoleDto(a.getVenueId(), venueNames.get(a.getVenueId()), a.getRole()),
                                Collectors.collectingAndThen(
                                        Collectors.toList(), list -> list.stream().sorted(order).toList()))));
    }

    /**
     * Grants a role. Administrators may grant any role; editors may add reviewers to their venue.
     */
    @Transactional
    public RoleAssignmentDto grant(long venueId, GrantRoleRequest req) {
        get(venueId);
        AppUserPrincipal actor = checkMayManage(venueId, req.role());
        AppUser user = userService.getByEmail(req.email());
        if (roles.existsByUserIdAndVenueIdAndRole(user.getId(), venueId, req.role())) {
            throw Errors.conflict("The user already holds this role");
        }
        RoleAssignment assignment = roles.save(new RoleAssignment(user.getId(), venueId, req.role(), actor.id()));
        audit.record(AuditAction.ROLE_GRANTED, venueId, "USER", user.getId(), Map.of("role", req.role()));
        return toDto(assignment, user);
    }

    @Transactional
    public void revoke(long venueId, long assignmentId) {
        RoleAssignment assignment = roles.findById(assignmentId)
                .filter(a -> a.getVenueId() == venueId)
                .orElseThrow(() -> Errors.notFound("Role assignment"));
        checkMayManage(venueId, assignment.getRole());
        roles.delete(assignment);
        audit.record(AuditAction.ROLE_REVOKED, venueId, "USER", assignment.getUserId(),
                Map.of("role", assignment.getRole()));
    }

    /**
     * Gives a user a role in the venue if they do not hold it yet, as a side effect of another
     * permitted action (submitting a paper, being invited to review). Callers check permission.
     */
    @Transactional
    public void ensureRole(long venueId, long userId, VenueRole role, Long grantedBy) {
        if (!roles.existsByUserIdAndVenueIdAndRole(userId, venueId, role)) {
            roles.save(new RoleAssignment(userId, venueId, role, grantedBy));
            audit.record(AuditAction.ROLE_GRANTED, venueId, "USER", userId, Map.of("role", role));
        }
    }

    private AppUserPrincipal checkMayManage(long venueId, VenueRole role) {
        AppUserPrincipal actor = access.currentUser();
        if (actor.systemAdmin()) {
            return actor;
        }
        if (role == VenueRole.REVIEWER && access.hasVenueRole(actor.id(), venueId, VenueRole.EDITOR)) {
            return actor;
        }
        throw new AccessDeniedException("Not permitted to manage this role");
    }

    private static RoleAssignmentDto toDto(RoleAssignment a, AppUser user) {
        return new RoleAssignmentDto(
                a.getId(),
                a.getUserId(),
                user == null ? null : user.getEmail(),
                user == null ? null : user.getDisplayName(),
                a.getVenueId(),
                a.getRole(),
                a.getGrantedAt());
    }
}
