package org.openreferee.user;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;

/** A person who can sign in. Venue roles are held separately in role assignments. */
@Entity
@Table(name = "app_user")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String email;
    private String displayName;
    private String passwordHash;
    private boolean systemAdmin;
    private boolean enabled = true;
    private Instant createdAt;
    private int failedLogins;
    private Instant lockedAt;
    private Instant unlockRequestedAt;

    protected AppUser() {}

    public AppUser(String email, String displayName, String passwordHash) {
        this.email = normalizeEmail(email);
        this.displayName = displayName.trim();
        this.passwordHash = passwordHash;
        this.createdAt = Instant.now();
    }

    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName.trim();
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public boolean isSystemAdmin() {
        return systemAdmin;
    }

    public void setSystemAdmin(boolean systemAdmin) {
        this.systemAdmin = systemAdmin;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    /** True if repeated failed sign-ins locked the account and an administrator has not yet unlocked it. */
    public boolean isLocked() {
        return lockedAt != null;
    }

    public Instant getLockedAt() {
        return lockedAt;
    }

    /** When the owner of a locked account set a new password, which now awaits an administrator. */
    public Instant getUnlockRequestedAt() {
        return unlockRequestedAt;
    }

    /**
     * Counts a failed sign-in and locks the account when the count reaches the limit.
     *
     * @return true if this failure locked the account
     */
    boolean recordFailedLogin(int limit, Instant now) {
        failedLogins++;
        if (lockedAt == null && failedLogins >= limit) {
            lockedAt = now;
            unlockRequestedAt = null;
            return true;
        }
        return false;
    }

    void recordSuccessfulLogin() {
        failedLogins = 0;
    }

    /** Sets a new password; on a locked account this asks an administrator to approve it. */
    void resetPassword(String passwordHash, Instant now) {
        this.passwordHash = passwordHash;
        this.failedLogins = 0;
        if (lockedAt != null) {
            unlockRequestedAt = now;
        }
    }

    void unlock() {
        lockedAt = null;
        unlockRequestedAt = null;
        failedLogins = 0;
    }
}
