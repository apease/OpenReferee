package org.openreferee.venue;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** A conference track. New papers cannot be submitted to it after its deadline, if it has one. */
@Entity
@Table(name = "track")
public class Track {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long venueId;
    private String name;
    private String description = "";
    private Instant submissionDeadline;
    private Instant createdAt;

    protected Track() {}

    public Track(long venueId, String name) {
        this.venueId = venueId;
        setName(name);
        this.createdAt = Instant.now();
    }

    /** True if the track has a deadline and it has passed. */
    public boolean isClosed(Instant now) {
        return submissionDeadline != null && !now.isBefore(submissionDeadline);
    }

    public Long getId() {
        return id;
    }

    public Long getVenueId() {
        return venueId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name.strip();
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description == null ? "" : description.strip();
    }

    public Instant getSubmissionDeadline() {
        return submissionDeadline;
    }

    public void setSubmissionDeadline(Instant submissionDeadline) {
        this.submissionDeadline = submissionDeadline;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
