package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import app.myono.dto.UploadedImage;

/**
 * Una foto verticale del telefono arriva al modello in piedi.
 *
 * <p><b>Scan S-102.</b> Il telefono salva la foto verticale come pixel orizzontali, più il tag EXIF
 * dell'orientamento. La ricodifica ignorava il tag e buttava l'EXIF (apposta, per il GPS): la scheda,
 * il piatto, il foglio della dieta arrivavano al modello coricati su un fianco. Qui gli otto casi del
 * tag, su una foto con un quadrato rosso nell'angolo in alto a sinistra dei pixel salvati: dove finisce
 * il quadrato, e se i lati si scambiano, dice se la foto è stata girata giusta. E il tag, con tutto
 * l'EXIF, non esce.
 */
class APortraitPhotoStaysUprightTest {

    private static final int WIDTH = 400;
    private static final int HEIGHT = 200;

    /** The pixels as the phone stores them: white, with a red square in the top-left corner. */
    private static byte[] storedPixels() throws IOException {
        BufferedImage stored = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D pen = stored.createGraphics();
        pen.setColor(Color.WHITE);
        pen.fillRect(0, 0, WIDTH, HEIGHT);
        pen.setColor(Color.RED);
        pen.fillRect(0, 0, 60, 60);
        pen.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(stored, "jpeg", out);
        return out.toByteArray();
    }

    /**
     * The JPEG as a phone writes it: an APP1 Exif segment where the JFIF one was, holding a TIFF
     * header and one entry - tag 0x0112, the orientation.
     */
    static byte[] withOrientation(byte[] jpeg, int orientation, ByteOrder order) {
        ByteBuffer tiff = ByteBuffer.allocate(26).order(order);
        tiff.put(order == ByteOrder.LITTLE_ENDIAN ? "II".getBytes(StandardCharsets.US_ASCII)
                : "MM".getBytes(StandardCharsets.US_ASCII));
        tiff.putShort((short) 42).putInt(8);            // magic, and the first directory right after
        tiff.putShort((short) 1);                        // one entry
        tiff.putShort((short) 0x0112).putShort((short) 3).putInt(1);   // orientation, SHORT, one value
        tiff.putShort((short) orientation).putShort((short) 0);
        tiff.putInt(0);                                  // no next directory
        byte[] exif = "Exif\0\0".getBytes(StandardCharsets.US_ASCII);
        int length = 2 + exif.length + tiff.capacity();

        int skip = 2;                                    // SOI, and the JFIF segment if there is one
        if ((jpeg[2] & 0xFF) == 0xFF && (jpeg[3] & 0xFF) == 0xE0) {
            skip = 4 + (((jpeg[4] & 0xFF) << 8) | (jpeg[5] & 0xFF));
        }
        ByteBuffer out = ByteBuffer.allocate(2 + 2 + length + jpeg.length - skip);
        out.put((byte) 0xFF).put((byte) 0xD8).put((byte) 0xFF).put((byte) 0xE1);
        out.put((byte) (length >> 8)).put((byte) length).put(exif).put(tiff.array());
        out.put(jpeg, skip, jpeg.length - skip);
        return out.array();
    }

    private static boolean red(BufferedImage image, int x, int y) {
        Color pixel = new Color(image.getRGB(x, y));
        return pixel.getRed() > 180 && pixel.getGreen() < 90 && pixel.getBlue() < 90;
    }

    @ParameterizedTest(name = "orientamento {0}: {1}x{2}, quadrato {3}")
    @CsvSource({
            "1, 400, 200, in alto a sinistra",
            "2, 400, 200, in alto a destra",
            "3, 400, 200, in basso a destra",
            "4, 400, 200, in basso a sinistra",
            "5, 200, 400, in alto a sinistra",
            "6, 200, 400, in alto a destra",
            "7, 200, 400, in basso a destra",
            "8, 200, 400, in basso a sinistra"})
    @DisplayName("ogni orientamento del telefono esce in piedi, e senza EXIF")
    void everyOrientationComesOutUpright(int orientation, int width, int height, String corner) throws IOException {
        for (ByteOrder order : new ByteOrder[] {ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN}) {
            byte[] upload = withOrientation(storedPixels(), orientation, order);

            UploadedImage sent = ImageShrink.forTheModel(new UploadedImage("image/jpeg", upload));

            BufferedImage seen = ImageIO.read(new ByteArrayInputStream(sent.content()));
            assertThat(seen.getWidth()).as("larghezza, %s", order).isEqualTo(width);
            assertThat(seen.getHeight()).as("altezza, %s", order).isEqualTo(height);
            int x = corner.endsWith("sinistra") ? 10 : width - 11;
            int y = corner.startsWith("in alto") ? 10 : height - 11;
            assertThat(red(seen, x, y)).as("il quadrato rosso %s, %s", corner, order).isTrue();
            assertThat(new String(sent.content(), StandardCharsets.ISO_8859_1)).doesNotContain("Exif");
        }
    }
}
