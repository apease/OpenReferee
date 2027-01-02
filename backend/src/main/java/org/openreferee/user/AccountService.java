package org.openreferee.user;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.common.Errors;
import org.openreferee.common.OpenRefereeProperties;
import org.openreferee.common.Passwords;
import org.openreferee.notification.NotificationKind;
import org.openreferee.notification.NotificationService;
import org.openreferee.security.LoginThrottle;
import org.openreferee.security.SessionRevocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registration by emailed link, account lockout after repeated failed sign-ins, and password
 * reset. Answers never reveal whether an account exists: requests that send email are accepted
 * alike for known and unknown addresses, and a locked account refuses sign-in exactly as a wrong
 * password does.
 *
 * <p>A locked account reopens in two steps: its owner sets a new password through an emailed reset
 * link, then an administrator approves it. Anyone can lock an account by guessing wrong, but only
 * the owner of the mailbox can start reopening it, and only an administrator can finish.
 */
@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'")
            .withZone(ZoneOffset.UTC);

    private final AppUserRepository users;
    private final EmailTokenRepository tokens;
    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final NotificationService notifications;
    private final AuditService audit;
    private final LoginThrottle throttle;
    private final SessionRevocation sessions;
    private final OpenRefereeProperties.Security config;
    private final SecureRandom random = new SecureRandom();

    public AccountService(
            AppUserRepository users,
            EmailTokenRepository tokens,
            UserService userService,
            PasswordEncoder passwordEncoder,
            NotificationService notifications,
            AuditService audit,
            LoginThrottle throttle,
            SessionRevocation sessions,
            OpenRefereeProperties properties) {
        this.users = users;
        this.tokens = tokens;
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.notifications = notifications;
        this.audit = audit;
        this.throttle = throttle;
        this.sessions = sessions;
        this.config = properties.security();
    }

    // ---- Registration ----

    /**
     * Starts a registration. Nothing is created yet: the address is sent a link, and the account
     * exists only once the link is used with the same password. If the address already has an
     * account, its owner is told instead.
     */
    @Transactional
    public void requestRegistration(String email, String displayName, String password) {
        Passwords.check(password);
        String normalized = AppUser.normalizeEmail(email);
        boolean send = throttle.allowsMail(AuditAction.REGISTRATION_REQUESTED, normalized, AuditService.clientAddress());
        audit.recordIndependently(null, normalized, AuditAction.REGISTRATION_REQUESTED, null, null, null, false,
                Map.of("emailSent", send));
        if (!send) {
            return;
        }
        if (users.existsByEmail(normalized)) {
            notifications.emailOnly(normalized, NotificationKind.REGISTRATION_EXISTS, "Your OpenReferee account",
                    """
                    Someone asked to register an OpenReferee account with this email address, which \
                    already has one. If it was you, sign in instead, or reset your password if you have \
                    forgotten it. If it was not you, you can ignore this message.""",
                    "/forgot-password");
            return;
        }
        String token = newToken();
        tokens.save(new EmailToken(EmailToken.Purpose.REGISTRATION, normalized, null, displayName.strip(),
                passwordEncoder.encode(password), hash(token), Instant.now().plus(config.registrationLinkLifetime())));
        notifications.emailOnly(normalized, NotificationKind.REGISTRATION_LINK, "Confirm your OpenReferee account",
                """
                To finish creating your OpenReferee account, open the link below and enter the password \
                you chose. The link works once and expires in %d hours.

                If you did not ask for an account, ignore this message and no account will be created."""
                        .formatted(config.registrationLinkLifetime().toHours()),
                "/confirm-registration?token=" + token);
    }

    /**
     * Creates the account from a registration link. The password must be the one chosen when
     * registering, so a link sent in someone else's name is useless to whoever receives it.
     */
    @Transactional
    public AppUser completeRegistration(String token, String password) {
        Instant now = Instant.now();
        EmailToken t = tokens.findByTokenHash(hash(token))
                .filter(x -> x.usable(EmailToken.Purpose.REGISTRATION, now))
                .orElseThrow(() -> Errors.badRequest("This link is invalid or has expired. Please register again."));
        if (!passwordEncoder.matches(password, t.getPasswordHash())) {
            throw Errors.badRequest("This is not the password chosen when registering");
        }
        String passwordHash = t.getPasswordHash();
        tokens.findByEmailAndPurposeAndUsedAtIsNull(t.getEmail(), EmailToken.Purpose.REGISTRATION)
                .forEach(x -> x.markUsed(now));
        t.markUsed(now);
        return userService.createWithHash(t.getEmail(), t.getDisplayName(), passwordHash, false,
                AuditAction.USER_REGISTERED);
    }

    // ---- Lockout ----

    /**
     * Counts a wrong password for the email's account, if there is one. The failure that reaches
     * the limit locks the account, and the administrators and the owner are told.
     */
    @Transactional
    public void recordFailedLogin(String email, String address) {
        users.lockByEmail(AppUser.normalizeEmail(email)).filter(AppUser::isEnabled).ifPresent(user -> {
            Instant now = Instant.now();
            if (!user.recordFailedLogin(config.failedLoginsBeforeLock(), now)) {
                return;
            }
            String from = address == null ? "unknown" : address;
            audit.recordIndependently(null, user.getEmail(), AuditAction.ACCOUNT_LOCKED, null, "USER", user.getId(),
                    false, Map.of("failedLogins", config.failedLoginsBeforeLock()));
            notifications.notifyAdmins(NotificationKind.ACCOUNT_LOCKED, "Account locked: " + user.getEmail(),
                    """
                    The account %s (%s) was locked after %d failed sign-in attempts in a row, the last \
                    at %s from %s.

                    The owner can set a new password with "Forgot password"; you will then be asked to \
                    approve it on the Users page. If the owner did not make these attempts, someone may \
                    be guessing passwords."""
                            .formatted(user.getEmail(), user.getDisplayName(), config.failedLoginsBeforeLock(),
                                    WHEN.format(now), from),
                    "/admin/users");
            notifications.emailOnly(user.getEmail(), NotificationKind.ACCOUNT_LOCKED,
                    "Your OpenReferee account has been locked",
                    """
                    Your account was locked after %d failed sign-in attempts in a row, the last at %s. \
                    To unlock it, set a new password with "Forgot password" on the sign-in page; an \
                    administrator will then approve it. If you did not make these attempts, someone may \
                    be trying to guess your password."""
                            .formatted(config.failedLoginsBeforeLock(), WHEN.format(now)),
                    "/forgot-password");
        });
    }

    @Transactional
    public void recordSuccessfulLogin(long userId) {
        users.findById(userId).ifPresent(AppUser::recordSuccessfulLogin);
    }

    @Transactional(readOnly = true)
    public boolean isLocked(long userId) {
        return users.findById(userId).map(AppUser::isLocked).orElse(true);
    }

    /** An administrator approves the new password of a locked account, reopening it. */
    @Transactional
    public AppUser approveUnlock(long userId) {
        AppUser user = userService.get(userId);
        if (!user.isLocked()) {
            throw Errors.conflict("This account is not locked");
        }
        if (user.getUnlockRequestedAt() == null) {
            throw Errors.conflict("The account holder has not set a new password yet");
        }
        user.unlock();
        audit.record(AuditAction.ACCOUNT_UNLOCKED, null, "USER", user.getId(), Map.of());
        sessions.revokeAll(user.getEmail());
        notifications.emailOnly(user.getEmail(), NotificationKind.ACCOUNT_UNLOCKED,
                "Your OpenReferee account has been unlocked",
                "An administrator has approved your new password. You can sign in with it now.", "/login");
        return user;
    }

    /**
     * Reopens a locked administrator account named in the server's configuration when no other
     * administrator could approve it. Only someone who can configure the server can do this.
     */
    @Transactional
    public void unlockConfiguredAdmin(String email) {
        if (email == null || email.isBlank() || users.existsBySystemAdminTrueAndEnabledTrueAndLockedAtIsNull()) {
            return;
        }
        users.findByEmail(AppUser.normalizeEmail(email))
                .filter(u -> u.isSystemAdmin() && u.isEnabled() && u.isLocked())
                .ifPresent(u -> {
                    u.unlock();
                    audit.recordIndependently(null, null, AuditAction.ACCOUNT_UNLOCKED, null, "USER", u.getId(), false,
                            Map.of("by", "server configuration"));
                    log.warn("Unlocked administrator {} from the server configuration", u.getEmail());
                });
    }

    // ---- Password reset ----

    /** Emails a reset link if the address has an enabled account; answers the same either way. */
    @Transactional
    public void requestPasswordReset(String email) {
        String normalized = AppUser.normalizeEmail(email);
        boolean send = throttle.allowsMail(AuditAction.PASSWORD_RESET_REQUESTED, normalized,
                AuditService.clientAddress());
        audit.recordIndependently(null, normalized, AuditAction.PASSWORD_RESET_REQUESTED, null, null, null, false,
                Map.of("emailSent", send));
        if (!send) {
            return;
        }
        users.findByEmail(normalized).filter(AppUser::isEnabled).ifPresent(user -> {
            String token = newToken();
            tokens.save(new EmailToken(EmailToken.Purpose.PASSWORD_RESET, normalized, user.getId(), null, null,
                    hash(token), Instant.now().plus(config.passwordResetLinkLifetime())));
            notifications.emailOnly(normalized, NotificationKind.PASSWORD_RESET_LINK, "Reset your OpenReferee password",
                    """
                    Open the link below to choose a new password. It works once and expires in %d minutes.%s

                    If you did not ask for this, ignore this message; your password is unchanged."""
                            .formatted(config.passwordResetLinkLifetime().toMinutes(), user.isLocked()
                                    ? " Your account is locked, so an administrator will be asked to approve the"
                                            + " new password before you can sign in."
                                    : ""),
                    "/reset-password?token=" + token);
        });
    }

    /**
     * Sets a new password from a reset link and signs the user out everywhere.
     *
     * @return true if the account is locked, so the new password now awaits an administrator
     */
    @Transactional
    public boolean completePasswordReset(String token, String newPassword) {
        Instant now = Instant.now();
        EmailToken t = tokens.findByTokenHash(hash(token))
                .filter(x -> x.usable(EmailToken.Purpose.PASSWORD_RESET, now))
                .orElseThrow(() -> Errors.badRequest("This link is invalid or has expired. Please ask for a new one."));
        Passwords.check(newPassword);
        AppUser user = userService.get(t.getUserId());
        tokens.findByEmailAndPurposeAndUsedAtIsNull(t.getEmail(), EmailToken.Purpose.PASSWORD_RESET)
                .forEach(x -> x.markUsed(now));
        t.markUsed(now);
        user.resetPassword(passwordEncoder.encode(newPassword), now);
        audit.recordIndependently(user.getId(), user.getEmail(), AuditAction.PASSWORD_RESET, null, "USER",
                user.getId(), false, Map.of("locked", user.isLocked()));
        sessions.revokeAll(user.getEmail());
        if (user.isLocked()) {
            notifications.notifyAdmins(NotificationKind.ACCOUNT_UNLOCK_REQUESTED,
                    "Approve new password: " + user.getEmail(),
                    """
                    The owner of the locked account %s (%s) has set a new password through the emailed \
                    reset link, at %s. Approve it on the Users page to reopen the account."""
                            .formatted(user.getEmail(), user.getDisplayName(), WHEN.format(now)),
                    "/admin/users");
        }
        return user.isLocked();
    }

    // ---- Tokens ----

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((token == null ? "" : token).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
