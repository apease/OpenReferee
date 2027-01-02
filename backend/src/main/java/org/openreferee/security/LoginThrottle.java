package org.openreferee.security;

import java.time.Duration;
import java.time.Instant;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditEventRepository;
import org.openreferee.common.OpenRefereeProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Refuses sign-in for a client address with too many recent failures, and limits how often
 * registration and password-reset emails are sent. Attempts are counted from the audit log,
 * which already records each one, so no separate store is needed.
 */
@Service
public class LoginThrottle {

    private final AuditEventRepository events;
    private final OpenRefereeProperties.Security config;

    public LoginThrottle(AuditEventRepository events, OpenRefereeProperties properties) {
        this.events = events;
        this.config = properties.security();
    }

    /**
     * Fails with 429 if the client address has reached its limit within the window. Guessing at
     * one account is stopped by locking it instead (see {@code AccountService}), which a per-email
     * limit would only delay its owner from reopening.
     */
    public void check(String address) {
        Instant since = Instant.now().minus(config.failedLoginWindow());
        if (address != null && events.countByActionAndIpAddressAndOccurredAtAfter(
                AuditAction.LOGIN_FAILED, address, since) >= config.maxFailedLoginsPerAddress()) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed sign-in attempts. Please wait " + config.failedLoginWindow().toMinutes()
                            + " minutes and try again.");
        }
    }

    /**
     * Limits requests that send email ({@code action} is the request's audit action, recorded
     * with the email as actor). Fails with 429 if the client address has made too many in the past
     * hour; otherwise says whether the email may be sent another message. An over-limit email is
     * not reported to the client, since that would reveal whether an account exists.
     */
    public boolean allowsMail(AuditAction action, String email, String address) {
        Instant since = Instant.now().minus(Duration.ofHours(1));
        if (address != null && events.countByActionAndIpAddressAndOccurredAtAfter(action, address, since)
                >= config.mailRequestsPerAddress()) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many requests from this address. Please try again in an hour.");
        }
        return events.countByActionAndActorEmailAndOccurredAtAfter(action, email, since) < config.mailRequestsPerEmail();
    }
}
