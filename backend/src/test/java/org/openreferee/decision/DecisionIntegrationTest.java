package org.openreferee.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.openreferee.WorkflowTest;

class DecisionIntegrationTest extends WorkflowTest {

    @Test
    void papersCanBeDeskRejectedButNotAcceptedWithoutReview() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person editor = editorOf(venueId);
        Person author = person();
        long id = submitPaper(author.session(), venueId, author.email());
        mvc.perform(get("/api/submissions/" + id + "/decision-options").session(editor.session()))
                .andExpect(jsonPath("$.outcomes[0]").value("REJECT"))
                .andExpect(jsonPath("$.outcomes.length()").value(1));
        decide(editor, id, "ACCEPT", "Looks great").andExpect(status().isConflict());
        decide(editor, id, "REJECT", "Out of scope for this journal.")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roundNo").isEmpty())
                .andExpect(jsonPath("$.reviews").isEmpty());
        mvc.perform(get("/api/submissions/" + id).session(author.session()))
                .andExpect(jsonPath("$.status").value("REJECTED"));
        assertThatThrownBy(() -> jdbc.update("update decision set letter = 'x' where submission_id = ?", id))
                .hasMessageContaining("cannot be changed");
    }

    @Test
    void closingARoundCancelsOutstandingInvitations() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person editor = editorOf(venueId);
        Person author = person();
        Person done = person();
        Person slow = person();
        long id = submitPaper(author.session(), venueId, author.email());
        long round = startRound(editor, id);
        long a1 = invite(editor, round, done);
        long a2 = invite(editor, round, slow);
        review(done, a1, "ACCEPT", "Good.", "");
        decide(editor, id, "ACCEPT", "Accepted").andExpect(status().isConflict());
        post(editor.session(), "/api/submissions/" + id + "/rounds/close")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rounds[0].closedAt").isNotEmpty())
                .andExpect(jsonPath("$.rounds[0].assignments[1].status").value("CANCELLED"));
        mvc.perform(get("/api/assignments/" + a2).session(slow.session())).andExpect(status().isForbidden());
        sendMail();
        assertThat(mail.to(slow.email())).anyMatch(m -> m.getSubject().startsWith("Review no longer needed"));
        post(editor.session(), "/api/submissions/" + id + "/rounds/close").andExpect(status().isConflict());
    }

    @Test
    void openReviewNamesReviewersToAuthors() throws Exception {
        long venueId = openVenue("OPEN");
        Person editor = editorOf(venueId);
        Person author = person();
        Person reviewer = person();
        long id = submitPaper(author.session(), venueId, author.email());
        long a = invite(editor, startRound(editor, id), reviewer);
        review(reviewer, a, "ACCEPT", "Good.", "");
        post(editor.session(), "/api/submissions/" + id + "/rounds/close").andExpect(status().isOk());
        decide(editor, id, "ACCEPT", "Accepted").andExpect(status().isCreated());
        mvc.perform(get("/api/submissions/" + id + "/decisions").session(author.session()))
                .andExpect(jsonPath("$[0].reviews[0].reviewerName").value("Test " + reviewer.email()));
    }

    @Test
    void onlyHandlingEditorsDecide() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person editor = editorOf(venueId);
        Person author = person();
        Person reviewer = person();
        long id = submitPaper(author.session(), venueId, author.email());
        long a = invite(editor, startRound(editor, id), reviewer);
        review(reviewer, a, "ACCEPT", "Good.", "");
        post(editor.session(), "/api/submissions/" + id + "/rounds/close").andExpect(status().isOk());
        for (Person p : java.util.List.of(author, reviewer, person())) {
            decide(p, id, "ACCEPT", "Accepted").andExpect(status().isForbidden());
            mvc.perform(get("/api/submissions/" + id + "/decision-letter").param("outcome", "ACCEPT")
                            .session(p.session()))
                    .andExpect(status().isForbidden());
        }
    }
}
