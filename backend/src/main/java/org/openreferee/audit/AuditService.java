package org.openreferee.audit;

import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import org.openreferee.security.AppUserPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.openreferee.common.JsonColumn;
import tools.jackson.core.type.TypeReference;

/**
 * Writes the audit log. {@link #record} joins the caller's transaction so an event commits or rolls
 * back with the change it describes; {@link #recordIndependently} commits even if the caller fails,
 * for attempts that must be kept (failed logins, administrator overrides).
 */
@Service
public class AuditService {

    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {};

    private final AuditEventRepository events;

    public AuditService(AuditEventRepository events) {
        this.events = events;
    }

    /** Records an event by the current user. */
    @Transactional
    public void record(AuditAction action, Long venueId, String targetType, Long targetId, Map<String, ?> details) {
        AppUserPrincipal actor = currentActor();
        save(actor == null ? null : actor.id(), actor == null ? null : actor.email(),
                action, venueId, targetType, targetId, false, details);
    }

    /** Records an event by the given actor (or none) in its own transaction. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordIndependently(
            Long actorId,
            String actorEmail,
            AuditAction action,
            Long venueId,
            String targetType,
            Long targetId,
            boolean adminOverride,
            Map<String, ?> details) {
        save(actorId, actorEmail, action, venueId, targetType, targetId, adminOverride, details);
    }

    public AuditEventDto toDto(AuditEvent e) {
        return new AuditEventDto(
                e.getId(),
                e.getOccurredAt(),
                e.getActorId(),
                e.getActorEmail(),
                e.getAction(),
                e.getVenueId(),
                e.getTargetType(),
                e.getTargetId(),
                e.isAdminOverride(),
                JsonColumn.read(e.getDetails(), MAP),
                e.getIpAddress());
    }

    private void save(
            Long actorId,
            String actorEmail,
            AuditAction action,
            Long venueId,
            String targetType,
            Long targetId,
            boolean adminOverride,
            Map<String, ?> details) {
        events.save(new AuditEvent(
                actorId,
                actorEmail,
                action,
                venueId,
                targetType,
                targetId,
                adminOverride,
                JsonColumn.write(withViewAs(details)),
                clientAddress()));
    }

    /**
     * The details, plus the role the current user was viewing the site as, so that what an
     * administrator does in that mode is told apart from what a real holder of the role does.
     */
    private static Map<String, ?> withViewAs(Map<String, ?> details) {
        AppUserPrincipal actor = currentActor();
        if (actor == null || actor.viewAs() == null) {
            return details == null ? Map.of() : details;
        }
        Map<String, Object> merged = new LinkedHashMap<>(details == null ? Map.of() : details);
        merged.putIfAbsent("viewingAs", Map.of("venueId", actor.viewAs().venueId(), "role", actor.viewAs().role()));
        return merged;
    }

    private static AppUserPrincipal currentActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof AppUserPrincipal p ? p : null;
    }

    /** The address of the client making the current request, or null outside a request. */
    public static String clientAddress() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            return request.getRemoteAddr();
        }
        return null;
    }
}
