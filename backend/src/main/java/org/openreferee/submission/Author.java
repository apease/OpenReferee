package org.openreferee.submission;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** An author of a submission, in byline order. Authors need not have accounts. */
@Entity
@Table(name = "author")
public class Author {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long submissionId;
    private int position;
    private String name;
    private String email;
    private String affiliation;
    private boolean corresponding;

    protected Author() {}

    public Author(long submissionId, int position, String name, String email, String affiliation,
            boolean corresponding) {
        this.submissionId = submissionId;
        this.position = position;
        this.name = name.strip();
        this.email = email == null || email.isBlank() ? null : email.strip().toLowerCase(java.util.Locale.ROOT);
        this.affiliation = affiliation == null ? "" : affiliation.strip();
        this.corresponding = corresponding;
    }

    public Long getSubmissionId() {
        return submissionId;
    }

    public int getPosition() {
        return position;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getAffiliation() {
        return affiliation;
    }

    public boolean isCorresponding() {
        return corresponding;
    }
}
