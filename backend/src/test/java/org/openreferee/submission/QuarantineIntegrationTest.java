package org.openreferee.submission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.openreferee.TestPdfs;
import org.openreferee.TestcontainersConfig;
import org.openreferee.WorkflowTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

class QuarantineIntegrationTest extends WorkflowTest {

    @AfterEach
    void restoreScanner() {
        TestcontainersConfig.scannerUnavailable = false;
        TestcontainersConfig.scannerFlagsEverything = false;
    }

    private long draft(Person author, long venueId) throws Exception {
        return body(mvc.perform(jsonPost("/api/venues/" + venueId + "/submissions", Map.of(
                        "title", "A Paper", "abstractText", "An abstract.",
                        "authors", List.of(Map.of("name", "Ada", "email", author.email(), "corresponding", true))))
                        .session(author.session()))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private ResultActions upload(Person author, long submissionId, byte[] content) throws Exception {
        return mvc.perform(multipart("/api/submissions/" + submissionId + "/file")
                .file(new MockMultipartFile("file", "paper.pdf", "application/pdf", content))
                .with(request -> {
                    request.setRemoteAddr("192.0.2.44");
                    return request;
                })
                .with(csrf()).session(author.session()));
    }

    @Test
    void infectedUploadsAreQuarantinedAndTheEditorsToldWhoSentThem() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person editor = editorOf(venueId);
        Person author = person();
        long id = draft(author, venueId);
        byte[] infected = ("%PDF-1.4\n" + TestcontainersConfig.MALWARE_MARKER).getBytes(StandardCharsets.US_ASCII);

        upload(author, id, infected)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("quarantined")));

        var row = jdbc.queryForMap("select * from quarantined_file where submission_id = ?", id);
        assertThat(row.get("uploader_email")).isEqualTo(author.email());
        assertThat(row.get("ip_address")).isEqualTo("192.0.2.44");
        assertThat(row.get("file_kind")).isEqualTo("PAPER");
        assertThat((String) row.get("storage_key")).startsWith("quarantine/");
        assertThat((String) row.get("reason")).contains("Eicar-Test-Signature");
        String sha256 = (String) row.get("file_sha256");
        assertThat(sha256).isEqualTo(PdfFiles.sha256(infected));

        sendMail();
        assertThat(mail.to(editor.email())).anyMatch(m -> m.getSubject().equals("Quarantined upload on submission " + id)
                && m.getText().contains(author.email()) && m.getText().contains(sha256)
                && m.getText().contains("192.0.2.44"));
        mvc.perform(get("/api/submissions/" + id).session(author.session()))
                .andExpect(jsonPath("$.versions[0].fileName").isEmpty());
    }

    @Test
    void pdfsWithActiveContentAreQuarantined() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        editorOf(venueId);
        Person author = person();
        long id = draft(author, venueId);
        for (byte[] active : List.of(TestPdfs.withJavaScript(), TestPdfs.withLaunchAction(), TestPdfs.withEmbeddedFile())) {
            upload(author, id, active).andExpect(status().isUnprocessableContent());
        }
        Integer count = jdbc.queryForObject("select count(*) from quarantined_file where submission_id = ?",
                Integer.class, id);
        assertThat(count).isEqualTo(3);
        upload(author, id, PDF).andExpect(status().isOk());
    }

    @Test
    void nothingIsStoredWhileTheScannerIsDown() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person author = person();
        long id = draft(author, venueId);
        TestcontainersConfig.scannerUnavailable = true;
        upload(author, id, PDF).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/submissions/" + id).session(author.session()))
                .andExpect(jsonPath("$.versions[0].fileName").isEmpty());
    }

    @Test
    void storedFilesAreRescannedBeforeEveryDownload() throws Exception {
        long venueId = openVenue("DOUBLE_BLIND");
        Person editor = editorOf(venueId);
        Person author = person();
        long id = submitPaper(author.session(), venueId, author.email());
        String url = "/api/submissions/" + id + "/versions/1/file";
        mvc.perform(get(url).session(editor.session())).andExpect(status().isOk());

        TestcontainersConfig.scannerUnavailable = true;
        mvc.perform(get(url).session(editor.session())).andExpect(status().isServiceUnavailable());
        TestcontainersConfig.scannerUnavailable = false;

        TestcontainersConfig.scannerFlagsEverything = true;
        mvc.perform(get(url).session(editor.session())).andExpect(status().isConflict());
        TestcontainersConfig.scannerFlagsEverything = false;
        mvc.perform(get(url).session(author.session())).andExpect(status().isConflict());

        var row = jdbc.queryForMap("select * from quarantined_file where submission_id = ?", id);
        assertThat((String) row.get("original_key")).startsWith("submissions/" + id + "/v1/");
        assertThat((String) row.get("storage_key")).startsWith("quarantine/");
        sendMail();
        assertThat(mail.to(editor.email())).anyMatch(m -> m.getSubject().equals("Quarantined upload on submission " + id));
    }
}
