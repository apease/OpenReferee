package org.openreferee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

/**
 * The first release's key test: one paper goes from submission through a revision to acceptance,
 * and at each stage every role is checked against what it must not see or do.
 */
class FullWorkflowIntegrationTest extends WorkflowTest {

    private static final byte[] REVISED_PDF =
            "%PDF-1.7\nrevised paper\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

    @Test
    void paperGoesFromSubmissionThroughRevisionToAcceptance() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person editor = editorOf(venueId);
        Person author = person();
        Person reviewer1 = person();
        Person reviewer2 = person();
        Person outsider = person();
        String coauthor = uniqueEmail();

        // Submission: the author submits; editors are told, and nobody else can see the paper.
        long id = body(mvc.perform(jsonPost("/api/venues/" + venueId + "/submissions", Map.of(
                        "title", "Careful Testing", "abstractText", "We test carefully.",
                        "authors", List.of(
                                Map.of("name", "Ada Author", "email", author.email(), "corresponding", true),
                                Map.of("name", "Cy Coauthor", "email", coauthor, "corresponding", true))))
                        .session(author.session()))
                .andExpect(status().isCreated())).get("id").asLong();
        mvc.perform(multipart("/api/submissions/" + id + "/file")
                        .file(new MockMultipartFile("file", "paper.pdf", "application/pdf", PDF))
                        .with(csrf()).session(author.session()))
                .andExpect(status().isOk());
        post(author.session(), "/api/submissions/" + id + "/submit").andExpect(status().isOk());
        sendMail();
        assertThat(mail.to(editor.email())).anyMatch(m -> m.getSubject().contains("New submission"));
        assertThat(mail.to(author.email())).anyMatch(m -> m.getSubject().contains("Submission received"));
        mvc.perform(get("/api/submissions/" + id).session(outsider.session())).andExpect(status().isForbidden());

        // Round 1: two reviewers; the editor alone sees reviews and confidential comments.
        post(editor.session(), "/api/submissions/" + id + "/screening").andExpect(status().isOk());
        long round1 = startRound(editor, id);
        long a1 = invite(editor, round1, reviewer1);
        long a2 = invite(editor, round1, reviewer2);
        sendMail();
        assertThat(mail.to(reviewer1.email()))
                .anyMatch(m -> m.getSubject().startsWith("Invitation to review")
                        && m.getText().contains("http://openreferee.test/reviews/" + a1)
                        && !m.getText().contains("Ada Author"));
        review(reviewer1, a1, "MAJOR_REVISION", "Needs a related-work section.", "R1 SECRET: weak novelty");
        review(reviewer2, a2, "MINOR_REVISION", "Fix the typos in section 2.", "R2 SECRET: fine");
        mvc.perform(get("/api/assignments/" + a1).session(reviewer2.session())).andExpect(status().isForbidden());
        mvc.perform(get("/api/submissions/" + id + "/rounds").session(reviewer1.session()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/submissions/" + id + "/rounds").session(author.session()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/submissions/" + id + "/decisions").session(reviewer1.session()))
                .andExpect(status().isForbidden());
        decide(editor, id, "MAJOR_REVISION", "Too early").andExpect(status().isConflict());

        // Decision 1: major revision, released to the authors without reviewer identities.
        post(editor.session(), "/api/submissions/" + id + "/rounds/close").andExpect(status().isOk());
        String draft = body(mvc.perform(get("/api/submissions/" + id + "/decision-letter")
                        .param("outcome", "MAJOR_REVISION").session(editor.session())))
                .get("letter").asString();
        assertThat(draft).startsWith("Dear Ada Author and Cy Coauthor,").contains("major revisions");
        decide(author, id, "ACCEPT", "Self-accepted").andExpect(status().isForbidden());
        decide(editor, id, "MAJOR_REVISION", draft)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reviews.length()").value(2));
        var mine = body(mvc.perform(get("/api/submissions/" + id + "/decisions").session(author.session())));
        String authorView = mine.toString();
        assertThat(authorView).contains("Reviewer 1", "Needs a related-work section.", "Fix the typos")
                .doesNotContain("SECRET", reviewer1.email(), reviewer2.email(), "Test " + reviewer1.email());
        assertThat(mine.get(0).get("reviews").get(0).get("reviewerName").isNull()).isTrue();
        sendMail();
        for (String to : List.of(author.email(), coauthor)) {
            assertThat(mail.to(to)).anyMatch(m -> m.getSubject().startsWith("Decision on your submission")
                    && m.getText().contains("Needs a related-work section.") && !m.getText().contains("SECRET"));
        }
        mvc.perform(get("/api/submissions/" + id).session(author.session()))
                .andExpect(jsonPath("$.status").value("REVISION_REQUESTED"))
                .andExpect(jsonPath("$.currentVersion").value(2))
                .andExpect(jsonPath("$.permissions.submit").value(true));

        // Revision: a new version with a response to the reviewers; version 1 is untouched.
        post(author.session(), "/api/submissions/" + id + "/submit").andExpect(status().isBadRequest());
        mvc.perform(put("/api/submissions/" + id).with(csrf()).session(author.session())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "title", "Careful Testing, Revised", "abstractText", "We test more carefully.",
                                "authors", List.of(Map.of("name", "Ada Author", "email", author.email(),
                                        "corresponding", true)),
                                "responseToReviewers", "We added related work in section 2."))))
                .andExpect(status().isOk());
        mvc.perform(multipart("/api/submissions/" + id + "/file")
                        .file(new MockMultipartFile("file", "revised.pdf", "application/pdf", REVISED_PDF))
                        .with(csrf()).session(author.session()))
                .andExpect(status().isOk());
        post(author.session(), "/api/submissions/" + id + "/submit")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.versions[0].title").value("Careful Testing"))
                .andExpect(jsonPath("$.versions[1].title").value("Careful Testing, Revised"));
        mvc.perform(get("/api/submissions/" + id + "/versions/1/file").session(author.session()))
                .andExpect(result -> assertThat(result.getResponse().getContentAsByteArray()).isEqualTo(PDF));

        // Round 2: one reviewer returns and sees the response; the other has no access to version 2.
        long round2 = startRound(editor, id);
        long a3 = invite(editor, round2, reviewer1);
        mvc.perform(get("/api/assignments/" + a3).session(reviewer1.session()))
                .andExpect(jsonPath("$.versionNo").value(2))
                .andExpect(jsonPath("$.responseToReviewers").value("We added related work in section 2."))
                .andExpect(jsonPath("$.authorsHidden").value(true));
        review(reviewer1, a3, "ACCEPT", "All my concerns are addressed.", "R1 SECRET again");
        mvc.perform(get("/api/submissions/" + id + "/versions/2/file").session(reviewer1.session()))
                .andExpect(status().isOk());
        mvc.perform(get("/api/submissions/" + id + "/versions/2/file").session(reviewer2.session()))
                .andExpect(status().isForbidden());

        // Decision 2: acceptance. The author sees both decisions, and nothing confidential.
        post(editor.session(), "/api/submissions/" + id + "/rounds/close").andExpect(status().isOk());
        decide(editor, id, "ACCEPT", "Dear Ada Author,\n\nYour paper has been accepted.").andExpect(status().isCreated());
        mvc.perform(get("/api/submissions/" + id).session(author.session()))
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.permissions.editContent").value(false));
        mvc.perform(get("/api/submissions/" + id + "/decisions").session(author.session()))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].outcome").value("ACCEPT"))
                .andExpect(jsonPath("$[1].roundNo").value(2))
                .andExpect(jsonPath("$[1].reviews[0].commentsToAuthor").value("All my concerns are addressed."));
        decide(editor, id, "REJECT", "Changed our minds").andExpect(status().isConflict());
        mvc.perform(get("/api/notifications").session(author.session()))
                .andExpect(jsonPath("$.items[0].kind").value("DECISION"));
        mvc.perform(get("/api/submissions/" + id + "/decisions").session(outsider.session()))
                .andExpect(status().isForbidden());
    }
}
