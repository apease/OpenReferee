package org.openreferee.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openreferee.WorkflowTest;
import org.springframework.http.MediaType;

class ReportIntegrationTest extends WorkflowTest {

    @Test
    void venueReportSummarisesReviewingAndDecisions() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person editor = editorOf(venueId);
        Person reviewer = person();
        Person a1 = person();
        Person a2 = person();
        long accepted = submitPaper(a1.session(), venueId, a1.email());
        long rejected = submitPaper(a2.session(), venueId, a2.email());
        review(reviewer, invite(editor, startRound(editor, accepted), reviewer), "ACCEPT", "Good.", "");
        post(editor.session(), "/api/submissions/" + accepted + "/rounds/close").andExpect(status().isOk());
        decide(editor, accepted, "ACCEPT", "Accepted.").andExpect(status().isCreated());
        decide(editor, rejected, "REJECT", "Out of scope.").andExpect(status().isCreated());

        mvc.perform(get("/api/venues/" + venueId + "/report").session(editor.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionsByStatus.ACCEPTED").value(1))
                .andExpect(jsonPath("$.submissionsByStatus.REJECTED").value(1))
                .andExpect(jsonPath("$.releasedDecisions.ACCEPT").value(1))
                .andExpect(jsonPath("$.acceptanceRate").value(0.5))
                .andExpect(jsonPath("$.medianDaysToFirstDecision").isNumber())
                .andExpect(jsonPath("$.invitations").value(1))
                .andExpect(jsonPath("$.reviewsSubmitted").value(1))
                .andExpect(jsonPath("$.medianDaysToReview").isNumber())
                .andExpect(jsonPath("$.reviewerLoad[0].email").value(reviewer.email()))
                .andExpect(jsonPath("$.reviewerLoad[0].completed").value(1));
        mvc.perform(get("/api/venues/" + venueId + "/report").session(reviewer.session()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/report").session(editor.session())).andExpect(status().isForbidden());
    }

    @Test
    void emptyVenuesReportNullRatesRatherThanZero() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        mvc.perform(get("/api/venues/" + venueId + "/report").session(editorOf(venueId).session()))
                .andExpect(jsonPath("$.acceptanceRate").isEmpty())
                .andExpect(jsonPath("$.medianDaysToReview").isEmpty())
                .andExpect(jsonPath("$.submissionsByStatus").isEmpty());
    }

    @Test
    void csvExportEscapesFormulasAndOmitsDrafts() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person editor = editorOf(venueId);
        Person author = person();
        long id = submitPaper(author.session(), venueId, author.email());
        mvc.perform(put("/api/submissions/" + id).with(csrf()).session(editor.session())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("title", "=HYPERLINK(\"http://evil\",\"x\")",
                                "abstractText", "A", "authors", List.of(Map.of("name", "Ann \"Quote\" Author",
                                        "email", author.email(), "corresponding", true))))))
                .andExpect(status().isOk());
        mvc.perform(jsonPost("/api/venues/" + venueId + "/submissions", Map.of("title", "Secret draft",
                        "authors", List.of())).session(author.session()))
                .andExpect(status().isCreated());

        String csv = mvc.perform(get("/api/venues/" + venueId + "/submissions/export").session(editor.session()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(csv).startsWith("id,title,track,status,version,authors,submitted_at\r\n")
                .contains("\"'=HYPERLINK(\"\"http://evil\"\",\"\"x\"\")\"")
                .contains("\"Ann \"\"Quote\"\" Author\"")
                .doesNotContain("Secret draft");
        mvc.perform(get("/api/venues/" + venueId + "/submissions/export").session(author.session()))
                .andExpect(status().isForbidden());
    }

    @Test
    void administratorsSeeFailedMailAndCanRetryIt() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person author = person();
        submitPaper(author.session(), venueId, author.email());
        long id = jdbc.queryForObject("select id from notification where to_email = ? order by id desc limit 1",
                Long.class, author.email());
        jdbc.update("update notification set failed_at = now(), attempts = 10, last_error = 'mailbox full' where id = ?", id);

        var report = body(mvc.perform(get("/api/admin/report").session(loginAdmin())).andExpect(status().isOk()));
        assertThat(report.get("mail").get("failed").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(report.get("mail").get("failedItems").toString()).contains("mailbox full");
        assertThat(report.get("venues").toString()).contains("\"id\":" + venueId);

        post(loginAdmin(), "/api/admin/mail/" + id + "/retry").andExpect(status().isNoContent());
        post(loginAdmin(), "/api/admin/mail/" + id + "/retry").andExpect(status().isConflict());
        sendMail();
        assertThat(jdbc.queryForObject("select sent_at is not null from notification where id = ?", Boolean.class, id))
                .isTrue();
        post(author.session(), "/api/admin/mail/" + id + "/retry").andExpect(status().isForbidden());
    }
}
