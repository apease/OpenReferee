package org.openreferee.review;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.openreferee.common.JsonColumn;
import org.openreferee.venue.ReviewCriterion;
import tools.jackson.core.type.TypeReference;

/** One round of review of one paper version, with the review form as it stood when it opened. */
@Entity
@Table(name = "review_round")
public class ReviewRound {

    private static final TypeReference<List<ReviewCriterion>> CRITERIA = new TypeReference<>() {};

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long submissionId;
    private int roundNo;
    private int versionNo;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String criteria;

    private Instant createdAt;
    private Instant closedAt;

    protected ReviewRound() {}

    public ReviewRound(long submissionId, int roundNo, int versionNo, String criteriaJson) {
        this.submissionId = submissionId;
        this.roundNo = roundNo;
        this.versionNo = versionNo;
        this.criteria = criteriaJson;
        this.createdAt = Instant.now();
    }

    public boolean isOpen() {
        return closedAt == null;
    }

    public void close(Instant when) {
        this.closedAt = when;
    }

    public Long getId() {
        return id;
    }

    public Long getSubmissionId() {
        return submissionId;
    }

    public int getRoundNo() {
        return roundNo;
    }

    public int getVersionNo() {
        return versionNo;
    }

    public List<ReviewCriterion> getCriteria() {
        return JsonColumn.read(criteria, CRITERIA);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getClosedAt() {
        return closedAt;
    }
}
