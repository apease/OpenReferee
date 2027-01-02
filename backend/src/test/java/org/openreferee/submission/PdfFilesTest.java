package org.openreferee.submission;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PdfFilesTest {

    @Test
    void cleansFileNames() {
        assertThat(PdfFiles.cleanFileName("C:\\Users\\me\\paper.pdf")).isEqualTo("paper.pdf");
        assertThat(PdfFiles.cleanFileName("../../etc/passwd")).isEqualTo("passwd");
        assertThat(PdfFiles.cleanFileName("a\"b\nc.pdf")).isEqualTo("abc.pdf");
        assertThat(PdfFiles.cleanFileName(null)).isEqualTo("paper.pdf");
        assertThat(PdfFiles.cleanFileName("x".repeat(300) + ".pdf")).hasSize(200).endsWith(".pdf");
        assertThat(PdfFiles.cleanFileName("/", "source.zip")).isEqualTo("source.zip");
    }

    @Test
    void hashesContent() throws Exception {
        assertThat(PdfFiles.sha256("abc".getBytes(StandardCharsets.US_ASCII)))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }
}
