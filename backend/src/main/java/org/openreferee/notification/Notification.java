package org.openreferee.notification;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

/**
 * A message to one person: an entry in their in-app inbox when they have an account, and an email
 * in the outgoing queue until it is sent or has failed too many times.
 */
@Entity
@Table(name = "notification")
public class Notification {

    private static final Duration MAX_BACKOFF = Duration.ofHours(6);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long userId;
    private String toEmail;

    @Enumerated(EnumType.STRING)
    private NotificationKind kind;

    private String subject;
    private String body;
    private String link;
    private Instant createdAt;
    private Instant readAt;
    private Instant sentAt;
    private int attempts;
    private Instant nextAttemptAt;
    private String lastError;
    private Instant failedAt;

    protected Notification() {}

    public Notification(Long userId, String toEmail, NotificationKind kind, String subject, String body, String link) {
        this.userId = userId;
        this.toEmail = toEmail;
        this.kind = kind;
        this.subject = subject;
        this.body = body;
        this.link = link;
        this.createdAt = Instant.now();
        this.nextAttemptAt = this.createdAt;
    }

    /** Records a successful send. A secret link is dropped from the queue once it has gone out. */
    public void markSent(Instant when) {
        this.sentAt = when;
        this.attempts++;
        this.lastError = null;
        if (kind.carriesSecret()) {
            this.link = null;
        }
    }

    /** Records a failed send and schedules a retry with exponential backoff, or gives up. */
    public void recordFailure(String error, Instant when, int maxAttempts) {
        this.attempts++;
        this.lastError = error == null ? "unknown error" : error.substring(0, Math.min(error.length(), 1000));
        if (attempts >= maxAttempts) {
            this.failedAt = when;
        } else {
            Duration delay = Duration.ofMinutes(1L << Math.min(attempts - 1, 20));
            this.nextAttemptAt = when.plus(delay.compareTo(MAX_BACKOFF) > 0 ? MAX_BACKOFF : delay);
        }
    }

    /** Puts a message that gave up back in the queue for immediate sending. */
    public void retry(Instant when) {
        this.failedAt = null;
        this.attempts = 0;
        this.nextAttemptAt = when;
    }

    public void markRead(Instant when) {
        if (readAt == null) {
            readAt = when;
        }
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getToEmail() {
        return toEmail;
    }

    public NotificationKind getKind() {
        return kind;
    }

    public String getSubject() {
        return subject;
    }

    public String getBody() {
        return body;
    }

    public String getLink() {
        return link;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getReadAt() {
        return readAt;
    }

    public Instant getSentAt() {
        return sentAt;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getFailedAt() {
        return failedAt;
    }
}
