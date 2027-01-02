package org.openreferee.submission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.junit.jupiter.api.Test;
import org.openreferee.TestPdfs;
import org.openreferee.TestcontainersConfig;
import org.openreferee.WorkflowTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

class FinalVersionIntegrationTest extends WorkflowTest {

    record Accepted(long id, Person editor, Person author, Person reviewer) {}

    private Accepted accepted() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person editor = editorOf(venueId);
        Person author = person();
        Person reviewer = person();
        long id = submitPaper(author.session(), venueId, author.email());
        long round = startRound(editor, id);
        long assignment = invite(editor, round, reviewer);
        review(reviewer, assignment, "ACCEPT", "Good.", "None.");
        post(editor.session(), "/api/submissions/" + id + "/rounds/close").andExpect(status().isOk());
        decide(editor, id, "ACCEPT", "Accepted.").andExpect(status().isCreated());
        return new Accepted(id, editor, author, reviewer);
    }

    private ResultActions upload(Person as, long id, String part, String name, byte[] content) throws Exception {
        return mvc.perform(multipart("/api/submissions/" + id + "/final/" + part)
                .file(new MockMultipartFile("file", name, "application/octet-stream", content))
                .with(csrf()).session(as.session()));
    }

    static byte[] zip(Map<String, byte[]> entries) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipArchiveOutputStream(out)) {
            for (var e : entries.entrySet()) {
                zip.putArchiveEntry(new ZipArchiveEntry(e.getKey()));
                zip.write(e.getValue());
                zip.closeArchiveEntry();
            }
        }
        return out.toByteArray();
    }

    private static byte[] text(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void authorsSubmitAFinalPdfWithLatexSourcesForTheEditors() throws Exception {
        Accepted a = accepted();
        mvc.perform(get("/api/submissions/" + a.id()).session(a.author().session()))
                .andExpect(jsonPath("$.permissions.uploadFinal").value(true));
        byte[] finalPdf = TestPdfs.clean("Final");
        byte[] sources = zip(Map.of("main.tex", text("\\documentclass{article}"), "refs.bib", text("@x{}"),
                "figs/plot.pdf", TestPdfs.clean("plot")));

        post(a.author().session(), "/api/submissions/" + a.id() + "/final/submit").andExpect(status().isBadRequest());
        upload(a.author(), a.id(), "file", "final.pdf", finalPdf).andExpect(status().isOk());
        post(a.author().session(), "/api/submissions/" + a.id() + "/final/submit")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The LaTeX source archive has not been uploaded"));
        upload(a.author(), a.id(), "source", "paper-src.zip", sources)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.finalVersion.sourceFiles").value(3))
                .andExpect(jsonPath("$.finalVersion.sourceName").value("paper-src.zip"));
        post(a.author().session(), "/api/submissions/" + a.id() + "/final/submit")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions.uploadFinal").value(false));

        upload(a.author(), a.id(), "file", "final.pdf", finalPdf).andExpect(status().isConflict());
        sendMail();
        assertThat(mail.to(a.editor().email())).anyMatch(m -> m.getSubject().startsWith("Final version received"));

        mvc.perform(get("/api/submissions/" + a.id() + "/final/file").session(a.editor().session()))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsByteArray()).isEqualTo(finalPdf));
        mvc.perform(get("/api/submissions/" + a.id() + "/final/source").session(a.editor().session()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("submission-" + a.id() + "-source.zip")))
                .andExpect(result -> assertThat(result.getResponse().getContentAsByteArray()).isEqualTo(sources));
        mvc.perform(get("/api/submissions/" + a.id() + "/final/source").session(a.reviewer().session()))
                .andExpect(status().isForbidden());
    }

    @Test
    void aSourceArchiveAloneIsNotEnough() throws Exception {
        Accepted a = accepted();
        upload(a.author(), a.id(), "source", "src.zip", zip(Map.of("main.tex", text("x")))).andExpect(status().isOk());
        post(a.author().session(), "/api/submissions/" + a.id() + "/final/submit")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The final PDF has not been uploaded"));
    }

    @Test
    void bothFilesAreRescannedWhenTheFinalVersionIsSubmitted() throws Exception {
        Accepted a = accepted();
        upload(a.author(), a.id(), "file", "final.pdf", TestPdfs.clean("Final")).andExpect(status().isOk());
        upload(a.author(), a.id(), "source", "src.zip", zip(Map.of("main.tex", text("x")))).andExpect(status().isOk());
        String submitUrl = "/api/submissions/" + a.id() + "/final/submit";
        try {
            TestcontainersConfig.scannerUnavailable = true;
            post(a.author().session(), submitUrl).andExpect(status().isServiceUnavailable());
            TestcontainersConfig.scannerUnavailable = false;
            TestcontainersConfig.scannerFlagsEverything = true;
            post(a.author().session(), submitUrl).andExpect(status().isConflict());
        } finally {
            TestcontainersConfig.scannerUnavailable = false;
            TestcontainersConfig.scannerFlagsEverything = false;
        }
        assertThat(jdbc.queryForObject("select submitted_at is null from final_version where submission_id = ?",
                Boolean.class, a.id())).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from quarantined_file where submission_id = ?",
                Integer.class, a.id())).isPositive();
    }

    @Test
    void theDatabaseRefusesASubmittedFinalVersionWithoutSources() throws Exception {
        Accepted a = accepted();
        upload(a.author(), a.id(), "file", "final.pdf", TestPdfs.clean("Final")).andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                        "update final_version set submitted_at = now() where submission_id = ?", a.id()))
                .hasMessageContaining("final_version_submitted_complete");
    }

    @Test
    void dangerousSourceArchivesAreQuarantinedAndOthersRejected() throws Exception {
        Accepted a = accepted();
        upload(a.author(), a.id(), "source", "evil.zip", zip(Map.of("../../etc/cron.d/x.tex", text("x"))))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("quarantined")));
        upload(a.author(), a.id(), "source", "js.zip", zip(Map.of("fig.pdf", TestPdfs.withJavaScript())))
                .andExpect(status().isUnprocessableContent());
        upload(a.author(), a.id(), "source", "tools.zip", zip(Map.of("build.sh", text("make"))))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("not accepted")));
        upload(a.author(), a.id(), "source", "notes.txt", text("plain text"))
                .andExpect(status().isUnprocessableContent());

        Integer quarantined = jdbc.queryForObject(
                "select count(*) from quarantined_file where submission_id = ? and file_kind = 'SOURCE'",
                Integer.class, a.id());
        assertThat(quarantined).isEqualTo(2);
        sendMail();
        assertThat(mail.to(a.editor().email()))
                .filteredOn(m -> m.getSubject().startsWith("Quarantined upload"))
                .hasSize(2);
    }

    @Test
    void finalVersionsWaitForAcceptanceAndBelongToTheSubmitter() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person author = person();
        long id = submitPaper(author.session(), venueId, author.email());
        upload(author, id, "file", "final.pdf", PDF).andExpect(status().isConflict());

        Accepted a = accepted();
        upload(a.editor(), a.id(), "file", "final.pdf", PDF).andExpect(status().isForbidden());
        upload(a.reviewer(), a.id(), "source", "s.zip", zip(Map.of("main.tex", text("x"))))
                .andExpect(status().isForbidden());
    }
}
