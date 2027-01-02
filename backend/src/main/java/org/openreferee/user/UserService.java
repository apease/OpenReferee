package org.openreferee.user;

import java.util.Map;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.common.Errors;
import org.openreferee.common.Passwords;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates and changes user accounts, recording each change in the audit log. */
@Service
public class UserService {

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;

    public UserService(AppUserRepository users, PasswordEncoder passwordEncoder, AuditService audit) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.audit = audit;
    }

    /**
     * Creates an account.
     *
     * @param action {@link AuditAction#USER_REGISTERED} for self-registration, or
     *     {@link AuditAction#USER_CREATED} when an administrator creates it
     */
    @Transactional
    public AppUser create(String email, String displayName, String password, boolean systemAdmin, AuditAction action) {
        Passwords.check(password);
        return createWithHash(email, displayName, passwordEncoder.encode(password), systemAdmin, action);
    }

    /** Creates an account whose password was checked and hashed earlier, as at registration. */
    @Transactional
    AppUser createWithHash(String email, String displayName, String passwordHash, boolean systemAdmin,
            AuditAction action) {
        String normalized = AppUser.normalizeEmail(email);
        if (users.existsByEmail(normalized)) {
            throw Errors.conflict("An account with this email already exists");
        }
        AppUser user = new AppUser(normalized, displayName, passwordHash);
        user.setSystemAdmin(systemAdmin);
        users.save(user);
        audit.record(action, null, "USER", user.getId(), Map.of("email", normalized, "systemAdmin", systemAdmin));
        return user;
    }

    @Transactional
    public void changePassword(long userId, String currentPassword, String newPassword) {
        AppUser user = get(userId);
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw Errors.badRequest("Current password is incorrect");
        }
        Passwords.check(newPassword);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        audit.record(AuditAction.PASSWORD_CHANGED, null, "USER", userId, Map.of());
    }

    /** Applies an administrator's changes; null fields are left unchanged. */
    @Transactional
    public AppUser update(long actorId, long userId, UpdateUserRequest req) {
        AppUser user = get(userId);
        if (actorId == userId
                && (Boolean.FALSE.equals(req.enabled()) || Boolean.FALSE.equals(req.systemAdmin()))) {
            throw Errors.badRequest("Administrators cannot disable or demote themselves");
        }
        Map<String, Object> changes = new java.util.LinkedHashMap<>();
        if (req.displayName() != null && !req.displayName().isBlank()) {
            user.setDisplayName(req.displayName());
            changes.put("displayName", user.getDisplayName());
        }
        if (req.enabled() != null) {
            user.setEnabled(req.enabled());
            changes.put("enabled", req.enabled());
        }
        if (req.systemAdmin() != null) {
            user.setSystemAdmin(req.systemAdmin());
            changes.put("systemAdmin", req.systemAdmin());
        }
        if (req.password() != null) {
            Passwords.check(req.password());
            user.resetPassword(passwordEncoder.encode(req.password()), java.time.Instant.now());
            changes.put("passwordReset", true);
        }
        audit.record(AuditAction.USER_UPDATED, null, "USER", userId, changes);
        return user;
    }

    public AppUser get(long userId) {
        return users.findById(userId).orElseThrow(() -> Errors.notFound("User"));
    }

    public AppUser getByEmail(String email) {
        return users.findByEmail(AppUser.normalizeEmail(email)).orElseThrow(() -> Errors.notFound("User"));
    }
}
