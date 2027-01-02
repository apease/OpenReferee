package org.openreferee.file;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import org.openreferee.common.OpenRefereeProperties;
import org.springframework.stereotype.Service;

/**
 * Decides whether an uploaded file may be stored. Every file is scanned by the virus scanner;
 * PDFs are also checked for active content, and source archives are checked entry by entry, with
 * every entry scanned too. Checks fail closed: if the scanner cannot be reached or errs, the
 * caller gets an {@link IOException} and must store nothing.
 */
@Service
public class UploadScreening {

    private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final VirusScanner scanner;
    private final OpenRefereeProperties.Uploads limits;

    public UploadScreening(VirusScanner scanner, OpenRefereeProperties properties) {
        this.scanner = scanner;
        this.limits = properties.uploads();
    }

    /** What to do with an upload. */
    public enum Outcome {
        CLEAN,
        /** Refused for a reason the uploader can fix; nothing is kept. */
        REJECTED,
        /** Looks malicious; the file is quarantined and editors are alerted. */
        SUSPICIOUS
    }

    /** The result of screening, with a reason for anything but {@link Outcome#CLEAN}. */
    public record Verdict(Outcome outcome, String reason) {

        static final Verdict CLEAN = new Verdict(Outcome.CLEAN, null);

        static Verdict rejected(String reason) {
            return new Verdict(Outcome.REJECTED, reason);
        }

        static Verdict suspicious(String reason) {
            return new Verdict(Outcome.SUSPICIOUS, reason);
        }

        public boolean clean() {
            return outcome == Outcome.CLEAN;
        }
    }

    /** True if the content starts with the PDF header. */
    public static boolean looksLikePdf(byte[] content) {
        return content.length >= PDF_MAGIC.length && Arrays.equals(content, 0, PDF_MAGIC.length, PDF_MAGIC, 0,
                PDF_MAGIC.length);
    }

    /**
     * Screens a paper PDF.
     *
     * @throws IOException if the virus scanner is unavailable or fails
     */
    public Verdict screenPdf(byte[] content) throws IOException {
        if (!looksLikePdf(content)) {
            return Verdict.rejected("The file must be a PDF");
        }
        VirusScanner.Result scan = scanner.scan(new ByteArrayInputStream(content));
        if (!scan.clean()) {
            return Verdict.suspicious("Virus scanner: " + scan.signature());
        }
        Set<String> active = PdfActiveContent.find(content);
        if (!active.isEmpty()) {
            return Verdict.suspicious("Active content in the PDF: " + String.join(", ", active));
        }
        return Verdict.CLEAN;
    }

    /**
     * Rescans a stored file before it is handed to anyone, with the scanner's current signatures.
     *
     * @throws IOException if the virus scanner is unavailable or fails
     */
    public Verdict rescan(InputStream content) throws IOException {
        VirusScanner.Result scan = scanner.scan(content);
        return scan.clean() ? Verdict.CLEAN : Verdict.suspicious("Virus scanner: " + scan.signature());
    }

    /** The result of screening a source archive: the verdict and, when clean, its file count. */
    public record ArchiveVerdict(Verdict verdict, int files) {}

    /**
     * Screens a LaTeX source archive: the whole archive is scanned, then every entry is checked
     * and scanned, and PDF entries are checked for active content like papers.
     *
     * @throws IOException if the virus scanner is unavailable or fails
     */
    public ArchiveVerdict screenSourceArchive(byte[] archive) throws IOException {
        VirusScanner.Result whole = scanner.scan(new ByteArrayInputStream(archive));
        if (!whole.clean()) {
            return new ArchiveVerdict(Verdict.suspicious("Virus scanner: " + whole.signature()), 0);
        }
        var archiveLimits = new SourceArchives.Limits(limits.sourceMaxFiles(), limits.sourceMaxUnpackedSize().toBytes(),
                limits.sourceMaxRatio(), limits.maxSize().toBytes());
        String[] found = new String[1];
        try {
            int files = SourceArchives.inspect(archive, archiveLimits, (name, in) -> {
                if (found[0] != null) {
                    return;
                }
                if (name.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
                    byte[] pdf = in.readAllBytes();
                    VirusScanner.Result scan = scanner.scan(new ByteArrayInputStream(pdf));
                    if (!scan.clean()) {
                        found[0] = "Virus scanner: " + scan.signature() + " in " + name;
                        return;
                    }
                    Set<String> active = PdfActiveContent.find(pdf);
                    if (!active.isEmpty()) {
                        found[0] = "Active content (" + String.join(", ", active) + ") in " + name;
                    }
                } else {
                    VirusScanner.Result scan = scanner.scan(in);
                    if (!scan.clean()) {
                        found[0] = "Virus scanner: " + scan.signature() + " in " + name;
                    }
                }
            });
            return found[0] != null
                    ? new ArchiveVerdict(Verdict.suspicious(found[0]), 0)
                    : new ArchiveVerdict(Verdict.CLEAN, files);
        } catch (SourceArchives.Problem p) {
            return new ArchiveVerdict(p.suspicious() ? Verdict.suspicious(p.getMessage())
                    : Verdict.rejected(p.getMessage()), 0);
        }
    }
}
