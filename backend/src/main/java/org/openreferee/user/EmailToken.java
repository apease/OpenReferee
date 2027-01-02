package org.openreferee.user;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * A single-use link sent by email. Only the SHA-256 hash of the token is stored. A registration
 * link holds the pending account, which is created only when the link is used.
 */
@Entity
@Table(name = "email_token")
public class EmailToken {

    public enum Purpose {
        REGISTRATION,
        PASSWORD_RESET
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    private Purpose purpose;

    private String email;
    private Long userId;
    private String displayName;
    private String passwordHash;
    private String tokenHash;
    private Instant createdAt;
    private Instant expiresAt;
    private Instant usedAt;

    protected EmailToken() {}

    EmailToken(Purpose purpose, String email, Long userId, String displayName, String passwordHash, String tokenHash,
            Instant expiresAt) {
        this.purpose = purpose;
        this.email = AppUser.normalizeEmail(email);
        this.userId = userId;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
        this.tokenHash = tokenHash;
        this.createdAt = Instant.now();
        this.expiresAt = expiresAt;
    }

    boolean usable(Purpose expected, Instant now) {
        return purpose == expected && usedAt == null && now.isBefore(expiresAt);
    }

    /** Uses up the link; a pending registration's password hash is dropped with it. */
    void markUsed(Instant when) {
        if (usedAt == null) {
            usedAt = when;
        }
        passwordHash = null;
    }

    String getEmail() {
        return email;
    }

    Long getUserId() {
        return userId;
    }

    String getDisplayName() {
        return displayName;
    }

    String getPasswordHash() {
        return passwordHash;
    }
}
