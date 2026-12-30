package org.openreferee.decision;

import org.openreferee.submission.SubmissionStatus;

/** What an editor decides about a paper version, and the status the paper moves to. */
public enum DecisionOutcome {
    ACCEPT(SubmissionStatus.ACCEPTED),
    MINOR_REVISION(SubmissionStatus.REVISION_REQUESTED),
    MAJOR_REVISION(SubmissionStatus.REVISION_REQUESTED),
    REJECT(SubmissionStatus.REJECTED);

    private final SubmissionStatus resultingStatus;

    DecisionOutcome(SubmissionStatus resultingStatus) {
        this.resultingStatus = resultingStatus;
    }

    public SubmissionStatus resultingStatus() {
        return resultingStatus;
    }

    public boolean requestsRevision() {
        return resultingStatus == SubmissionStatus.REVISION_REQUESTED;
    }
}
