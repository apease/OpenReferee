package org.openreferee;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;
import org.openreferee.notification.NotificationMailer;

/** Helpers for tests that drive papers through review and decision. */
public abstract class WorkflowTest extends IntegrationTest {

    protected static final Map<String, Integer> FULL_SCORES =
            Map.of("originality", 4, "soundness", 3, "clarity", 5, "relevance", 4);

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected CapturingMailSender mail;

    @Autowired
    protected NotificationMailer mailer;

    protected record Person(String email, MockHttpSession session) {}

    protected Person person() throws Exception {
        String email = uniqueEmail();
        register(email);
        return new Person(email, login(email, PASSWORD));
    }

    protected long openVenue(String anonymity) throws Exception {
        long venueId = createVenue("JOURNAL", true);
        mvc.perform(patch("/api/venues/" + venueId).with(csrf()).session(loginAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"anonymity\":\"" + anonymity + "\"}"))
                .andExpect(status().isOk());
        return venueId;
    }

    protected Person editorOf(long venueId) throws Exception {
        Person p = person();
        grantRole(loginAdmin(), venueId, p.email(), "EDITOR");
        return p;
    }

    protected ResultActions post(MockHttpSession as, String url) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url)
                .with(csrf()).session(as));
    }

    /** Opens a review round and returns its id. */
    protected long startRound(Person editor, long submissionId) throws Exception {
        var rounds = body(post(editor.session(), "/api/submissions/" + submissionId + "/rounds")
                .andExpect(status().isCreated()));
        var list = rounds.get("rounds");
        return list.get(list.size() - 1).get("id").asLong();
    }

    protected long invite(Person editor, long roundId, Person reviewer) throws Exception {
        return body(mvc.perform(jsonPost("/api/rounds/" + roundId + "/assignments", Map.of("email", reviewer.email()))
                        .session(editor.session()))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    /** Accepts the invitation and submits a complete review. */
    protected void review(Person reviewer, long assignmentId, String recommendation, String comments,
            String confidential) throws Exception {
        post(reviewer.session(), "/api/assignments/" + assignmentId + "/accept").andExpect(status().isOk());
        mvc.perform(put("/api/assignments/" + assignmentId + "/review")
                        .with(csrf()).session(reviewer.session())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("scores", FULL_SCORES, "recommendation", recommendation,
                                "commentsToAuthor", comments, "confidentialComments", confidential))))
                .andExpect(status().isOk());
        post(reviewer.session(), "/api/assignments/" + assignmentId + "/review/submit").andExpect(status().isOk());
    }

    protected ResultActions decide(Person editor, long submissionId, String outcome, String letter) throws Exception {
        return mvc.perform(jsonPost("/api/submissions/" + submissionId + "/decisions",
                        Map.of("outcome", outcome, "letter", letter))
                .session(editor.session()));
    }

    /** Sends everything due, batch by batch, as the scheduled job would over several runs. */
    protected void sendMail() {
        Instant now = Instant.now();
        while (mailer.sendDue(now) > 0) {
            // keep draining
        }
    }
}
