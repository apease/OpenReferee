package org.openreferee.venue;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.openreferee.common.JsonColumn;
import tools.jackson.core.type.TypeReference;

/** A journal or conference. */
@Entity
@Table(name = "venue")
public class Venue {

    private static final TypeReference<List<ReviewCriterion>> CRITERIA = new TypeReference<>() {};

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
    private int reviewDays = 21;
    private boolean holdDecisions;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String reviewCriteria;

    private Instant createdAt;

    private String imageKey;

    private static final String DEFAULT_CRITERIA = JsonColumn.write(List.of(
            new ReviewCriterion("originality", "Originality", "How new are the ideas and results?", 1, 5),
            new ReviewCriterion("soundness", "Technical soundness",
                    "Are the methods and claims correct and well supported?", 1, 5),
            new ReviewCriterion("clarity", "Clarity", "Is the paper clearly written and organised?", 1, 5),
            new ReviewCriterion("relevance", "Relevance", "How well does the paper fit this venue?", 1, 5)));

    protected Venue() {}

    public Venue(String slug, String name, VenueKind kind) {
        this.slug = slug;
        this.name = name.trim();
        this.kind = kind;
        this.reviewCriteria = DEFAULT_CRITERIA;
        this.holdDecisions = kind == VenueKind.CONFERENCE;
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

    /** True if decisions wait for an editor to release them together, as conferences usually do. */
    public boolean isHoldDecisions() {
        return holdDecisions;
    }

    public void setHoldDecisions(boolean holdDecisions) {
        this.holdDecisions = holdDecisions;
    }

    public int getReviewDays() {
        return reviewDays;
    }

    public void setReviewDays(int reviewDays) {
        this.reviewDays = reviewDays;
    }

    public List<ReviewCriterion> getReviewCriteria() {
        return JsonColumn.read(reviewCriteria, CRITERIA);
    }

    /** The criteria as stored, for copying into a review round unchanged. */
    public String getReviewCriteriaJson() {
        return reviewCriteria;
    }

    public void setReviewCriteria(List<ReviewCriterion> criteria) {
        this.reviewCriteria = JsonColumn.write(criteria);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    /** The storage key of the venue's image, or null if it has none. */
    public String getImageKey() {
        return imageKey;
    }

    public void setImageKey(String imageKey) {
        this.imageKey = imageKey;
    }
}
