package org.openreferee.venue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class VenueImagesTest {

    static byte[] image(int width, int height, String format, int type) throws IOException {
        var img = new BufferedImage(width, height, type);
        var g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, width / 2, height);
        g.dispose();
        var out = new ByteArrayOutputStream();
        ImageIO.write(img, format, out);
        return out.toByteArray();
    }

    private static BufferedImage read(byte[] png) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(png));
    }

    @Test
    void shrinksLargeImagesToTheMaximumSideKeepingTheirShape() throws Exception {
        byte[] png = VenueImages.toPng(new ByteArrayInputStream(
                image(2400, 800, "jpeg", BufferedImage.TYPE_INT_RGB)));
        BufferedImage out = read(png);
        assertThat(out.getWidth()).isEqualTo(VenueImages.MAX_SIDE);
        assertThat(out.getHeight()).isEqualTo(200);
    }

    @Test
    void leavesSmallImagesTheirSizeAndKeepsTransparency() throws Exception {
        byte[] png = VenueImages.toPng(new ByteArrayInputStream(
                image(120, 40, "png", BufferedImage.TYPE_INT_ARGB)));
        BufferedImage out = read(png);
        assertThat(out.getWidth()).isEqualTo(120);
        assertThat(out.getHeight()).isEqualTo(40);
        assertThat(out.getColorModel().hasAlpha()).isTrue();
        assertThat(out.getRGB(100, 20) >>> 24).isZero();
    }

    @Test
    void acceptsGif() throws Exception {
        byte[] png = VenueImages.toPng(new ByteArrayInputStream(
                image(50, 900, "gif", BufferedImage.TYPE_INT_RGB)));
        BufferedImage out = read(png);
        assertThat(out.getHeight()).isEqualTo(VenueImages.MAX_SIDE);
        assertThat(out.getWidth()).isEqualTo(33);
    }

    @Test
    void refusesFilesThatAreNotSupportedImages() throws Exception {
        byte[] bmp = image(10, 10, "bmp", BufferedImage.TYPE_INT_RGB);
        assertThatThrownBy(() -> VenueImages.toPng(new ByteArrayInputStream(bmp)))
                .isInstanceOf(VenueImages.UnsupportedImageException.class);
        byte[] svg = "<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>"
                .getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> VenueImages.toPng(new ByteArrayInputStream(svg)))
                .isInstanceOf(VenueImages.UnsupportedImageException.class);
    }

    @Test
    void refusesTruncatedImages() throws Exception {
        byte[] png = image(300, 300, "png", BufferedImage.TYPE_INT_RGB);
        byte[] truncated = java.util.Arrays.copyOf(png, 60);
        assertThatThrownBy(() -> VenueImages.toPng(new ByteArrayInputStream(truncated)))
                .isInstanceOf(VenueImages.UnsupportedImageException.class);
    }
}
