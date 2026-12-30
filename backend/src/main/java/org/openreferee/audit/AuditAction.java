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
    /** An administrator used powers beyond their own venue roles. */
    ADMIN_OVERRIDE
}
