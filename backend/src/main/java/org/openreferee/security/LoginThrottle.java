package org.openreferee.security;

import java.time.Instant;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditEventRepository;
import org.openreferee.common.OpenRefereeProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Refuses sign-in for an email or client address with too many recent failures. Failures are
 * counted from the audit log, which already records each one, so no separate store is needed.
 */
@Service
public class LoginThrottle {

    private final AuditEventRepository events;
    private final OpenRefereeProperties.Security config;

    public LoginThrottle(AuditEventRepository events, OpenRefereeProperties properties) {
        this.events = events;
        this.config = properties.security();
    }

    /** Fails with 429 if the email or address has reached its limit within the window. */
    public void check(String email, String address) {
        Instant since = Instant.now().minus(config.failedLoginWindow());
        boolean emailBlocked = events.countByActionAndActorEmailAndOccurredAtAfter(
                AuditAction.LOGIN_FAILED, email, since) >= config.maxFailedLoginsPerEmail();
        boolean addressBlocked = address != null && events.countByActionAndIpAddressAndOccurredAtAfter(
                AuditAction.LOGIN_FAILED, address, since) >= config.maxFailedLoginsPerAddress();
        if (emailBlocked || addressBlocked) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed sign-in attempts. Please wait " + config.failedLoginWindow().toMinutes()
                            + " minutes and try again.");
        }
    }
}
