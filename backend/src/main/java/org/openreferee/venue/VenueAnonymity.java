package org.openreferee.venue;

/** Who can see whose identity during review. */
public enum VenueAnonymity {
    /** Reviewers do not see authors, and authors do not see reviewers. */
    DOUBLE_BLIND,
    /** Reviewers see authors; authors do not see reviewers. */
    SINGLE_BLIND,
    /** Everyone sees everyone. */
    OPEN
}
