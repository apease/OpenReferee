package org.openreferee.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.Deflater;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.junit.jupiter.api.Test;

class SourceArchivesTest {

    static final SourceArchives.Limits LIMITS = new SourceArchives.Limits(100, 50_000_000, 100, 20_000_000);

    @Test
    void acceptsLatexSourcesAndHandsOverEveryFile() throws Exception {
        byte[] zip = zip(Map.of("paper/", "", "paper/main.tex", "\\documentclass{article}", "paper/refs.bib", "@x{}",
                "paper/figs/plot.png", "png"));
        List<String> seen = new ArrayList<>();
        int files = SourceArchives.inspect(zip, LIMITS, (name, in) -> {
            in.readAllBytes();
            seen.add(name);
        });
        assertThat(files).isEqualTo(3);
        assertThat(seen).containsExactlyInAnyOrder("paper/main.tex", "paper/refs.bib", "paper/figs/plot.png");
        assertThat(SourceArchives.inspect(tarGz(Map.of("main.tex", "x", "README", "y")), LIMITS, (n, in) -> {}))
                .isEqualTo(2);
    }

    @Test
    void pathTricksAreSuspicious() {
        for (String name : List.of("../evil.tex", "a/../../evil.tex", "/etc/evil.tex", "C:/evil.tex", "..\\evil.tex",
                "a//b.tex", "./a.tex")) {
            Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(
                    () -> SourceArchives.inspect(zip(Map.of(name, "x")), LIMITS, (n, in) -> in.readAllBytes()));
            assertThat(thrown).as(name).isInstanceOf(SourceArchives.Problem.class);
            assertThat(((SourceArchives.Problem) thrown).suspicious()).as(name).isTrue();
        }
    }

    @Test
    void linksAreSuspiciousInZipAndTar() throws Exception {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipArchiveOutputStream(out)) {
            var link = new ZipArchiveEntry("link.tex");
            link.setUnixMode(0120777);
            zip.putArchiveEntry(link);
            zip.write("/etc/passwd".getBytes(StandardCharsets.US_ASCII));
            zip.closeArchiveEntry();
        }
        assertProblem(out.toByteArray(), true);

        var tarOut = new ByteArrayOutputStream();
        try (var tar = new TarArchiveOutputStream(new GzipCompressorOutputStream(tarOut))) {
            var link = new TarArchiveEntry("link.tex", TarArchiveEntry.LF_SYMLINK);
            link.setLinkName("/etc/passwd");
            tar.putArchiveEntry(link);
            tar.closeArchiveEntry();
        }
        assertProblem(tarOut.toByteArray(), true);
    }

    @Test
    void zipBombsAreStoppedByTheBytesActuallyUnpacked() throws Exception {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipArchiveOutputStream(out)) {
            zip.setLevel(Deflater.BEST_COMPRESSION);
            zip.putArchiveEntry(new ZipArchiveEntry("bomb.txt"));
            byte[] zeros = new byte[1 << 20];
            for (int i = 0; i < 30; i++) {
                zip.write(zeros);
            }
            zip.closeArchiveEntry();
        }
        assertThat(out.size()).isLessThan(100_000);
        assertProblem(out.toByteArray(), true);
    }

    @Test
    void duplicateNamesAreSuspicious() throws Exception {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipArchiveOutputStream(out)) {
            for (String name : List.of("main.tex", "MAIN.tex")) {
                zip.putArchiveEntry(new ZipArchiveEntry(name));
                zip.write('x');
                zip.closeArchiveEntry();
            }
        }
        assertProblem(out.toByteArray(), true);
    }

    @Test
    void otherFileTypesHiddenFilesAndLimitsAreRejected() {
        assertProblem(zip(Map.of("run.sh", "rm -rf /")), false);
        assertProblem(zip(Map.of("inner.zip", "PK")), false);
        assertProblem(zip(Map.of(".DS_Store", "x")), false);
        assertProblem(zip(Map.of("__MACOSX/._main.tex", "x")), false);
        Map<String, String> many = new LinkedHashMap<>();
        for (int i = 0; i <= 100; i++) {
            many.put("f" + i + ".tex", "x");
        }
        assertProblem(zip(many), false);
        assertProblem("not an archive".getBytes(StandardCharsets.US_ASCII), false);
    }

    @Test
    void damagedArchivesAreSuspicious() {
        byte[] zip = zip(Map.of("main.tex", "x".repeat(1000)));
        byte[] cut = java.util.Arrays.copyOf(zip, zip.length / 2);
        assertProblem(cut, true);
    }

    @Test
    void scannerFailuresPassThroughUnchanged() {
        byte[] zip = zip(Map.of("main.tex", "x"));
        assertThatThrownBy(() -> SourceArchives.inspect(zip, LIMITS, (n, in) -> {
            throw new IOException("clamd unreachable");
        })).isInstanceOf(IOException.class).hasMessage("clamd unreachable");
    }

    private static void assertProblemNamed(String name, byte[] archive, boolean suspicious) {
        assertThatThrownBy(() -> SourceArchives.inspect(archive, LIMITS, (n, in) -> in.readAllBytes())).as(name)
                .isInstanceOfSatisfying(SourceArchives.Problem.class,
                        p -> assertThat(p.suspicious()).as(p.getMessage()).isEqualTo(suspicious));
    }

    private static void assertProblem(byte[] archive, boolean suspicious) {
        assertThatThrownBy(() -> SourceArchives.inspect(archive, LIMITS, (n, in) -> in.readAllBytes()))
                .isInstanceOfSatisfying(SourceArchives.Problem.class,
                        p -> assertThat(p.suspicious()).as(p.getMessage()).isEqualTo(suspicious));
    }

    static byte[] zip(Map<String, String> entries) {
        Map<String, byte[]> bytes = new LinkedHashMap<>();
        entries.forEach((name, text) -> bytes.put(name, text.getBytes(StandardCharsets.UTF_8)));
        return zipBytes(bytes);
    }

    static byte[] zipBytes(Map<String, byte[]> entries) {
        try {
            var out = new ByteArrayOutputStream();
            try (var zip = new ZipArchiveOutputStream(out)) {
                for (var e : entries.entrySet()) {
                    zip.putArchiveEntry(new ZipArchiveEntry(e.getKey()));
                    zip.write(e.getValue());
                    zip.closeArchiveEntry();
                }
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static byte[] tarGz(Map<String, String> entries) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var tar = new TarArchiveOutputStream(new GzipCompressorOutputStream(out))) {
            for (var e : entries.entrySet()) {
                byte[] content = e.getValue().getBytes(StandardCharsets.UTF_8);
                var entry = new TarArchiveEntry(e.getKey());
                entry.setSize(content.length);
                tar.putArchiveEntry(entry);
                tar.write(content);
                tar.closeArchiveEntry();
            }
        }
        return out.toByteArray();
    }
}
