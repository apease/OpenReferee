package org.openreferee.notification;

/** What a notification is about. */
public enum NotificationKind {
    SUBMISSION_RECEIVED,
    REVISION_RECEIVED,
    NEW_SUBMISSION,
    REVIEW_INVITATION,
    INVITATION_CANCELLED,
    DEADLINE_CHANGED,
    INVITATION_RESPONSE,
    REVIEW_SUBMITTED,
    REVIEW_REMINDER,
    REVIEW_OVERDUE,
    DECISION,
    /** An upload was quarantined; sent to the paper's editors. */
    FILE_QUARANTINED,
    /** A registration link. Sent by email only, never to an inbox. */
    REGISTRATION_LINK,
    /** Someone tried to register an address that already has an account. Email only. */
    REGISTRATION_EXISTS,
    /** A password-reset link. Email only. */
    PASSWORD_RESET_LINK,
    ACCOUNT_LOCKED,
    ACCOUNT_UNLOCK_REQUESTED,
    ACCOUNT_UNLOCKED,
    FINAL_VERSION_RECEIVED;

    /** Kinds whose message carries a secret link, which is removed once the email is sent. */
    public boolean carriesSecret() {
        return this == REGISTRATION_LINK || this == PASSWORD_RESET_LINK;
    }
}
