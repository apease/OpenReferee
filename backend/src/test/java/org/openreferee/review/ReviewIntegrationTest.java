package org.openreferee.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openreferee.IntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

class ReviewIntegrationTest extends IntegrationTest {

    private static final Map<String, Integer> FULL_SCORES =
            Map.of("originality", 4, "soundness", 3, "clarity", 5, "relevance", 4);

    @Autowired
    JdbcTemplate jdbc;

    /** A submitted paper under review in a fresh venue, with an editor and a registered reviewer. */
    record Fixture(long venueId, long submissionId, long roundId, String submitter, MockHttpSession submitterSession,
            MockHttpSession editorSession, String reviewer, MockHttpSession reviewerSession) {}

    private Fixture underReview(String anonymity) throws Exception {
        long venueId = createVenue("JOURNAL", true);
        var admin = loginAdmin();
        mvc.perform(patch("/api/venues/" + venueId).with(csrf()).session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"anonymity\":\"" + anonymity + "\"}"))
                .andExpect(status().isOk());
        String submitter = uniqueEmail();
        String editor = uniqueEmail();
        String reviewer = uniqueEmail();
        register(submitter);
        register(editor);
        register(reviewer);
        grantRole(admin, venueId, editor, "EDITOR");
        var submitterSession = login(submitter, PASSWORD);
        long submissionId = submitPaper(submitterSession, venueId, submitter);
        var editorSession = login(editor, PASSWORD);
        var rounds = mvc.perform(post("/api/submissions/" + submissionId + "/rounds").with(csrf()).session(editorSession))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.canStartRound").value(false))
                .andExpect(jsonPath("$.rounds[0].roundNo").value(1))
                .andExpect(jsonPath("$.rounds[0].criteria.length()").value(4));
        long roundId = body(rounds).get("rounds").get(0).get("id").asLong();
        return new Fixture(venueId, submissionId, roundId, submitter, submitterSession, editorSession, reviewer,
                login(reviewer, PASSWORD));
    }

    private ResultActions invite(Fixture f, String email) throws Exception {
        return mvc.perform(jsonPost("/api/rounds/" + f.roundId() + "/assignments", Map.of("email", email))
                .session(f.editorSession()));
    }

    private long inviteReviewer(Fixture f) throws Exception {
        return body(invite(f, f.reviewer()).andExpect(status().isCreated())).get("id").asLong();
    }

    private ResultActions saveReview(Fixture f, long assignmentId, Map<String, ?> review) throws Exception {
        return mvc.perform(put("/api/assignments/" + assignmentId + "/review")
                .with(csrf()).session(f.reviewerSession())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(review)));
    }

    private ResultActions action(MockHttpSession as, String url) throws Exception {
        return mvc.perform(post(url).with(csrf()).session(as));
    }

    @Test
    void reviewerAcceptsReviewsAndTheEditorSeesTheReview() throws Exception {
        Fixture f = underReview("DOUBLE_BLIND");
        mvc.perform(get("/api/submissions/" + f.submissionId()).session(f.submitterSession()))
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"));
        long a = inviteReviewer(f);
        mvc.perform(get("/api/auth/me").session(f.reviewerSession()))
                .andExpect(jsonPath("$.roles[0].role").value("REVIEWER"));
        mvc.perform(get("/api/assignments/mine").session(f.reviewerSession()))
                .andExpect(jsonPath("$[0].id").value(a))
                .andExpect(jsonPath("$[0].status").value("INVITED"));

        mvc.perform(get("/api/assignments/" + a).session(f.reviewerSession()))
                .andExpect(jsonPath("$.authorsHidden").value(true))
                .andExpect(jsonPath("$.authors").isEmpty())
                .andExpect(jsonPath("$.fileAvailable").value(false))
                .andExpect(jsonPath("$.canRespond").value(true));
        mvc.perform(get("/api/submissions/" + f.submissionId() + "/versions/1/file").session(f.reviewerSession()))
                .andExpect(status().isForbidden());

        action(f.reviewerSession(), "/api/assignments/" + a + "/accept")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.fileAvailable").value(true));
        mvc.perform(get("/api/submissions/" + f.submissionId() + "/versions/1/file").session(f.reviewerSession()))
                .andExpect(status().isOk());
        mvc.perform(get("/api/submissions/" + f.submissionId()).session(f.reviewerSession()))
                .andExpect(status().isForbidden());

        saveReview(f, a, Map.of("scores", Map.of("originality", 4), "commentsToAuthor", "Draft"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.review.scores.originality").value(4));
        mvc.perform(get("/api/submissions/" + f.submissionId() + "/rounds").session(f.editorSession()))
                .andExpect(jsonPath("$.rounds[0].assignments[0].status").value("ACCEPTED"))
                .andExpect(jsonPath("$.rounds[0].assignments[0].review").isEmpty());
        action(f.reviewerSession(), "/api/assignments/" + a + "/review/submit")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Scores are missing for: soundness, clarity, relevance"));

        saveReview(f, a, Map.of("scores", FULL_SCORES, "recommendation", "MINOR_REVISION",
                        "commentsToAuthor", "Clear and useful.", "confidentialComments", "Borderline novelty."))
                .andExpect(status().isOk());
        action(f.reviewerSession(), "/api/assignments/" + a + "/review/submit")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.canEditReview").value(false));
        mvc.perform(get("/api/submissions/" + f.submissionId() + "/rounds").session(f.editorSession()))
                .andExpect(jsonPath("$.rounds[0].assignments[0].review.recommendation").value("MINOR_REVISION"))
                .andExpect(jsonPath("$.rounds[0].assignments[0].review.confidentialComments")
                        .value("Borderline novelty."));

        saveReview(f, a, Map.of("commentsToAuthor", "Changed my mind")).andExpect(status().isConflict());
        assertThatThrownBy(() -> jdbc.update("update review set comments_to_author = 'x' where assignment_id = ?", a))
                .hasMessageContaining("cannot be changed");
    }

    @Test
    void singleBlindReviewersSeeTheAuthors() throws Exception {
        Fixture f = underReview("SINGLE_BLIND");
        long a = inviteReviewer(f);
        mvc.perform(get("/api/assignments/" + a).session(f.reviewerSession()))
                .andExpect(jsonPath("$.authorsHidden").value(false))
                .andExpect(jsonPath("$.authors[0].name").value("Corresponding Author"));
    }

    @Test
    void scoresMustMatchTheForm() throws Exception {
        Fixture f = underReview("DOUBLE_BLIND");
        long a = inviteReviewer(f);
        action(f.reviewerSession(), "/api/assignments/" + a + "/review/submit").andExpect(status().isConflict());
        action(f.reviewerSession(), "/api/assignments/" + a + "/accept").andExpect(status().isOk());
        saveReview(f, a, Map.of("scores", Map.of("originality", 9))).andExpect(status().isBadRequest());
        saveReview(f, a, Map.of("scores", Map.of("vibes", 3))).andExpect(status().isBadRequest());
        action(f.reviewerSession(), "/api/assignments/" + a + "/review/submit").andExpect(status().isBadRequest());
    }

    @Test
    void conflictedPeopleCannotBeInvited() throws Exception {
        Fixture f = underReview("DOUBLE_BLIND");
        invite(f, f.submitter()).andExpect(status().isConflict());

        String rival = uniqueEmail();
        register(rival);
        mvc.perform(jsonPost("/api/submissions/" + f.submissionId() + "/conflicts",
                        Map.of("email", rival, "reason", "Competing group")).session(f.submitterSession()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.source").value("AUTHOR"));
        invite(f, rival).andExpect(status().isConflict());

        long a = inviteReviewer(f);
        mvc.perform(jsonPost("/api/assignments/" + a + "/decline",
                        Map.of("reason", "I advised the first author", "conflict", true))
                        .session(f.reviewerSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));
        invite(f, f.reviewer()).andExpect(status().isConflict());

        mvc.perform(get("/api/submissions/" + f.submissionId() + "/conflicts").session(f.submitterSession()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].email").value(rival));
        mvc.perform(get("/api/submissions/" + f.submissionId() + "/conflicts").session(f.editorSession()))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].source").value("REVIEWER"));
    }

    @Test
    void declaredConflictsBarEditorsToo() throws Exception {
        Fixture f = underReview("DOUBLE_BLIND");
        String secondEditor = uniqueEmail();
        register(secondEditor);
        grantRole(loginAdmin(), f.venueId(), secondEditor, "EDITOR");
        var second = login(secondEditor, PASSWORD);
        mvc.perform(get("/api/submissions/" + f.submissionId() + "/rounds").session(second)).andExpect(status().isOk());
        mvc.perform(jsonPost("/api/submissions/" + f.submissionId() + "/conflicts",
                        Map.of("email", secondEditor, "reason", "Same department")).session(f.editorSession()))
                .andExpect(jsonPath("$.source").value("EDITOR"));
        mvc.perform(get("/api/submissions/" + f.submissionId() + "/rounds").session(second))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/venues/" + f.venueId() + "/submissions").session(second))
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void reviewsAndRoundsAreHiddenFromEveryoneElse() throws Exception {
        Fixture f = underReview("DOUBLE_BLIND");
        long a = inviteReviewer(f);
        String other = uniqueEmail();
        register(other);
        var otherSession = login(other, PASSWORD);
        for (var session : List.of(otherSession, f.submitterSession())) {
            mvc.perform(get("/api/assignments/" + a).session(session)).andExpect(status().isForbidden());
            mvc.perform(post("/api/assignments/" + a + "/accept").with(csrf()).session(session))
                    .andExpect(status().isForbidden());
        }
        for (var session : List.of(otherSession, f.submitterSession(), f.reviewerSession())) {
            mvc.perform(get("/api/submissions/" + f.submissionId() + "/rounds").session(session))
                    .andExpect(status().isForbidden());
            mvc.perform(jsonPost("/api/rounds/" + f.roundId() + "/assignments", Map.of("email", other)).session(session))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void deadlinesDefaultExtendAndShowWhenOverdue() throws Exception {
        Fixture f = underReview("DOUBLE_BLIND");
        long a = inviteReviewer(f);
        Instant due = Instant.parse(body(mvc.perform(get("/api/assignments/" + a).session(f.reviewerSession())))
                .get("dueAt").asString());
        assertThat(due).isBetween(Instant.now().plus(20, ChronoUnit.DAYS), Instant.now().plus(22, ChronoUnit.DAYS));

        Instant extended = Instant.now().plus(40, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        mvc.perform(patch("/api/assignments/" + a + "/deadline").with(csrf()).session(f.editorSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dueAt\":\"" + extended + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dueAt").value(extended.toString()));
        mvc.perform(patch("/api/assignments/" + a + "/deadline").with(csrf()).session(f.editorSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dueAt\":\"2020-01-01T00:00:00Z\"}"))
                .andExpect(status().isBadRequest());

        jdbc.update("update review_assignment set due_at = now() - interval '1 day' where id = ?", a);
        mvc.perform(get("/api/assignments/mine").session(f.reviewerSession()))
                .andExpect(jsonPath("$[0].overdue").value(true));
        mvc.perform(get("/api/submissions/" + f.submissionId() + "/rounds").session(f.editorSession()))
                .andExpect(jsonPath("$.rounds[0].assignments[0].overdue").value(true));
    }

    @Test
    void cancelledInvitationsCloseAccessAndCanBeReissued() throws Exception {
        Fixture f = underReview("DOUBLE_BLIND");
        long a = inviteReviewer(f);
        action(f.reviewerSession(), "/api/assignments/" + a + "/accept").andExpect(status().isOk());
        action(f.editorSession(), "/api/assignments/" + a + "/cancel")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(get("/api/assignments/" + a).session(f.reviewerSession())).andExpect(status().isForbidden());
        mvc.perform(get("/api/submissions/" + f.submissionId() + "/versions/1/file").session(f.reviewerSession()))
                .andExpect(status().isForbidden());
        invite(f, f.reviewer()).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("INVITED"));
    }

    @Test
    void roundsKeepTheFormTheyStartedWithAndOnlyOneIsOpen() throws Exception {
        Fixture f = underReview("DOUBLE_BLIND");
        mvc.perform(patch("/api/venues/" + f.venueId()).with(csrf()).session(f.editorSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("reviewCriteria", List.of(
                                Map.of("key", "overall", "label", "Overall", "description", "", "min", 1, "max", 10))))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewCriteria[0].key").value("overall"));
        mvc.perform(get("/api/submissions/" + f.submissionId() + "/rounds").session(f.editorSession()))
                .andExpect(jsonPath("$.rounds[0].criteria[0].key").value("originality"));
        action(f.editorSession(), "/api/submissions/" + f.submissionId() + "/rounds").andExpect(status().isConflict());
    }

    @Test
    void reviewFormsAreValidated() throws Exception {
        Fixture f = underReview("DOUBLE_BLIND");
        var duplicate = Map.of("reviewCriteria", List.of(
                Map.of("key", "a", "label", "A", "min", 1, "max", 5),
                Map.of("key", "a", "label", "B", "min", 1, "max", 5)));
        var inverted = Map.of("reviewCriteria", List.of(Map.of("key", "a", "label", "A", "min", 5, "max", 1)));
        for (var body : List.of(duplicate, inverted)) {
            mvc.perform(patch("/api/venues/" + f.venueId()).with(csrf()).session(f.editorSession())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(body)))
                    .andExpect(status().isBadRequest());
        }
    }
}
