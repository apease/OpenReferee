package org.openreferee.venue;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * Turns an uploaded venue image into a small PNG. Decoding and re-encoding keeps only the pixels,
 * dropping metadata and anything else hidden in the file, and bounds what pages have to load.
 */
final class VenueImages {

    /** The longest side of a stored image, in pixels: enough for the largest display at 2x density. */
    static final int MAX_SIDE = 600;

    /** Images with more pixels than this are refused before decoding, so a small file cannot exhaust memory. */
    static final long MAX_PIXELS = 40_000_000L;

    private static final Set<String> FORMATS = Set.of("png", "jpeg", "gif");

    private VenueImages() {}

    /** Thrown when the upload is not an image this class accepts. */
    static final class UnsupportedImageException extends Exception {
        UnsupportedImageException(String message) {
            super(message);
        }
    }

    /** Decodes a PNG, JPEG or GIF, shrinks it to fit {@link #MAX_SIDE}, and returns it as PNG. */
    static byte[] toPng(InputStream content) throws IOException, UnsupportedImageException {
        BufferedImage image = decode(content);
        BufferedImage scaled = shrink(image, MAX_SIDE);
        var out = new ByteArrayOutputStream();
        if (!ImageIO.write(scaled, "png", out)) {
            throw new IllegalStateException("The PNG writer is always available");
        }
        return out.toByteArray();
    }

    private static BufferedImage decode(InputStream content) throws IOException, UnsupportedImageException {
        try (ImageInputStream in = ImageIO.createImageInputStream(content)) {
            Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
            if (readers == null || !readers.hasNext()) {
                throw new UnsupportedImageException("The file must be a PNG, JPEG or GIF image");
            }
            ImageReader reader = readers.next();
            try {
                if (!FORMATS.contains(reader.getFormatName().toLowerCase(Locale.ROOT))) {
                    throw new UnsupportedImageException("The file must be a PNG, JPEG or GIF image");
                }
                reader.setInput(in, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > MAX_PIXELS) {
                    throw new UnsupportedImageException("The image has too many pixels");
                }
                return reader.read(0);
            } catch (IOException | RuntimeException e) {
                throw new UnsupportedImageException("The image could not be read");
            } finally {
                reader.dispose();
            }
        }
    }

    /** Scales down to fit {@code maxSide}, halving in steps so large reductions stay smooth. Never enlarges. */
    static BufferedImage shrink(BufferedImage image, int maxSide) {
        int width = image.getWidth();
        int height = image.getHeight();
        double scale = Math.min(1.0, (double) maxSide / Math.max(width, height));
        int targetWidth = Math.max(1, (int) Math.round(width * scale));
        int targetHeight = Math.max(1, (int) Math.round(height * scale));
        BufferedImage current = image;
        do {
            width = Math.max(targetWidth, width / 2);
            height = Math.max(targetHeight, height / 2);
            current = draw(current, width, height);
        } while (width != targetWidth || height != targetHeight);
        return current;
    }

    private static BufferedImage draw(BufferedImage source, int width, int height) {
        var target = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = target.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(source, 0, 0, width, height, null);
        } finally {
            g.dispose();
        }
        return target;
    }
}
