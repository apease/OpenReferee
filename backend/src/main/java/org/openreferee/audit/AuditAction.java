package org.openreferee.audit;

/** The kinds of event recorded in the audit log. */
public enum AuditAction {
    BOOTSTRAP_ADMIN,
    LOGIN,
    LOGIN_FAILED,
    LOGOUT,
    USER_REGISTERED,
    USER_CREATED,
    USER_UPDATED,
    PASSWORD_CHANGED,
    VENUE_CREATED,
    VENUE_UPDATED,
    ROLE_GRANTED,
    ROLE_REVOKED,
    SUBMISSION_CREATED,
    SUBMISSION_UPDATED,
    SUBMISSION_DELETED,
    SUBMISSION_SUBMITTED,
    SUBMISSION_STATUS_CHANGED,
    FILE_UPLOADED,
    /** An upload was refused because the virus scanner found malware. */
    FILE_REJECTED,
    /** An upload, or a stored file on rescanning, failed the security checks and was quarantined. */
    FILE_QUARANTINED,
    FILE_DOWNLOADED,
    CONFLICT_DECLARED,
    CONFLICT_REMOVED,
    REVIEW_ROUND_STARTED,
    REVIEWER_INVITED,
    INVITATION_ACCEPTED,
    INVITATION_DECLINED,
    INVITATION_CANCELLED,
    REVIEW_DEADLINE_CHANGED,
    REVIEW_SUBMITTED,
    REVIEW_ROUND_CLOSED,
    DECISION_RECORDED,
    DECISION_UPDATED,
    DECISIONS_RELEASED,
    TRACK_CREATED,
    TRACK_UPDATED,
    TRACK_DELETED,
    BULK_ASSIGNMENT,
    MAIL_RETRIED,
    /** An administrator used powers beyond their own venue roles. */
    ADMIN_OVERRIDE,
    /** An administrator began viewing the site as a holder of one venue role. */
    VIEW_AS_STARTED,
    VIEW_AS_ENDED,
    /** Someone asked to register; the account is created only when the emailed link is used. */
    REGISTRATION_REQUESTED,
    PASSWORD_RESET_REQUESTED,
    PASSWORD_RESET,
    /** Repeated failed sign-ins locked an account. */
    ACCOUNT_LOCKED,
    /** An administrator approved the new password of a locked account. */
    ACCOUNT_UNLOCKED,
    FINAL_VERSION_UPLOADED,
    FINAL_VERSION_SUBMITTED
}
