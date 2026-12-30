package org.openreferee.submission;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.openreferee.user.AppUser;

/** A person, named by email, who must neither handle nor review a submission. */
@Entity
@Table(name = "conflict")
public class Conflict {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long submissionId;
    private String email;

    @Enumerated(EnumType.STRING)
    private ConflictSource source;

    private String reason;
    private Long createdBy;
    private Instant createdAt;

    protected Conflict() {}

    public Conflict(long submissionId, String email, ConflictSource source, String reason, Long createdBy) {
        this.submissionId = submissionId;
        this.email = AppUser.normalizeEmail(email);
        this.source = source;
        this.reason = reason == null ? "" : reason.strip();
        this.createdBy = createdBy;
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getSubmissionId() {
        return submissionId;
    }

    public String getEmail() {
        return email;
    }

    public ConflictSource getSource() {
        return source;
    }

    public String getReason() {
        return reason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
