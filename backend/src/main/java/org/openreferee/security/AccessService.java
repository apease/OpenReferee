package org.openreferee.security;

import java.util.List;
import java.util.Map;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.venue.RoleAssignment;
import org.openreferee.venue.RoleAssignmentRepository;
import org.openreferee.venue.VenueRole;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * The single place where access rules are checked. Controllers and services call it on every
 * request rather than trusting anything the client says about its roles.
 */
@Service
public class AccessService {

    private final RoleAssignmentRepository roles;
    private final AuditService audit;

    public AccessService(RoleAssignmentRepository roles, AuditService audit) {
        this.roles = roles;
        this.audit = audit;
    }

    /** Returns the signed-in user, or fails with 401 if there is none. */
    public AppUserPrincipal currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AppUserPrincipal p) {
            return p;
        }
        throw new AuthenticationCredentialsNotFoundException("Not signed in");
    }

    /** Fails with 403 unless the current user is a system administrator. */
    public AppUserPrincipal requireAdmin() {
        AppUserPrincipal user = currentUser();
        if (!user.systemAdmin()) {
            throw new AccessDeniedException("Administrator access required");
        }
        return user;
    }

    /**
     * True if the user holds one of the roles in the venue. For the current user while viewing the
     * site as another role, only that chosen role counts.
     */
    public boolean hasVenueRole(long userId, long venueId, VenueRole... anyOf) {
        ViewAs choice = currentViewAs(userId);
        if (choice != null) {
            return choice.venueId() == venueId && List.of(anyOf).contains(choice.role());
        }
        return roles.existsByUserIdAndVenueIdAndRoleIn(userId, venueId, List.of(anyOf));
    }

    /** The user's venue roles, as {@link #hasVenueRole} sees them. */
    public List<RoleAssignment> venueRoles(long userId) {
        ViewAs choice = currentViewAs(userId);
        if (choice != null) {
            return List.of(new RoleAssignment(userId, choice.venueId(), choice.role(), null));
        }
        return roles.findByUserId(userId);
    }

    private static ViewAs currentViewAs(long userId) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof AppUserPrincipal p && p.id() == userId
                ? p.viewAs()
                : null;
    }

    /**
     * Fails with 403 unless the current user holds one of the roles in the venue. An administrator
     * without the role is let through, and that override is written to the audit log.
     *
     * @param purpose what the user is doing, recorded with any override
     */
    public AppUserPrincipal requireVenueRole(long venueId, String purpose, VenueRole... anyOf) {
        AppUserPrincipal user = currentUser();
        if (hasVenueRole(user.id(), venueId, anyOf)) {
            return user;
        }
        if (user.systemAdmin()) {
            audit.recordIndependently(user.id(), user.email(), AuditAction.ADMIN_OVERRIDE, venueId, null, null,
                    true, Map.of("purpose", purpose, "requiredRoles", List.of(anyOf)));
            return user;
        }
        throw new AccessDeniedException("Not permitted in this venue");
    }
}
