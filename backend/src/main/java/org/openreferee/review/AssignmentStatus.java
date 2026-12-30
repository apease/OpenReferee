package org.openreferee.review;

/** The life of a review invitation: Invited, then Accepted and Submitted, or Declined or Cancelled. */
public enum AssignmentStatus {
    INVITED,
    ACCEPTED,
    DECLINED,
    SUBMITTED,
    CANCELLED
}
