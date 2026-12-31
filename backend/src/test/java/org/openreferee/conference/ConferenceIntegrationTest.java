package org.openreferee.conference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openreferee.WorkflowTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

class ConferenceIntegrationTest extends WorkflowTest {

    private long createTrack(Person editor, long venueId, String name, Instant deadline) throws Exception {
        var body = new HashMap<String, Object>(Map.of("name", name, "description", ""));
        if (deadline != null) body.put("submissionDeadline", deadline.toString());
        return body(mvc.perform(jsonPost("/api/venues/" + venueId + "/tracks", body).session(editor.session()))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private ResultActions createDraft(Person author, long venueId, Long trackId) throws Exception {
        var body = new HashMap<String, Object>(Map.of("title", "Paper by " + author.email(), "abstractText", "Abstract.",
                "authors", List.of(Map.of("name", "A", "email", author.email(), "corresponding", true))));
        if (trackId != null) body.put("trackId", trackId);
        return mvc.perform(jsonPost("/api/venues/" + venueId + "/submissions", body).session(author.session()));
    }

    private long submitToTrack(Person author, long venueId, long trackId) throws Exception {
        long id = body(createDraft(author, venueId, trackId).andExpect(status().isCreated())).get("id").asLong();
        mvc.perform(multipart("/api/submissions/" + id + "/file")
                        .file(new MockMultipartFile("file", "p.pdf", "application/pdf", PDF))
                        .with(csrf()).session(author.session()))
                .andExpect(status().isOk());
        post(author.session(), "/api/submissions/" + id + "/submit").andExpect(status().isOk());
        return id;
    }

    @Test
    void tracksAreRequiredAndTheirDeadlinesEnforced() throws Exception {
        long venueId = createVenue("CONFERENCE", true);
        Person editor = editorOf(venueId);
        Person author = person();
        Instant later = Instant.now().plus(30, ChronoUnit.DAYS);
        long systems = createTrack(editor, venueId, "Systems", later);
        long theory = createTrack(editor, venueId, "Theory", null);
        mvc.perform(jsonPost("/api/venues/" + venueId + "/tracks", Map.of("name", "systems")).session(editor.session()))
                .andExpect(status().isConflict());
        mvc.perform(jsonPost("/api/venues/" + venueId + "/tracks", Map.of("name", "X")).session(author.session()))
                .andExpect(status().isForbidden());
        long journal = createVenue("JOURNAL", true);
        mvc.perform(jsonPost("/api/venues/" + journal + "/tracks", Map.of("name", "X")).session(loginAdmin()))
                .andExpect(status().isBadRequest());

        createDraft(author, venueId, null).andExpect(status().isBadRequest());
        long otherVenue = createVenue("CONFERENCE", true);
        long otherVenueTrack = createTrack(editorOf(otherVenue), otherVenue, "Elsewhere", null);
        createDraft(author, venueId, otherVenueTrack).andExpect(status().isBadRequest());

        long submitted = submitToTrack(author, venueId, systems);
        long draft = body(createDraft(author, venueId, systems).andExpect(status().isCreated())).get("id").asLong();
        mvc.perform(put("/api/tracks/" + systems).with(csrf()).session(editor.session())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "Systems",
                                "submissionDeadline", Instant.now().minus(1, ChronoUnit.MINUTES).toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closed").value(true));

        createDraft(author, venueId, systems)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("The submission deadline for the Systems track has passed"));
        mvc.perform(put("/api/submissions/" + draft).with(csrf()).session(author.session())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("title", "Still editing", "abstractText", "A",
                                "trackId", systems,
                                "authors", List.of(Map.of("name", "A", "email", author.email(), "corresponding", true))))))
                .andExpect(status().isOk());
        mvc.perform(multipart("/api/submissions/" + draft + "/file")
                        .file(new MockMultipartFile("file", "p.pdf", "application/pdf", PDF))
                        .with(csrf()).session(author.session()))
                .andExpect(status().isOk());
        post(author.session(), "/api/submissions/" + draft + "/submit").andExpect(status().isConflict());
        submitToTrack(author, venueId, theory);

        mvc.perform(get("/api/venues/" + venueId + "/submissions").param("trackId", String.valueOf(systems))
                        .session(editor.session()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(submitted))
                .andExpect(jsonPath("$[0].trackName").value("Systems"));
        mvc.perform(delete("/api/tracks/" + theory).with(csrf()).session(editor.session()))
                .andExpect(status().isConflict());
        long empty = createTrack(editor, venueId, "Empty", null);
        mvc.perform(delete("/api/tracks/" + empty).with(csrf()).session(editor.session()))
                .andExpect(status().isNoContent());
    }

    @Test
    void conferenceDecisionsWaitForBatchRelease() throws Exception {
        long venueId = createVenue("CONFERENCE", true);
        Person editor = editorOf(venueId);
        long track = createTrack(editor, venueId, "Main", null);
        Person reviewer = person();
        List<Person> authors = new ArrayList<>();
        List<Long> papers = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Person author = person();
            long id = submitToTrack(author, venueId, track);
            review(reviewer, invite(editor, startRound(editor, id), reviewer), "ACCEPT", "Good paper " + i, "");
            post(editor.session(), "/api/submissions/" + id + "/rounds/close").andExpect(status().isOk());
            authors.add(author);
            papers.add(id);
        }
        long d0 = body(decide(editor, papers.get(0), "ACCEPT", "Accepted.")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.releasedAt").isEmpty())).get("id").asLong();
        decide(editor, papers.get(1), "REJECT", "Rejected.").andExpect(status().isCreated());
        decide(editor, papers.get(2), "MINOR_REVISION", "Revise.").andExpect(status().isCreated());
        decide(editor, papers.get(0), "REJECT", "Second thoughts").andExpect(status().isConflict());

        Person author0 = authors.get(0);
        mvc.perform(get("/api/submissions/" + papers.get(0) + "/decisions").session(author0.session()))
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/submissions/" + papers.get(0)).session(author0.session()))
                .andExpect(jsonPath("$.status").value("DECISION"));
        assertThat(jdbc.queryForObject("select count(*) from notification where kind = 'DECISION' and to_email = ?",
                Integer.class, author0.email())).isZero();

        mvc.perform(get("/api/submissions/" + papers.get(0) + "/decision-options").session(editor.session()))
                .andExpect(jsonPath("$.held").value(true))
                .andExpect(jsonPath("$.outcomes").isEmpty())
                .andExpect(jsonPath("$.pending.id").value(d0));
        mvc.perform(put("/api/decisions/" + d0).with(csrf()).session(editor.session())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"ACCEPT\",\"letter\":\"Accepted, congratulations.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.letter").value("Accepted, congratulations."));
        mvc.perform(get("/api/venues/" + venueId + "/decisions/pending").session(editor.session()))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].trackName").value("Main"));
        mvc.perform(get("/api/venues/" + venueId + "/decisions/pending").session(author0.session()))
                .andExpect(status().isForbidden());
        mvc.perform(jsonPost("/api/venues/" + venueId + "/decisions/release", Map.of()).session(reviewer.session()))
                .andExpect(status().isForbidden());

        mvc.perform(jsonPost("/api/venues/" + venueId + "/decisions/release", Map.of("decisionIds", List.of(d0)))
                        .session(editor.session()))
                .andExpect(jsonPath("$.released").value(1));
        mvc.perform(get("/api/submissions/" + papers.get(0) + "/decisions").session(author0.session()))
                .andExpect(jsonPath("$[0].letter").value("Accepted, congratulations."))
                .andExpect(jsonPath("$[0].reviews[0].commentsToAuthor").value("Good paper 0"));
        mvc.perform(get("/api/submissions/" + papers.get(1)).session(authors.get(1).session()))
                .andExpect(jsonPath("$.status").value("DECISION"));

        mvc.perform(jsonPost("/api/venues/" + venueId + "/decisions/release", Map.of("trackId", track))
                        .session(editor.session()))
                .andExpect(jsonPath("$.released").value(2));
        mvc.perform(get("/api/submissions/" + papers.get(1)).session(authors.get(1).session()))
                .andExpect(jsonPath("$.status").value("REJECTED"));
        mvc.perform(get("/api/submissions/" + papers.get(2)).session(authors.get(2).session()))
                .andExpect(jsonPath("$.status").value("REVISION_REQUESTED"))
                .andExpect(jsonPath("$.currentVersion").value(2));
        sendMail();
        assertThat(mail.to(author0.email())).anyMatch(m -> m.getText().contains("Accepted, congratulations."));
        mvc.perform(put("/api/decisions/" + d0).with(csrf()).session(editor.session())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"REJECT\",\"letter\":\"No\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void releaseSkipsPapersTheEditorIsConflictedWith() throws Exception {
        long venueId = createVenue("CONFERENCE", true);
        Person chair = editorOf(venueId);
        Person other = editorOf(venueId);
        long track = createTrack(chair, venueId, "Main", null);
        Person author = person();
        Person reviewer = person();
        long id = submitToTrack(author, venueId, track);
        review(reviewer, invite(other, startRound(other, id), reviewer), "ACCEPT", "Good.", "");
        post(other.session(), "/api/submissions/" + id + "/rounds/close").andExpect(status().isOk());
        decide(other, id, "ACCEPT", "Accepted.").andExpect(status().isCreated());
        mvc.perform(jsonPost("/api/submissions/" + id + "/conflicts", Map.of("email", chair.email(), "reason", "Advisor"))
                        .session(other.session()))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/venues/" + venueId + "/decisions/pending").session(chair.session()))
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(jsonPost("/api/venues/" + venueId + "/decisions/release", Map.of()).session(chair.session()))
                .andExpect(jsonPath("$.released").value(0))
                .andExpect(jsonPath("$.skippedForConflict").value(1));
    }

    @Test
    void bulkAssignmentBalancesLoadsAndRespectsConflicts() throws Exception {
        long venueId = createVenue("CONFERENCE", true);
        Person editor = editorOf(venueId);
        long track = createTrack(editor, venueId, "Main", null);
        List<Person> reviewers = List.of(person(), person(), person());
        for (Person r : reviewers) grantRole(loginAdmin(), venueId, r.email(), "REVIEWER");
        Person conflicted = reviewers.get(0);
        List<Long> papers = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Person author = person();
            long id = submitToTrack(author, venueId, track);
            if (i == 0) {
                mvc.perform(jsonPost("/api/submissions/" + id + "/conflicts",
                                Map.of("email", conflicted.email(), "reason", "Collaborator"))
                                .session(author.session()))
                        .andExpect(status().isCreated());
            }
            papers.add(id);
        }

        JsonNode preview = body(mvc.perform(jsonPost("/api/venues/" + venueId + "/bulk-assignments",
                        Map.of("reviewersPerPaper", 2)).session(editor.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.applied").value(false)));
        for (JsonNode paper : preview.get("papers")) {
            assertThat(paper.get("added").size()).isEqualTo(2);
            assertThat(paper.get("unfilled").asInt()).isZero();
            if (paper.get("submissionId").asLong() == papers.get(0)) {
                assertThat(paper.get("added").toString()).doesNotContain(conflicted.email());
            }
        }
        List<Integer> after = new ArrayList<>();
        preview.get("reviewers").forEach(r -> after.add(r.get("after").asInt()));
        assertThat(after.stream().mapToInt(Integer::intValue).sum()).isEqualTo(8);
        assertThat(after.stream().mapToInt(Integer::intValue).max().getAsInt()
                - after.stream().mapToInt(Integer::intValue).min().getAsInt()).isLessThanOrEqualTo(1);
        mvc.perform(get("/api/submissions/" + papers.get(0)).session(editor.session()))
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        mvc.perform(jsonPost("/api/venues/" + venueId + "/bulk-assignments",
                        Map.of("reviewersPerPaper", 2, "apply", true)).session(editor.session()))
                .andExpect(jsonPath("$.applied").value(true));
        for (long id : papers) {
            mvc.perform(get("/api/submissions/" + id + "/rounds").session(editor.session()))
                    .andExpect(jsonPath("$.rounds[0].assignments.length()").value(2));
        }
        assertThat(jdbc.queryForObject("select count(*) from notification where kind = 'REVIEW_INVITATION' and to_email in (?, ?, ?)",
                Integer.class, reviewers.get(0).email(), reviewers.get(1).email(), reviewers.get(2).email())).isEqualTo(8);

        mvc.perform(jsonPost("/api/venues/" + venueId + "/bulk-assignments",
                        Map.of("reviewersPerPaper", 2, "apply", true)).session(editor.session()))
                .andExpect(jsonPath("$.papers[0].added").isEmpty())
                .andExpect(jsonPath("$.papers[0].existing").value(2));

        JsonNode three = body(mvc.perform(jsonPost("/api/venues/" + venueId + "/bulk-assignments",
                Map.of("reviewersPerPaper", 3, "apply", true)).session(editor.session())));
        for (JsonNode paper : three.get("papers")) {
            boolean isConflictedPaper = paper.get("submissionId").asLong() == papers.get(0);
            assertThat(paper.get("unfilled").asInt()).isEqualTo(isConflictedPaper ? 1 : 0);
        }

        mvc.perform(jsonPost("/api/venues/" + venueId + "/bulk-assignments", Map.of("reviewersPerPaper", 2))
                        .session(reviewers.get(1).session()))
                .andExpect(status().isForbidden());
        mvc.perform(jsonPost("/api/venues/" + venueId + "/bulk-assignments", Map.of("reviewersPerPaper", 0))
                        .session(editor.session()))
                .andExpect(status().isBadRequest());
    }
}
