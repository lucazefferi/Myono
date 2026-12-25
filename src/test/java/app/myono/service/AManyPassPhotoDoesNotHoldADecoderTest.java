package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.management.ManagementFactory;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A small photo written in hundreds of passes must not hold one of the two decoders of the whole application.
 *
 * <p>Found by the security audit of 25/12: every pass of a progressive JPEG redraws the picture, a pass weighs under a
 * hundred bytes, and nothing bounded them. Two accounts could refuse everybody's photographs.
 */
class AManyPassPhotoDoesNotHoldADecoderTest {

    private static final int SIDE = 3_000;

    @Test
    @DisplayName("quattrocento passate costano come dodici")
    void thePassesAreBounded() throws Exception {
        ImageShrink.toJpeg(manyPasses(ImageShrink.MOST_PASSES), 512, 0.8f);
        long asAnEditorWrites = cpuOf(manyPasses(ImageShrink.MOST_PASSES));
        long asAnAttackWrites = cpuOf(manyPasses(400));

        assertThat(asAnAttackWrites).as("ms di CPU, contro %s con dodici passate", asAnEditorWrites)
                .isLessThan(Math.max(asAnEditorWrites, 50) * 6);
    }

    @Test
    @DisplayName("una foto progressiva vera si legge com'era")
    void aRealProgressivePhotoIsUnchanged() throws Exception {
        BufferedImage photo = new BufferedImage(600, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D canvas = photo.createGraphics();
        canvas.setPaint(new GradientPaint(0, 0, Color.RED, 600, 400, Color.BLUE));
        canvas.fillRect(0, 0, 600, 400);
        canvas.dispose();
        byte[] progressive = progressive(photo);

        BufferedImage read = ImageIO.read(new ByteArrayInputStream(ImageShrink.toJpeg(progressive, 600, 1f)));
        BufferedImage whole = ImageIO.read(new ByteArrayInputStream(progressive));
        for (int x = 10; x < 600; x += 45) {
            Color got = new Color(read.getRGB(x, x * 2 / 3));
            Color wanted = new Color(whole.getRGB(x, x * 2 / 3));
            assertThat(Math.abs(got.getRed() - wanted.getRed())).isLessThan(8);
            assertThat(Math.abs(got.getBlue() - wanted.getBlue())).isLessThan(8);
        }
    }

    private static long cpuOf(byte[] jpeg) throws Exception {
        var clock = ManagementFactory.getThreadMXBean();
        long before = clock.getCurrentThreadCpuTime();
        assertThat(ImageShrink.toJpeg(jpeg, 512, 0.8f)).isNotNull();
        return (clock.getCurrentThreadCpuTime() - before) / 1_000_000;
    }

    private static byte[] progressive(BufferedImage photo) throws Exception {
        var out = new ByteArrayOutputStream();
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (var stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
            writer.write(null, new IIOImage(photo, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    /** A grey progressive JPEG: one pass for the brightness, then the same empty pass over and over. */
    private static byte[] manyPasses(int passes) {
        var out = new ByteArrayOutputStream();
        out.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xDB, 0, 67, 0});
        for (int i = 0; i < 64; i++) {
            out.write(1);
        }
        out.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xC2, 0, 11, 8, (byte) (SIDE >> 8), (byte) SIDE,
                (byte) (SIDE >> 8), (byte) SIDE, 1, 1, 0x11, 0});
        huffman(out, 0x00, 0x00);
        huffman(out, 0x10, 0xE0);
        long blocks = (long) ((SIDE + 7) / 8) * ((SIDE + 7) / 8);
        scan(out, 0, 0);
        out.writeBytes(new byte[(int) ((blocks + 7) / 8)]);
        int symbols = (int) ((blocks + 16_383) / 16_384);
        for (int i = 1; i < passes; i++) {
            scan(out, 1, 63);
            out.writeBytes(new byte[(symbols * 15 + 7) / 8]);
        }
        out.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xD9});
        return out.toByteArray();
    }

    private static void huffman(ByteArrayOutputStream out, int table, int symbol) {
        out.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xC4, 0, 20, (byte) table, 1});
        out.writeBytes(new byte[15]);
        out.write(symbol);
    }

    private static void scan(ByteArrayOutputStream out, int from, int to) {
        out.writeBytes(new byte[] {(byte) 0xFF, (byte) 0xDA, 0, 8, 1, 1, 0, (byte) from, (byte) to, 0});
    }
}
