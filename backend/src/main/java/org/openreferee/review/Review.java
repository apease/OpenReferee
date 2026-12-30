package org.openreferee.review;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.openreferee.common.JsonColumn;
import tools.jackson.core.type.TypeReference;

/**
 * A reviewer's evaluation. It is a private draft until submitted; once submitted the database keeps
 * it from changing. Confidential comments are for editors only.
 */
@Entity
@Table(name = "review")
public class Review {

    private static final TypeReference<Map<String, Integer>> SCORES = new TypeReference<>() {};

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long assignmentId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String scores = "{}";

    @Enumerated(EnumType.STRING)
    private Recommendation recommendation;

    private String commentsToAuthor = "";
    private String confidentialComments = "";
    private Instant updatedAt;
    private Instant submittedAt;

    protected Review() {}

    public Review(long assignmentId) {
        this.assignmentId = assignmentId;
        this.updatedAt = Instant.now();
    }

    public void update(Map<String, Integer> scores, Recommendation recommendation, String commentsToAuthor,
            String confidentialComments) {
        this.scores = JsonColumn.write(scores == null ? Map.of() : scores);
        this.recommendation = recommendation;
        this.commentsToAuthor = commentsToAuthor == null ? "" : commentsToAuthor.strip();
        this.confidentialComments = confidentialComments == null ? "" : confidentialComments.strip();
        this.updatedAt = Instant.now();
    }

    public void markSubmitted(Instant when) {
        this.submittedAt = when;
    }

    public boolean isSubmitted() {
        return submittedAt != null;
    }

    public Long getAssignmentId() {
        return assignmentId;
    }

    public Map<String, Integer> getScores() {
        return JsonColumn.read(scores, SCORES);
    }

    public Recommendation getRecommendation() {
        return recommendation;
    }

    public String getCommentsToAuthor() {
        return commentsToAuthor;
    }

    public String getConfidentialComments() {
        return confidentialComments;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }
}
