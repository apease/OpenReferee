package org.openreferee.submission;

/**
 * Where a submission is in the workflow: Draft, Submitted, Screening, Under review, Decision, then
 * Accepted, Rejected or Revision requested.
 */
public enum SubmissionStatus {
    DRAFT,
    SUBMITTED,
    SCREENING,
    UNDER_REVIEW,
    DECISION,
    ACCEPTED,
    REJECTED,
    REVISION_REQUESTED
}
