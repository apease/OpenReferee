package org.openreferee.common;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/** Application settings under the {@code openreferee} prefix. */
@ConfigurationProperties("openreferee")
public record OpenRefereeProperties(
        boolean registrationOpen, Bootstrap bootstrap, Storage storage, Uploads uploads, VirusScan virusScan) {

    /** The administrator account created on first start when no administrator exists. */
    public record Bootstrap(String adminEmail, String adminPassword, String adminName) {}

    /** An S3-compatible object store for uploaded files. */
    public record Storage(
            String endpoint,
            @DefaultValue("us-east-1") String region,
            String bucket,
            String accessKey,
            String secretKey,
            @DefaultValue("true") boolean pathStyle,
            @DefaultValue("false") boolean createBucket) {}

    public record Uploads(@DefaultValue("50MB") DataSize maxSize) {}

    /** A clamd daemon that scans every upload. Disabling it is meant for development only. */
    public record VirusScan(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("localhost") String host,
            @DefaultValue("3310") int port,
            @DefaultValue("60s") Duration timeout) {}
}
