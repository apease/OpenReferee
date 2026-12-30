package org.openreferee.submission;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * One version of a paper. Once submitted, its file is fixed for good (the database enforces this);
 * a revision is a new version.
 */
@Entity
@Table(name = "paper_version")
public class PaperVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long submissionId;
    private int versionNo;
    private String title;

    @Column(name = "abstract")
    private String abstractText = "";

    private String keywords = "";
    private String responseToReviewers = "";
    private String fileKey;
    private String fileName;
    private Long fileSize;
    private String fileSha256;
    private Instant createdAt;
    private Instant submittedAt;

    protected PaperVersion() {}

    public PaperVersion(long submissionId, int versionNo) {
        this.submissionId = submissionId;
        this.versionNo = versionNo;
        this.createdAt = Instant.now();
    }

    public boolean isSubmitted() {
        return submittedAt != null;
    }

    public boolean hasFile() {
        return fileKey != null;
    }

    public void setContent(String title, String abstractText, List<String> keywords) {
        this.title = title.strip();
        this.abstractText = abstractText == null ? "" : abstractText.strip();
        this.keywords = keywords == null
                ? ""
                : String.join("\n", keywords.stream().map(String::strip).filter(k -> !k.isEmpty()).toList());
    }

    public void setResponseToReviewers(String response) {
        this.responseToReviewers = response == null ? "" : response.strip();
    }

    public String getResponseToReviewers() {
        return responseToReviewers;
    }

    public void setFile(String key, String name, long size, String sha256) {
        this.fileKey = key;
        this.fileName = name;
        this.fileSize = size;
        this.fileSha256 = sha256;
    }

    public void markSubmitted(Instant when) {
        this.submittedAt = when;
    }

    public Long getId() {
        return id;
    }

    public Long getSubmissionId() {
        return submissionId;
    }

    public int getVersionNo() {
        return versionNo;
    }

    public String getTitle() {
        return title;
    }

    public String getAbstractText() {
        return abstractText;
    }

    public List<String> getKeywords() {
        return keywords.isEmpty() ? List.of() : Arrays.asList(keywords.split("\n"));
    }

    public String getFileKey() {
        return fileKey;
    }

    public String getFileName() {
        return fileName;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public String getFileSha256() {
        return fileSha256;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }
}
