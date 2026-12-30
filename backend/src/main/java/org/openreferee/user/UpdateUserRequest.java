package org.openreferee.user;

import jakarta.validation.constraints.Size;

/** An administrator's changes to a user; null fields are left unchanged. */
public record UpdateUserRequest(
        @Size(max = 200) String displayName, Boolean enabled, Boolean systemAdmin, String password) {}
