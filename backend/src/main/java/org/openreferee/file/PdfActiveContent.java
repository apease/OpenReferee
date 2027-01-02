package org.openreferee.file;

import java.io.IOException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.TreeSet;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSDocument;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.cos.COSObjectKey;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;

/**
 * Finds active content in a PDF: scripts, actions that run programs, open other files or send
 * data, attached files, XFA forms, and embedded media. Every object in the file is examined, not
 * only those reachable from the page tree, and names hidden in compressed object streams or
 * written with {@code #xx} escapes are decoded by the parser first. Papers need none of these;
 * ordinary links ({@code /URI}, {@code /GoTo}) are allowed.
 */
public final class PdfActiveContent {

    /** Action types that run code, launch programs, open other files or submit data. */
    static final Set<String> ACTIONS = Set.of(
            "JavaScript", "Launch", "GoToE", "GoToR", "ImportData", "SubmitForm", "RichMediaExecute", "Rendition");

    /** Annotation types that carry attachments or media players. */
    static final Set<String> ANNOTATIONS = Set.of("FileAttachment", "RichMedia", "Screen", "Movie", "Sound", "3D");

    /** Stops inspecting a file with more objects than any paper has. */
    static final int MAX_OBJECTS = 5_000_000;

    private PdfActiveContent() {}

    /**
     * Returns a description of each kind of active content found, sorted; empty if there is none.
     * A file that cannot be parsed, or is encrypted, is reported too, since it cannot be checked.
     */
    public static Set<String> find(byte[] pdf) {
        Set<String> found = new TreeSet<>();
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            if (doc.isEncrypted()) {
                found.add("encryption (remove any password or protection)");
            }
            COSDocument cos = doc.getDocument();
            Set<COSBase> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            visit(cos.getTrailer(), found, seen);
            for (COSObjectKey key : Set.copyOf(cos.getXrefTable().keySet())) {
                COSObject object = cos.getObjectFromPool(key);
                if (object != null) {
                    visit(object.getObject(), found, seen);
                }
                if (seen.size() > MAX_OBJECTS) {
                    found.add("too many objects to check");
                    break;
                }
            }
        } catch (InvalidPasswordException e) {
            found.add("encryption (remove any password or protection)");
        } catch (IOException | RuntimeException e) {
            found.add("a structure that could not be read");
        }
        return found;
    }

    private static void visit(COSBase base, Set<String> found, Set<COSBase> seen) {
        if (base == null || base instanceof COSObject || !seen.add(base)) {
            return;
        }
        if (base instanceof COSDictionary dict) {
            check(dict, found);
            for (COSBase value : dict.getValues()) {
                visit(value, found, seen);
            }
        } else if (base instanceof COSArray array) {
            for (COSBase value : array) {
                visit(value, found, seen);
            }
        }
    }

    private static void check(COSDictionary dict, Set<String> found) {
        String action = dict.getNameAsString(COSName.S);
        if (action != null && ACTIONS.contains(action)) {
            found.add(action.equals("JavaScript") ? "JavaScript" : "a " + action + " action");
        }
        if (dict.containsKey(COSName.JS) || dict.containsKey(COSName.JAVA_SCRIPT)) {
            found.add("JavaScript");
        }
        if (dict.containsKey(COSName.EMBEDDED_FILES) || dict.containsKey(COSName.EF)
                || COSName.EMBEDDED_FILE.equals(dict.getCOSName(COSName.TYPE))) {
            found.add("embedded files");
        }
        if (dict.containsKey(COSName.XFA)) {
            found.add("an XFA form");
        }
        if (dict.containsKey(COSName.getPDFName("RichMediaContent"))) {
            found.add("embedded media");
        }
        String subtype = dict.getNameAsString(COSName.SUBTYPE);
        if (subtype != null && ANNOTATIONS.contains(subtype)) {
            found.add("a " + subtype + " annotation");
        }
    }
}
