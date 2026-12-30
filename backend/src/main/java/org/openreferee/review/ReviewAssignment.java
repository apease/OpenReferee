package org.openreferee.review;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** An invitation to one reviewer to review one round, with its deadline. */
@Entity
@Table(name = "review_assignment")
public class ReviewAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long roundId;
    private Long reviewerId;

    @Enumerated(EnumType.STRING)
    private AssignmentStatus status = AssignmentStatus.INVITED;

    private Long invitedBy;
    private Instant invitedAt;
    private Instant respondedAt;
    private Instant dueAt;
    private String declineReason;
    private Instant reminderSentAt;
    private Instant overdueNoticeSentAt;

    protected ReviewAssignment() {}

    public ReviewAssignment(long roundId, long reviewerId, long invitedBy, Instant dueAt) {
        this.roundId = roundId;
        this.reviewerId = reviewerId;
        reinvite(invitedBy, dueAt);
    }

    /** Invites again after a decline or cancellation. */
    public void reinvite(long invitedBy, Instant dueAt) {
        this.status = AssignmentStatus.INVITED;
        this.invitedBy = invitedBy;
        this.invitedAt = Instant.now();
        this.respondedAt = null;
        this.declineReason = null;
        setDueAt(dueAt);
    }

    /** True if the reviewer has agreed to review but has not yet submitted, and the deadline has passed. */
    public boolean isOverdue(Instant now) {
        return (status == AssignmentStatus.INVITED || status == AssignmentStatus.ACCEPTED) && dueAt.isBefore(now);
    }

    public void respond(AssignmentStatus status, String declineReason) {
        this.status = status;
        this.declineReason = declineReason;
        this.respondedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getRoundId() {
        return roundId;
    }

    public Long getReviewerId() {
        return reviewerId;
    }

    public AssignmentStatus getStatus() {
        return status;
    }

    public void setStatus(AssignmentStatus status) {
        this.status = status;
    }

    public Instant getInvitedAt() {
        return invitedAt;
    }

    public Instant getRespondedAt() {
        return respondedAt;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    /** Sets the deadline; reminders are sent again relative to the new one. */
    public void setDueAt(Instant dueAt) {
        this.dueAt = dueAt;
        this.reminderSentAt = null;
        this.overdueNoticeSentAt = null;
    }

    public Long getInvitedBy() {
        return invitedBy;
    }

    public void markReminderSent(Instant when) {
        this.reminderSentAt = when;
    }

    public void markOverdueNoticeSent(Instant when) {
        this.overdueNoticeSentAt = when;
    }

    public String getDeclineReason() {
        return declineReason;
    }
}
