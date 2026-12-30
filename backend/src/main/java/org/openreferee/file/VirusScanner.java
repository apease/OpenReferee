package org.openreferee.file;

import java.io.IOException;
import java.io.InputStream;

/** Scans uploaded content for malware before it is stored. */
public interface VirusScanner {

    /** The outcome of a scan: clean, or infected with the named signature. */
    record Result(boolean clean, String signature) {

        public static final Result CLEAN = new Result(true, null);

        public static Result infected(String signature) {
            return new Result(false, signature);
        }
    }

    /**
     * Scans the content.
     *
     * @throws IOException if the scanner cannot be reached or fails; callers must then reject the
     *     upload rather than store unscanned content
     */
    Result scan(InputStream content) throws IOException;
}
