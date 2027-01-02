package org.openreferee.file;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;

/**
 * Checks a LaTeX source archive (.zip or .tar.gz) entry by entry, entirely in memory; nothing is
 * ever extracted to disk. Entry names must be plain relative paths, only regular files and
 * directories are allowed, file types come from an allowlist, and counts and unpacked sizes are
 * measured on the bytes actually decompressed, so a zip bomb is stopped however its headers lie.
 * The archive is never compiled or otherwise run.
 */
public final class SourceArchives {

    /** File types a LaTeX source archive may contain. */
    static final Set<String> EXTENSIONS = Set.of(
            "tex", "ltx", "sty", "cls", "clo", "bst", "bib", "bbl", "bbx", "cbx", "lbx", "dbx", "def", "cfg",
            "fd", "dtx", "ins", "ist", "tikz", "pgf", "txt", "md", "csv", "tsv", "dat",
            "pdf", "png", "jpg", "jpeg", "eps", "ps");

    /** Files without an extension that may be included. */
    static final Set<String> PLAIN_NAMES = Set.of("README", "LICENSE");

    static final int MAX_NAME_LENGTH = 255;
    static final int MAX_DEPTH = 16;

    /** Archives below this unpacked size are never counted as bombs, whatever their ratio. */
    static final long RATIO_FLOOR = 10L * 1024 * 1024;

    private static final Pattern SEGMENT = Pattern.compile("[\\p{L}\\p{N} ._+()\\[\\]-]+");
    private static final int S_IFMT = 0170000;
    private static final int S_IFREG = 0100000;
    private static final int S_IFDIR = 0040000;

    private SourceArchives() {}

    /**
     * The limits on an archive.
     *
     * @param maxEntries the most entries, files and directories together
     * @param maxUnpacked the most bytes all files may unpack to
     * @param maxRatio the highest ratio of unpacked bytes to archive bytes, above {@link #RATIO_FLOOR}
     * @param maxMember the most bytes one file may unpack to
     */
    public record Limits(int maxEntries, long maxUnpacked, int maxRatio, long maxMember) {}

    /** Receives each file in the archive, as it is read. */
    @FunctionalInterface
    public interface MemberCheck {
        void check(String name, InputStream content) throws IOException;
    }

    /**
     * Why an archive was refused. Suspicious problems look like an attack (path tricks, links, bombs,
     * encryption); others are mistakes the author can fix.
     */
    public static final class Problem extends Exception {

        private final boolean suspicious;

        Problem(String message, boolean suspicious) {
            super(message);
            this.suspicious = suspicious;
        }

        public boolean suspicious() {
            return suspicious;
        }
    }

    /**
     * Checks every entry and hands each file to {@code check}.
     *
     * @return the number of files in the archive
     * @throws Problem if the archive breaks a rule
     * @throws IOException if {@code check} fails, for example because the virus scanner cannot be
     *     reached
     */
    public static int inspect(byte[] archive, Limits limits, MemberCheck check) throws Problem, IOException {
        if (isZip(archive)) {
            return inspectZip(archive, limits, check);
        }
        if (isGzip(archive)) {
            return inspectTarGz(archive, limits, check);
        }
        throw new Problem("The source archive must be a .zip or .tar.gz file", false);
    }

    /** True if the content starts with a zip local file header. */
    public static boolean isZip(byte[] b) {
        return b.length >= 4 && b[0] == 'P' && b[1] == 'K' && b[2] == 3 && b[3] == 4;
    }

    /** True if the content starts with the gzip header, as a .tar.gz does. */
    public static boolean isGzip(byte[] b) {
        return b.length >= 2 && (b[0] & 0xff) == 0x1f && (b[1] & 0xff) == 0x8b;
    }

    private static int inspectZip(byte[] archive, Limits limits, MemberCheck check) throws Problem, IOException {
        var counter = new Counter(archive.length, limits);
        try (ZipFile zip = ZipFile.builder()
                .setSeekableByteChannel(new SeekableInMemoryByteChannel(archive))
                .setIgnoreLocalFileHeader(false)
                .get()) {
            var entries = zip.getEntries();
            while (entries.hasMoreElements()) {
                ZipArchiveEntry entry = entries.nextElement();
                if (entry.getGeneralPurposeBit().usesEncryption()) {
                    throw new Problem("The source archive contains encrypted entries", true);
                }
                int type = entry.getUnixMode() & S_IFMT;
                boolean directory = entry.isDirectory();
                if (entry.isUnixSymlink() || (type != 0 && type != S_IFREG && type != S_IFDIR)) {
                    throw new Problem("The source archive contains a link or special file: " + shown(entry.getName()),
                            true);
                }
                String name = counter.admit(entry.getName(), directory);
                if (!directory) {
                    if (!zip.canReadEntryData(entry)) {
                        throw new Problem("The source archive uses an unsupported compression method", false);
                    }
                    try (InputStream in = zip.getInputStream(entry)) {
                        counter.read(name, in, check);
                    }
                }
            }
        } catch (BombException e) {
            throw e.problem();
        } catch (CheckFailed e) {
            throw (IOException) e.getCause();
        } catch (IOException | IllegalArgumentException e) {
            throw new Problem("The source archive is damaged or malformed", true);
        }
        return counter.files;
    }

    private static int inspectTarGz(byte[] archive, Limits limits, MemberCheck check) throws Problem, IOException {
        var counter = new Counter(archive.length, limits);
        try (var tar = new TarArchiveInputStream(
                new GzipCompressorInputStream(new ByteArrayInputStream(archive), true))) {
            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                boolean directory = entry.isDirectory();
                if (!directory && !entry.isFile() || entry.isSymbolicLink() || entry.isLink()) {
                    throw new Problem("The source archive contains a link or special file: " + shown(entry.getName()),
                            true);
                }
                String name = counter.admit(entry.getName(), directory);
                if (!directory) {
                    counter.read(name, tar, check);
                }
            }
        } catch (BombException e) {
            throw e.problem();
        } catch (CheckFailed e) {
            throw (IOException) e.getCause();
        } catch (IOException | IllegalArgumentException e) {
            throw new Problem("The source archive is damaged or malformed", true);
        }
        return counter.files;
    }

    /**
     * Returns the normalised form of an entry name, or fails if it is not a plain relative path
     * to an allowed file.
     */
    static String checkName(String raw, boolean directory) throws Problem {
        if (raw == null || raw.isEmpty() || raw.length() > MAX_NAME_LENGTH) {
            throw new Problem("The source archive has an entry with an empty or over-long name", true);
        }
        String name = directory && raw.endsWith("/") ? raw.substring(0, raw.length() - 1) : raw;
        if (name.startsWith("/") || name.contains("\\") || name.contains(":") || name.chars().anyMatch(c -> c < 0x20 || c == 0x7f)) {
            throw new Problem("The source archive has an unsafe entry name: " + shown(raw), true);
        }
        String[] segments = name.split("/", -1);
        if (segments.length > MAX_DEPTH) {
            throw new Problem("The source archive nests folders too deeply: " + shown(raw), false);
        }
        for (String segment : segments) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                throw new Problem("The source archive has an unsafe entry name: " + shown(raw), true);
            }
            if (segment.startsWith(".") || segment.equals("__MACOSX")) {
                throw new Problem("Remove hidden and system files (such as .DS_Store and __MACOSX) from the"
                        + " source archive: " + shown(raw), false);
            }
            if (!SEGMENT.matcher(segment).matches()) {
                throw new Problem("The source archive has an entry name with unusual characters: " + shown(raw), false);
            }
        }
        if (!directory) {
            String last = segments[segments.length - 1];
            int dot = last.lastIndexOf('.');
            String extension = dot < 0 ? "" : last.substring(dot + 1).toLowerCase(Locale.ROOT);
            if (dot < 0 ? !PLAIN_NAMES.contains(last) : !EXTENSIONS.contains(extension)) {
                throw new Problem("The source archive may hold only LaTeX sources, bibliographies and figures;"
                        + " this file type is not accepted: " + shown(raw), false);
            }
        }
        return name;
    }

    private static String shown(String name) {
        String printable = name == null ? "" : name.replaceAll("\\p{Cntrl}", "?");
        return printable.length() > 100 ? printable.substring(0, 100) + "..." : printable;
    }

    /** Counts entries and unpacked bytes across the archive and enforces the limits. */
    private static final class Counter {

        private final long archiveSize;
        private final Limits limits;
        private final Set<String> names = new HashSet<>();
        private int entries;
        private int files;
        private long unpacked;

        Counter(long archiveSize, Limits limits) {
            this.archiveSize = archiveSize;
            this.limits = limits;
        }

        String admit(String raw, boolean directory) throws Problem {
            if (++entries > limits.maxEntries()) {
                throw new Problem("The source archive has more than " + limits.maxEntries() + " entries", false);
            }
            String name = checkName(raw, directory);
            if (!names.add(name.toLowerCase(Locale.ROOT))) {
                throw new Problem("The source archive has two entries named " + shown(name), true);
            }
            if (!directory) {
                files++;
            }
            return name;
        }

        void read(String name, InputStream in, MemberCheck check) throws IOException {
            var counted = new Counted(in);
            try {
                check.check(name, counted);
            } catch (BombException e) {
                throw e;
            } catch (IOException e) {
                throw new CheckFailed(e);
            }
            counted.transferTo(OutputStream.nullOutputStream());
        }

        /** Counts each byte read against the member and archive limits. */
        private final class Counted extends FilterInputStream {

            private long member;

            Counted(InputStream in) {
                super(in);
            }

            @Override
            public int read() throws IOException {
                int b = super.read();
                if (b >= 0) {
                    count(1);
                }
                return b;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                int n = super.read(b, off, len);
                if (n > 0) {
                    count(n);
                }
                return n;
            }

            @Override
            public void close() {}

            private void count(int n) throws BombException {
                member += n;
                unpacked += n;
                if (member > limits.maxMember() || unpacked > limits.maxUnpacked()
                        || (unpacked > RATIO_FLOOR && unpacked > archiveSize * limits.maxRatio())) {
                    throw new BombException(new Problem(
                            "The source archive unpacks to far more than its size (a zip bomb)", true));
                }
            }
        }
    }

    /** A failure of the {@link MemberCheck} itself, such as an unreachable virus scanner. */
    private static final class CheckFailed extends IOException {
        CheckFailed(IOException cause) {
            super(cause.getMessage(), cause);
        }
    }

    /** Carries a {@link Problem} out of a stream read, where only IOExceptions may be thrown. */
    private static final class BombException extends IOException {

        private final transient Problem problem;

        BombException(Problem problem) {
            super(problem.getMessage());
            this.problem = problem;
        }

        Problem problem() {
            return problem;
        }
    }
}
