package org.openreferee.submission;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * An upload the security checks found suspicious, kept under the storage area's quarantine prefix
 * as evidence. Rows are never changed or removed (the database enforces this).
 */
@Entity
@Table(name = "quarantined_file")
public class QuarantinedFile {

    /** Which upload of a submission the file was. */
    public enum Kind {
        PAPER,
        FINAL_PAPER,
        SOURCE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long submissionId;
    private long venueId;
    private Long uploaderId;
    private String uploaderEmail;
    private String ipAddress;

    @Enumerated(EnumType.STRING)
    private Kind fileKind;

    private String fileName;
    private long fileSize;
    private String fileSha256;
    private String reason;
    private String storageKey;
    private String originalKey;
    private Instant quarantinedAt;

    protected QuarantinedFile() {}

    QuarantinedFile(Submission s, Long uploaderId, String uploaderEmail, String ipAddress, Kind kind, String fileName,
            long fileSize, String fileSha256, String reason, String storageKey, String originalKey) {
        this.submissionId = s.getId();
        this.venueId = s.getVenueId();
        this.uploaderId = uploaderId;
        this.uploaderEmail = uploaderEmail;
        this.ipAddress = ipAddress;
        this.fileKind = kind;
        this.fileName = fileName;
        this.fileSize = fileSize;
        this.fileSha256 = fileSha256;
        this.reason = reason.length() > 1000 ? reason.substring(0, 1000) : reason;
        this.storageKey = storageKey;
        this.originalKey = originalKey;
        this.quarantinedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Instant getQuarantinedAt() {
        return quarantinedAt;
    }

    public String getStorageKey() {
        return storageKey;
    }

    Kind kind() {
        return fileKind;
    }

    String fileName() {
        return fileName;
    }

    long size() {
        return fileSize;
    }

    String sha256() {
        return fileSha256;
    }

    String reason() {
        return reason;
    }

    String ipAddress() {
        return ipAddress;
    }
}
