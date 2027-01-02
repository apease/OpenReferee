package org.openreferee.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.openreferee.WorkflowTest;
import org.openreferee.review.ReminderService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

class NotificationIntegrationTest extends WorkflowTest {

    @Autowired
    ReminderService reminders;

    @AfterEach
    void restoreMail() {
        mail.failing = false;
    }

    private Map<String, Object> row(String email, String kind) {
        return jdbc.queryForMap(
                "select * from notification where to_email = ? and kind = ? order by id desc limit 1", email, kind);
    }

    @Test
    void failedMailStaysQueuedAndIsRetried() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person author = person();
        mail.failing = true;
        submitPaper(author.session(), venueId, author.email());
        sendMail();
        var queued = row(author.email(), "SUBMISSION_RECEIVED");
        assertThat(queued.get("sent_at")).isNull();
        assertThat(queued.get("attempts")).isEqualTo(1);
        assertThat((String) queued.get("last_error")).contains("SMTP server unavailable");
        assertThat(mail.to(author.email())).isEmpty();

        mail.failing = false;
        sendMail();
        assertThat(mail.to(author.email())).as("not retried before its backoff ends").isEmpty();
        mailer.sendDue(Instant.now().plus(2, ChronoUnit.MINUTES));
        assertThat(mail.to(author.email())).filteredOn(m -> m.getSubject().startsWith("Submission received"))
                .hasSize(1);
        assertThat(row(author.email(), "SUBMISSION_RECEIVED").get("sent_at")).isNotNull();
    }

    @Test
    void correspondingAuthorsWithoutAccountsGetEmailOnly() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person editor = editorOf(venueId);
        Person author = person();
        String outsideAuthor = uniqueEmail();
        long id = submitPaper(author.session(), venueId, outsideAuthor);
        decide(editor, id, "REJECT", "Out of scope.").andExpect(status().isCreated());
        assertThat(row(outsideAuthor, "DECISION").get("user_id")).isNull();
        assertThat(row(author.email(), "DECISION").get("user_id")).isNotNull();
        sendMail();
        assertThat(mail.to(outsideAuthor)).anyMatch(m -> m.getText().contains("Out of scope."));
    }

    @Test
    void inboxListsAndMarksOnlyYourOwnNotifications() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person author = person();
        Person other = person();
        submitPaper(author.session(), venueId, author.email());
        var inbox = body(mvc.perform(get("/api/notifications").session(author.session()))
                .andExpect(jsonPath("$.unread").value(1))
                .andExpect(jsonPath("$.items[0].kind").value("SUBMISSION_RECEIVED")));
        long nid = inbox.get("items").get(0).get("id").asLong();
        post(other.session(), "/api/notifications/" + nid + "/read").andExpect(status().isNotFound());
        mvc.perform(get("/api/notifications").session(other.session())).andExpect(jsonPath("$.items").isEmpty());
        post(author.session(), "/api/notifications/" + nid + "/read").andExpect(status().isNoContent());
        mvc.perform(get("/api/notifications").session(author.session())).andExpect(jsonPath("$.unread").value(0));
    }

    @Test
    void remindersAndOverdueNoticesGoOutOncePerDeadline() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person editor = editorOf(venueId);
        Person author = person();
        Person reviewer = person();
        long id = submitPaper(author.session(), venueId, author.email());
        long a = invite(editor, startRound(editor, id), reviewer);
        post(reviewer.session(), "/api/assignments/" + a + "/accept").andExpect(status().isOk());
        Instant now = Instant.now();
        jdbc.update("update review_assignment set due_at = ? where id = ?",
                java.sql.Timestamp.from(now.plus(2, ChronoUnit.DAYS)), a);

        reminders.run(now);
        reminders.run(now);
        assertThat(jdbc.queryForObject("select count(*) from notification where to_email = ? and kind = 'REVIEW_REMINDER'",
                Integer.class, reviewer.email())).isEqualTo(1);

        reminders.run(now.plus(3, ChronoUnit.DAYS));
        reminders.run(now.plus(4, ChronoUnit.DAYS));
        assertThat(jdbc.queryForObject("select count(*) from notification where kind = 'REVIEW_OVERDUE' and to_email in (?, ?)",
                Integer.class, reviewer.email(), editor.email())).isEqualTo(2);

        Instant extended = now.plus(10, ChronoUnit.DAYS);
        mvc.perform(patch("/api/assignments/" + a + "/deadline").with(csrf()).session(editor.session())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dueAt\":\"" + extended + "\"}"))
                .andExpect(status().isOk());
        reminders.run(now.plus(8, ChronoUnit.DAYS));
        assertThat(jdbc.queryForObject("select count(*) from notification where to_email = ? and kind = 'REVIEW_REMINDER'",
                Integer.class, reviewer.email())).isEqualTo(2);
    }
}
