package org.openreferee.venue;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.common.Errors;
import org.openreferee.security.AccessService;
import org.openreferee.security.AppUserPrincipal;
import org.openreferee.user.AppUser;
import org.openreferee.user.AppUserRepository;
import org.openreferee.user.UserService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Venues and the roles people hold in them. */
@Service
public class VenueService {

    private final VenueRepository venues;
    private final RoleAssignmentRepository roles;
    private final AppUserRepository users;
    private final UserService userService;
    private final AccessService access;
    private final AuditService audit;

    public VenueService(
            VenueRepository venues,
            RoleAssignmentRepository roles,
            AppUserRepository users,
            UserService userService,
            AccessService access,
            AuditService audit) {
        this.venues = venues;
        this.roles = roles;
        this.users = users;
        this.userService = userService;
        this.access = access;
        this.audit = audit;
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
        AppUserPrincipal actor = access.currentUser();
        if (!actor.systemAdmin() && !access.hasVenueRole(actor.id(), venueId, VenueRole.EDITOR)) {
            throw new AccessDeniedException("Not permitted in this venue");
        }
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
