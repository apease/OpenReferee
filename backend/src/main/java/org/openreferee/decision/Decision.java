package org.openreferee.decision;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** An editor's decision on one paper version, with the letter to the authors. Final once released. */
@Entity
@Table(name = "decision")
public class Decision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long submissionId;
    private Long roundId;
    private int versionNo;

    @Enumerated(EnumType.STRING)
    private DecisionOutcome outcome;

    private String letter;
    private Long decidedBy;
    private Instant decidedAt;
    private Instant releasedAt;

    protected Decision() {}

    public Decision(long submissionId, Long roundId, int versionNo, DecisionOutcome outcome, String letter,
            long decidedBy) {
        this.submissionId = submissionId;
        this.roundId = roundId;
        this.versionNo = versionNo;
        this.outcome = outcome;
        this.letter = letter.strip();
        this.decidedBy = decidedBy;
        this.decidedAt = Instant.now();
    }

    /** Changes a decision that has not been released yet. */
    public void revise(DecisionOutcome outcome, String letter) {
        if (isReleased()) {
            throw new IllegalStateException("A released decision cannot be changed");
        }
        this.outcome = outcome;
        this.letter = letter.strip();
        this.decidedAt = Instant.now();
    }

    public void release(Instant when) {
        this.releasedAt = when;
    }

    public boolean isReleased() {
        return releasedAt != null;
    }

    public Long getId() {
        return id;
    }

    public Long getSubmissionId() {
        return submissionId;
    }

    public Long getRoundId() {
        return roundId;
    }

    public int getVersionNo() {
        return versionNo;
    }

    public DecisionOutcome getOutcome() {
        return outcome;
    }

    public String getLetter() {
        return letter;
    }

    public Long getDecidedBy() {
        return decidedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public Instant getReleasedAt() {
        return releasedAt;
    }
}
