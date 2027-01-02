package org.openreferee;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionLaunch;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination;

/** Small real PDFs for tests, clean or carrying the kinds of active content uploads must not have. */
public final class TestPdfs {

    private TestPdfs() {}

    /** A one-page PDF whose title is the given text, so different texts give different files. */
    public static byte[] clean(String title) {
        return build(doc -> doc.getDocumentInformation().setTitle(title));
    }

    /** A clean PDF that opens at a fitted first page, as LaTeX's hyperref often writes. */
    public static byte[] withOpenDestination() {
        return build(doc -> {
            var fit = new PDPageFitDestination();
            fit.setPage(doc.getPage(0));
            doc.getDocumentCatalog().setOpenAction(fit);
        });
    }

    public static byte[] withJavaScript() {
        return build(doc -> doc.getDocumentCatalog().setOpenAction(new PDActionJavaScript("app.alert('hi');")));
    }

    public static byte[] withLaunchAction() {
        return build(doc -> {
            var link = new PDAnnotationLink();
            var launch = new PDActionLaunch();
            launch.setFile(new PDComplexFileSpecification());
            link.setAction(launch);
            doc.getPage(0).getAnnotations().add(link);
        });
    }

    public static byte[] withEmbeddedFile() {
        return build(doc -> {
            var spec = new PDComplexFileSpecification();
            spec.setFile("payload.txt");
            spec.setEmbeddedFile(new PDEmbeddedFile(doc, new ByteArrayInputStream(new byte[] {1, 2, 3})));
            var tree = new PDEmbeddedFilesNameTreeNode();
            tree.setNames(Map.of("payload.txt", spec));
            var names = new PDDocumentNameDictionary(doc.getDocumentCatalog());
            names.setEmbeddedFiles(tree);
            doc.getDocumentCatalog().setNames(names);
        });
    }

    private interface Change {
        void apply(PDDocument doc) throws IOException;
    }

    private static byte[] build(Change change) {
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage());
            change.apply(doc);
            var out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
