package org.openreferee.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One entry in the append-only audit log. The database rejects updates and deletes. */
@Entity
@Immutable
@Table(name = "audit_event")
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Instant occurredAt;
    private Long actorId;
    private String actorEmail;

    @Enumerated(EnumType.STRING)
    private AuditAction action;

    private Long venueId;
    private String targetType;
    private Long targetId;
    private boolean adminOverride;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String details;

    private String ipAddress;

    protected AuditEvent() {}

    AuditEvent(
            Long actorId,
            String actorEmail,
            AuditAction action,
            Long venueId,
            String targetType,
            Long targetId,
            boolean adminOverride,
            String details,
            String ipAddress) {
        this.occurredAt = Instant.now();
        this.actorId = actorId;
        this.actorEmail = actorEmail;
        this.action = action;
        this.venueId = venueId;
        this.targetType = targetType;
        this.targetId = targetId;
        this.adminOverride = adminOverride;
        this.details = details;
        this.ipAddress = ipAddress;
    }

    public Long getId() {
        return id;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Long getActorId() {
        return actorId;
    }

    public String getActorEmail() {
        return actorEmail;
    }

    public AuditAction getAction() {
        return action;
    }

    public Long getVenueId() {
        return venueId;
    }

    public String getTargetType() {
        return targetType;
    }

    public Long getTargetId() {
        return targetId;
    }

    public boolean isAdminOverride() {
        return adminOverride;
    }

    public String getDetails() {
        return details;
    }

    public String getIpAddress() {
        return ipAddress;
    }
}
