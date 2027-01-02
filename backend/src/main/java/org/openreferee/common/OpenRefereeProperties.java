package org.openreferee.common;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/** Application settings under the {@code openreferee} prefix. */
@ConfigurationProperties("openreferee")
public record OpenRefereeProperties(
        boolean registrationOpen,
        String publicUrl,
        Bootstrap bootstrap,
        Storage storage,
        Uploads uploads,
        VirusScan virusScan,
        Mail mail,
        Security security) {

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

    /**
     * Limits on uploaded files, and the one directory where uploads in progress may be written.
     *
     * @param tempDir where the servlet container spools multipart uploads; created owner-only at
     *     start-up. Nothing else in the application writes uploaded content to the file system.
     * @param sourceMaxSize the largest LaTeX source archive accepted
     * @param sourceMaxFiles the most entries a source archive may hold
     * @param sourceMaxUnpackedSize the most all entries of a source archive may unpack to
     * @param sourceMaxRatio the highest unpacked-to-packed size ratio accepted, for the archive as a
     *     whole and for each entry; zip bombs exceed it
     */
    public record Uploads(
            @DefaultValue("50MB") DataSize maxSize,
            String tempDir,
            @DefaultValue("50MB") DataSize sourceMaxSize,
            @DefaultValue("2000") int sourceMaxFiles,
            @DefaultValue("500MB") DataSize sourceMaxUnpackedSize,
            @DefaultValue("100") int sourceMaxRatio) {}

    /**
     * Outgoing email. Messages are queued in the database and retried with growing delays; after
     * {@code maxAttempts} failures a message is marked failed.
     */
    public record Mail(
            @DefaultValue("OpenReferee <no-reply@openreferee.local>") String from,
            @DefaultValue("10") int maxAttempts,
            @DefaultValue("20") int batchSize) {}

    /**
     * Protection against password guessing and abuse of the emailed links.
     *
     * @param maxFailedLoginsPerAddress sign-in is refused for a client address with this many
     *     failures within the window
     * @param failedLoginsBeforeLock consecutive failed sign-ins that lock an account until its owner
     *     resets the password and an administrator approves it
     * @param mailRequestsPerEmail registration and password-reset emails sent to one address per
     *     hour; further requests are accepted but send nothing
     * @param mailRequestsPerAddress registration and password-reset requests accepted from one client
     *     address per hour
     */
    public record Security(
            @DefaultValue("20") int maxFailedLoginsPerAddress,
            @DefaultValue("15m") Duration failedLoginWindow,
            @DefaultValue("3") int failedLoginsBeforeLock,
            @DefaultValue("3") int mailRequestsPerEmail,
            @DefaultValue("20") int mailRequestsPerAddress,
            @DefaultValue("24h") Duration registrationLinkLifetime,
            @DefaultValue("1h") Duration passwordResetLinkLifetime) {}

    /** A clamd daemon that scans every upload. Disabling it is meant for development only. */
    public record VirusScan(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("localhost") String host,
            @DefaultValue("3310") int port,
            @DefaultValue("60s") Duration timeout) {}
}
