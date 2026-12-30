package org.openreferee.submission;

/** Who declared a conflict of interest. */
public enum ConflictSource {
    /** Named by the submitter, for example a competitor or recent collaborator. */
    AUTHOR,
    /** Declared by an invited reviewer when declining. */
    REVIEWER,
    /** Recorded by an editor. */
    EDITOR
}
