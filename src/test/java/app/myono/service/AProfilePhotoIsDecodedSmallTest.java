package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.management.ManagementFactory;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una foto grande per un profilo da 256 pixel si decodifica già piccola.
 *
 * <p><b>Scan S-015.</b> Il tetto è di cinquanta megapixel e si conservano 256 pixel: decodificata
 * intera, una foto vicina al tetto sono duecento megabyte di heap, e due caricamenti insieme bastavano
 * per l'OutOfMemory. Qui si misura quello che il thread alloca davvero per ridurre una foto da dodici
 * megapixel: intera sarebbero almeno 36 MB solo per i pixel.
 */
class AProfilePhotoIsDecodedSmallTest {

    @Test
    @DisplayName("ridurre una foto da 12 megapixel a 256 px alloca una frazione della foto intera")
    void aBigPhotoIsDecodedSubsampled() throws IOException {
        byte[] photo = aPhoto(4000, 3000);
        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().getId();

        ImageShrink.toJpeg(photo, 256, 0.75f);
        long before = threads.getThreadAllocatedBytes(thread);
        byte[] stored = ImageShrink.toJpeg(photo, 256, 0.75f);
        long allocated = threads.getThreadAllocatedBytes(thread) - before;

        assertThat(stored).isNotEmpty();
        assertThat(allocated).as("byte allocati per ridurre la foto").isLessThan(20L * 1024 * 1024);
    }

    private static byte[] aPhoto(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D pen = image.createGraphics();
        pen.setPaint(new GradientPaint(0, 0, Color.ORANGE, width, height, Color.BLUE));
        pen.fillRect(0, 0, width, height);
        pen.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", out);
        return out.toByteArray();
    }
}
