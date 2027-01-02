package org.openreferee.file;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.openreferee.TestPdfs;

class PdfActiveContentTest {

    @Test
    void cleanPapersAndPlainDestinationsPass() {
        assertThat(PdfActiveContent.find(TestPdfs.clean("A paper"))).isEmpty();
        assertThat(PdfActiveContent.find(TestPdfs.withOpenDestination())).isEmpty();
    }

    @Test
    void findsScriptsLaunchActionsAndAttachments() {
        assertThat(PdfActiveContent.find(TestPdfs.withJavaScript())).contains("JavaScript");
        assertThat(PdfActiveContent.find(TestPdfs.withLaunchAction())).contains("a Launch action");
        assertThat(PdfActiveContent.find(TestPdfs.withEmbeddedFile())).contains("embedded files");
    }

    @Test
    void decodesEscapedNames() {
        String pdf = """
                %PDF-1.4
                1 0 obj << /Type /Catalog /Pages 2 0 R /OpenAction 3 0 R >> endobj
                2 0 obj << /Type /Pages /Kids [] /Count 0 >> endobj
                3 0 obj << /S /J#61vaScript /J#53 (app.alert(1)) >> endobj
                trailer << /Root 1 0 R >>
                %%EOF
                """;
        assertThat(PdfActiveContent.find(pdf.getBytes(StandardCharsets.US_ASCII))).contains("JavaScript");
    }

    @Test
    void reportsWhatCannotBeRead() {
        assertThat(PdfActiveContent.find("%PDF-1.4 garbage".getBytes(StandardCharsets.US_ASCII))).isNotEmpty();
        assertThat(PdfActiveContent.find(new byte[0])).isNotEmpty();
    }
}
