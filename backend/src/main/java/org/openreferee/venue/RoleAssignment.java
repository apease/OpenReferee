package org.openreferee.venue;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Grants one user one role in one venue. */
@Entity
@Table(name = "role_assignment")
public class RoleAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long userId;
    private Long venueId;

    @Enumerated(EnumType.STRING)
    private VenueRole role;

    private Instant grantedAt;
    private Long grantedBy;

    protected RoleAssignment() {}

    public RoleAssignment(long userId, long venueId, VenueRole role, Long grantedBy) {
        this.userId = userId;
        this.venueId = venueId;
        this.role = role;
        this.grantedBy = grantedBy;
        this.grantedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getVenueId() {
        return venueId;
    }

    public VenueRole getRole() {
        return role;
    }

    public Instant getGrantedAt() {
        return grantedAt;
    }

    public Long getGrantedBy() {
        return grantedBy;
    }
}
