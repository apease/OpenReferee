package org.openreferee.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Application settings under the {@code openreferee} prefix. */
@ConfigurationProperties("openreferee")
public record OpenRefereeProperties(boolean registrationOpen, Bootstrap bootstrap) {

    /** The administrator account created on first start when no administrator exists. */
    public record Bootstrap(String adminEmail, String adminPassword, String adminName) {}
}
