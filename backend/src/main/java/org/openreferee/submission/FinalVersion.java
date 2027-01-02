package org.openreferee.submission;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * The final version of an accepted paper: its PDF and its LaTeX source archive. It can be submitted
 * only with both, and its files are then fixed for good (the database enforces both rules).
 */
@Entity
@Table(name = "final_version")
public class FinalVersion {

    @Id
    private Long submissionId;

    private String fileKey;
    private String fileName;
    private Long fileSize;
    private String fileSha256;
    private String sourceKey;
    private String sourceName;
    private Long sourceSize;
    private String sourceSha256;
    private Integer sourceFiles;
    private Instant createdAt;
    private Instant submittedAt;

    protected FinalVersion() {}

    FinalVersion(long submissionId) {
        this.submissionId = submissionId;
        this.createdAt = Instant.now();
    }

    boolean isSubmitted() {
        return submittedAt != null;
    }

    boolean hasFile() {
        return fileKey != null;
    }

    boolean hasSource() {
        return sourceKey != null;
    }

    void setFile(String key, String name, long size, String sha256) {
        this.fileKey = key;
        this.fileName = name;
        this.fileSize = size;
        this.fileSha256 = sha256;
    }

    void setSource(String key, String name, long size, String sha256, int files) {
        this.sourceKey = key;
        this.sourceName = name;
        this.sourceSize = size;
        this.sourceSha256 = sha256;
        this.sourceFiles = files;
    }

    void markSubmitted(Instant when) {
        this.submittedAt = when;
    }

    Long getSubmissionId() {
        return submissionId;
    }

    String getFileKey() {
        return fileKey;
    }

    String getFileName() {
        return fileName;
    }

    Long getFileSize() {
        return fileSize;
    }

    String getFileSha256() {
        return fileSha256;
    }

    String getSourceKey() {
        return sourceKey;
    }

    String getSourceName() {
        return sourceName;
    }

    Long getSourceSize() {
        return sourceSize;
    }

    String getSourceSha256() {
        return sourceSha256;
    }

    Integer getSourceFiles() {
        return sourceFiles;
    }

    Instant getSubmittedAt() {
        return submittedAt;
    }
}
