package org.openreferee.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openreferee.TestPdfs;
import org.openreferee.common.OpenRefereeProperties;
import org.springframework.util.unit.DataSize;

class UploadScreeningTest {

    static final String MARKER = "EICAR";

    static final VirusScanner SCANNER = content ->
            new String(content.readAllBytes(), StandardCharsets.ISO_8859_1).contains(MARKER)
                    ? VirusScanner.Result.infected("Eicar-Test-Signature")
                    : VirusScanner.Result.CLEAN;

    static UploadScreening screening(VirusScanner scanner) {
        var uploads = new OpenRefereeProperties.Uploads(DataSize.ofMegabytes(50), null, DataSize.ofMegabytes(50), 100,
                DataSize.ofMegabytes(50), 100);
        var properties = new OpenRefereeProperties(true, null, null, null, uploads,
                new OpenRefereeProperties.VirusScan(true, "localhost", 3310, Duration.ofSeconds(1)), null, null);
        return new UploadScreening(scanner, properties);
    }

    @Test
    void recognisesThePdfHeader() {
        assertThat(UploadScreening.looksLikePdf("%PDF-1.7\n...".getBytes(StandardCharsets.US_ASCII))).isTrue();
        assertThat(UploadScreening.looksLikePdf("<html>".getBytes(StandardCharsets.US_ASCII))).isFalse();
        assertThat(UploadScreening.looksLikePdf(new byte[0])).isFalse();
    }

    @Test
    void pdfsAreRejectedQuarantinedOrPassed() throws Exception {
        var screening = screening(SCANNER);
        assertThat(screening.screenPdf(TestPdfs.clean("ok")).clean()).isTrue();
        assertThat(screening.screenPdf("<html>".getBytes(StandardCharsets.US_ASCII)).outcome())
                .isEqualTo(UploadScreening.Outcome.REJECTED);
        var infected = screening.screenPdf(("%PDF-1.4 " + MARKER).getBytes(StandardCharsets.US_ASCII));
        assertThat(infected.outcome()).isEqualTo(UploadScreening.Outcome.SUSPICIOUS);
        assertThat(infected.reason()).contains("Eicar-Test-Signature");
        var scripted = screening.screenPdf(TestPdfs.withJavaScript());
        assertThat(scripted.outcome()).isEqualTo(UploadScreening.Outcome.SUSPICIOUS);
        assertThat(scripted.reason()).contains("JavaScript");
    }

    @Test
    void everyArchiveEntryIsScannedAndPdfEntriesChecked() throws Exception {
        var screening = screening(SCANNER);
        var clean = screening.screenSourceArchive(SourceArchivesTest.zipBytes(Map.of(
                "main.tex", "x".getBytes(StandardCharsets.US_ASCII), "fig.pdf", TestPdfs.clean("fig"))));
        assertThat(clean.verdict().clean()).isTrue();
        assertThat(clean.files()).isEqualTo(2);

        var infected = screening.screenSourceArchive(SourceArchivesTest.zip(Map.of("main.tex", MARKER)));
        assertThat(infected.verdict().outcome()).isEqualTo(UploadScreening.Outcome.SUSPICIOUS);

        var scripted = screening.screenSourceArchive(SourceArchivesTest.zipBytes(Map.of(
                "fig.pdf", TestPdfs.withJavaScript())));
        assertThat(scripted.verdict().outcome()).isEqualTo(UploadScreening.Outcome.SUSPICIOUS);
        assertThat(scripted.verdict().reason()).contains("fig.pdf");

        var wrongType = screening.screenSourceArchive(SourceArchivesTest.zip(Map.of("run.exe", "MZ")));
        assertThat(wrongType.verdict().outcome()).isEqualTo(UploadScreening.Outcome.REJECTED);
    }

    @Test
    void anUnavailableScannerFailsClosed() {
        var screening = screening(content -> {
            throw new IOException("clamd unreachable");
        });
        assertThatThrownBy(() -> screening.screenPdf(TestPdfs.clean("ok"))).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> screening.screenSourceArchive(SourceArchivesTest.zip(Map.of("main.tex", "x"))))
                .isInstanceOf(IOException.class);
    }
}
