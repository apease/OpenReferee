package org.openreferee.venue;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** A journal or conference. */
@Entity
@Table(name = "venue")
public class Venue {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String slug;
    private String name;

    @Enumerated(EnumType.STRING)
    private VenueKind kind;

    private String description = "";

    @Enumerated(EnumType.STRING)
    private VenueAnonymity anonymity = VenueAnonymity.DOUBLE_BLIND;

    private boolean submissionsOpen;
    private Instant createdAt;

    protected Venue() {}

    public Venue(String slug, String name, VenueKind kind) {
        this.slug = slug;
        this.name = name.trim();
        this.kind = kind;
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name.trim();
    }

    public VenueKind getKind() {
        return kind;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description.strip();
    }

    public VenueAnonymity getAnonymity() {
        return anonymity;
    }

    public void setAnonymity(VenueAnonymity anonymity) {
        this.anonymity = anonymity;
    }

    public boolean isSubmissionsOpen() {
        return submissionsOpen;
    }

    public void setSubmissionsOpen(boolean submissionsOpen) {
        this.submissionsOpen = submissionsOpen;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
