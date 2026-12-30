package org.openreferee.submission;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PdfFilesTest {

    @Test
    void recognisesThePdfHeader() throws Exception {
        assertThat(PdfFiles.looksLikePdf(stream("%PDF-1.7\n..."))).isTrue();
        assertThat(PdfFiles.looksLikePdf(stream("<html>"))).isFalse();
        assertThat(PdfFiles.looksLikePdf(stream(""))).isFalse();
    }

    @Test
    void cleansFileNames() {
        assertThat(PdfFiles.cleanFileName("C:\\Users\\me\\paper.pdf")).isEqualTo("paper.pdf");
        assertThat(PdfFiles.cleanFileName("../../etc/passwd")).isEqualTo("passwd");
        assertThat(PdfFiles.cleanFileName("a\"b\nc.pdf")).isEqualTo("abc.pdf");
        assertThat(PdfFiles.cleanFileName(null)).isEqualTo("paper.pdf");
        assertThat(PdfFiles.cleanFileName("x".repeat(300) + ".pdf")).hasSize(200).endsWith(".pdf");
    }

    @Test
    void hashesContent() throws Exception {
        assertThat(PdfFiles.sha256(stream("abc")))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    private static ByteArrayInputStream stream(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.US_ASCII));
    }
}
