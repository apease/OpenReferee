package org.openreferee.submission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openreferee.IntegrationTest;
import org.openreferee.TestcontainersConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;

class SubmissionIntegrationTest extends IntegrationTest {

    private static final byte[] PDF = "%PDF-1.7\n1 0 obj << >> endobj\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    JdbcTemplate jdbc;

    /** A user with a draft in an open venue, plus an editor of that venue. */
    record Fixture(long venueId, String submitter, MockHttpSession submitterSession, long submissionId,
            String editor, MockHttpSession editorSession) {}

    private Fixture draft() throws Exception {
        long venueId = createVenue("JOURNAL", true);
        String submitter = uniqueEmail();
        String editor = uniqueEmail();
        register(submitter);
        register(editor);
        grantRole(loginAdmin(), venueId, editor, "EDITOR");
        var session = login(submitter, PASSWORD);
        var created = mvc.perform(jsonPost("/api/venues/" + venueId + "/submissions", content(submitter))
                        .session(session))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.permissions.submit").value(true));
        long id = body(created).get("id").asLong();
        return new Fixture(venueId, submitter, session, id, editor, login(editor, PASSWORD));
    }

    private Map<String, Object> content(String correspondingEmail) {
        return Map.of(
                "title", "On Testing",
                "abstractText", "We test things.",
                "keywords", List.of("testing", "software"),
                "authors", List.of(
                        Map.of("name", "Ada Author", "email", correspondingEmail, "affiliation", "Uni",
                                "corresponding", true),
                        Map.of("name", "Bob Coauthor", "affiliation", "Lab", "corresponding", false)));
    }

    private org.springframework.test.web.servlet.ResultActions upload(Fixture f, byte[] bytes) throws Exception {
        return mvc.perform(multipart("/api/submissions/" + f.submissionId() + "/file")
                .file(new MockMultipartFile("file", "Ada Author - paper.pdf", "application/pdf", bytes))
                .with(csrf())
                .session(f.submitterSession()));
    }

    private void submit(Fixture f) throws Exception {
        upload(f, PDF).andExpect(status().isOk());
        mvc.perform(post("/api/submissions/" + f.submissionId() + "/submit").with(csrf()).session(f.submitterSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));
    }

    @Test
    void paperGoesFromDraftToScreening() throws Exception {
        Fixture f = draft();
        upload(f, PDF)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versions[0].fileName").value("Ada Author - paper.pdf"))
                .andExpect(jsonPath("$.versions[0].fileSize").value(PDF.length));
        mvc.perform(post("/api/submissions/" + f.submissionId() + "/submit").with(csrf()).session(f.submitterSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.versions[0].submittedAt").isNotEmpty())
                .andExpect(jsonPath("$.permissions.editContent").value(false));

        mvc.perform(get("/api/venues/" + f.venueId() + "/submissions").session(f.editorSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(f.submissionId()))
                .andExpect(jsonPath("$[0].authorNames[1]").value("Bob Coauthor"));

        mvc.perform(get("/api/submissions/" + f.submissionId() + "/versions/1/file").session(f.editorSession()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"submission-" + f.submissionId() + "-v1.pdf\""))
                .andExpect(result -> assertThat(result.getResponse().getContentAsByteArray()).isEqualTo(PDF));

        mvc.perform(post("/api/submissions/" + f.submissionId() + "/screening").with(csrf()).session(f.editorSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SCREENING"));
        mvc.perform(get("/api/submissions/mine").session(f.submitterSession()))
                .andExpect(jsonPath("$[0].status").value("SCREENING"));
        mvc.perform(get("/api/auth/me").session(f.submitterSession()))
                .andExpect(jsonPath("$.roles[0].role").value("SUBMITTER"));
    }

    @Test
    void closedVenuesRefuseNewSubmissions() throws Exception {
        long venueId = createVenue("JOURNAL", false);
        String email = uniqueEmail();
        register(email);
        mvc.perform(jsonPost("/api/venues/" + venueId + "/submissions", content(email)).session(login(email, PASSWORD)))
                .andExpect(status().isConflict());
    }

    @Test
    void uploadsMustBeCleanNonEmptyPdfs() throws Exception {
        Fixture f = draft();
        upload(f, "<html>not a pdf</html>".getBytes(StandardCharsets.US_ASCII))
                .andExpect(status().isUnsupportedMediaType());
        upload(f, new byte[0]).andExpect(status().isBadRequest());
        byte[] infected = ("%PDF-1.4\n" + TestcontainersConfig.MALWARE_MARKER).getBytes(StandardCharsets.US_ASCII);
        upload(f, infected).andExpect(status().isUnprocessableContent());
        Integer rejections = jdbc.queryForObject(
                "select count(*) from audit_event where action = 'FILE_REJECTED' and target_id = ?",
                Integer.class, f.submissionId());
        assertThat(rejections).isEqualTo(1);
        mvc.perform(get("/api/submissions/" + f.submissionId()).session(f.submitterSession()))
                .andExpect(jsonPath("$.versions[0].fileName").isEmpty());
    }

    @Test
    void incompleteDraftsCannotBeSubmitted() throws Exception {
        Fixture f = draft();
        mvc.perform(post("/api/submissions/" + f.submissionId() + "/submit").with(csrf()).session(f.submitterSession()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The paper's PDF has not been uploaded"));
        upload(f, PDF).andExpect(status().isOk());
        var noCorresponding = Map.of("title", "T", "abstractText", "A",
                "authors", List.of(Map.of("name", "Solo", "corresponding", false)));
        mvc.perform(put("/api/submissions/" + f.submissionId())
                        .with(csrf()).session(f.submitterSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(noCorresponding)))
                .andExpect(status().isOk());
        mvc.perform(post("/api/submissions/" + f.submissionId() + "/submit").with(csrf()).session(f.submitterSession()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void submittedVersionsAreFrozen() throws Exception {
        Fixture f = draft();
        submit(f);
        upload(f, PDF).andExpect(status().isConflict());
        mvc.perform(put("/api/submissions/" + f.submissionId())
                        .with(csrf()).session(f.submitterSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(content(f.submitter()))))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/submissions/" + f.submissionId()).with(csrf()).session(f.submitterSession()))
                .andExpect(status().isConflict());

        assertThatThrownBy(() -> jdbc.update(
                        "update paper_version set file_key = 'other' where submission_id = ?", f.submissionId()))
                .hasMessageContaining("cannot be changed");
        assertThatThrownBy(() -> jdbc.update("delete from submission where id = ?", f.submissionId()))
                .hasMessageContaining("cannot be deleted");
    }

    @Test
    void editorsCanCorrectDetailsAfterSubmission() throws Exception {
        Fixture f = draft();
        submit(f);
        var corrected = Map.of("title", "On Testing, Corrected", "abstractText", "We test things.",
                "authors", List.of(Map.of("name", "Ada Author", "email", f.submitter(), "corresponding", true)));
        mvc.perform(put("/api/submissions/" + f.submissionId())
                        .with(csrf()).session(f.editorSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(corrected)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versions[0].title").value("On Testing, Corrected"));
    }

    @Test
    void draftsArePrivateToTheSubmitter() throws Exception {
        Fixture f = draft();
        mvc.perform(get("/api/submissions/" + f.submissionId()).session(f.editorSession()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/venues/" + f.venueId() + "/submissions").session(f.editorSession()))
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(delete("/api/submissions/" + f.submissionId()).with(csrf()).session(f.submitterSession()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/submissions/" + f.submissionId()).session(f.submitterSession()))
                .andExpect(status().isNotFound());
    }

    @Test
    void outsidersCannotSeeOrDownloadPapers() throws Exception {
        Fixture f = draft();
        submit(f);
        String stranger = uniqueEmail();
        String reviewer = uniqueEmail();
        String otherEditor = uniqueEmail();
        register(stranger);
        register(reviewer);
        register(otherEditor);
        var admin = loginAdmin();
        grantRole(admin, f.venueId(), reviewer, "REVIEWER");
        grantRole(admin, createVenue("JOURNAL"), otherEditor, "EDITOR");
        for (String email : List.of(stranger, reviewer, otherEditor)) {
            var session = login(email, PASSWORD);
            mvc.perform(get("/api/submissions/" + f.submissionId()).session(session)).andExpect(status().isForbidden());
            mvc.perform(get("/api/submissions/" + f.submissionId() + "/versions/1/file").session(session))
                    .andExpect(status().isForbidden());
            mvc.perform(get("/api/venues/" + f.venueId() + "/submissions").session(session))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/submissions/" + f.submissionId() + "/screening").with(csrf()).session(session))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void editorsCannotHandleTheirOwnPapers() throws Exception {
        Fixture f = draft();
        var coauthorEditor = Map.of("title", "T", "abstractText", "A", "authors", List.of(
                Map.of("name", "Ada", "email", f.submitter(), "corresponding", true),
                Map.of("name", "Editor Too", "email", f.editor(), "corresponding", false)));
        mvc.perform(put("/api/submissions/" + f.submissionId())
                        .with(csrf()).session(f.submitterSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(coauthorEditor)))
                .andExpect(status().isOk());
        submit(f);
        mvc.perform(get("/api/submissions/" + f.submissionId()).session(f.editorSession()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/venues/" + f.venueId() + "/submissions").session(f.editorSession()))
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(post("/api/submissions/" + f.submissionId() + "/screening").with(csrf()).session(f.editorSession()))
                .andExpect(status().isForbidden());
    }

    @Test
    void administratorViewsAreLoggedAsOverrides() throws Exception {
        Fixture f = draft();
        submit(f);
        mvc.perform(get("/api/submissions/" + f.submissionId()).session(loginAdmin())).andExpect(status().isOk());
        Integer overrides = jdbc.queryForObject(
                "select count(*) from audit_event where action = 'ADMIN_OVERRIDE' and venue_id = ?",
                Integer.class, f.venueId());
        assertThat(overrides).isEqualTo(1);
    }

    @Test
    void editorsChangeVenueSettingsButReviewersCannot() throws Exception {
        Fixture f = draft();
        mvc.perform(patch("/api/venues/" + f.venueId())
                        .with(csrf()).session(f.editorSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"submissionsOpen\":false,\"anonymity\":\"SINGLE_BLIND\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionsOpen").value(false))
                .andExpect(jsonPath("$.anonymity").value("SINGLE_BLIND"));
        upload(f, PDF).andExpect(status().isOk());
        mvc.perform(post("/api/submissions/" + f.submissionId() + "/submit").with(csrf()).session(f.submitterSession()))
                .andExpect(status().isConflict());
        String reviewer = uniqueEmail();
        register(reviewer);
        grantRole(loginAdmin(), f.venueId(), reviewer, "REVIEWER");
        mvc.perform(patch("/api/venues/" + f.venueId())
                        .with(csrf()).session(login(reviewer, PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"submissionsOpen\":true}"))
                .andExpect(status().isForbidden());
    }
}
