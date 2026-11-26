package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import app.myono.dto.UploadedImage;

/**
 * Sei foto di un telefono arrivano al modello piccole.
 *
 * <p><b>Scan S-048.</b> Spring AI trasforma tutta la richiesta in una stringa JSON e la rilegge, con
 * dentro il base64 delle foto: dieci megabyte di foto diventavano circa cento di heap. Sei foto
 * normali in una richiesta, che l'applicazione accetta (una dieta fotografata pagina per pagina),
 * facevano terminare il processo per OutOfMemory. Qui si prendono sei foto da dodici megapixel, come
 * le scatta un telefono, e si guarda cosa esce dall'intake: quello è ciò che il modello riceve.
 */
class SixPhonePhotosFitTest {

    @Test
    @DisplayName("sei foto da 12 megapixel escono JPEG, entro 2048 px, e pesano una frazione")
    void sixPhonePhotosComeOutSmall() throws IOException {
        byte[] phonePhoto = aPhotographedSheet(4032, 3024);
        List<MultipartFile> uploads = new ArrayList<>();
        for (int page = 1; page <= 6; page++) {
            uploads.add(new MockMultipartFile("photos", "pagina" + page + ".jpg", "image/jpeg", phonePhoto));
        }

        PhotoIntake.Taken taken = new PhotoIntake().from(uploads, app.myono.controller.PhotoIntake.PAPER);

        assertThat(taken.refused()).isFalse();
        assertThat(taken.images()).hasSize(6);
        long total = 0;
        for (UploadedImage image : taken.images()) {
            BufferedImage read = ImageIO.read(new ByteArrayInputStream(image.content()));
            assertThat(Math.max(read.getWidth(), read.getHeight()))
                    .as("il lato lungo è quello che il fornitore guarda, non di più")
                    .isLessThanOrEqualTo(2048);
            assertThat(image.contentType()).isEqualTo("image/jpeg");
            total += image.content().length;
        }
        assertThat(total).as("sei pagine, in byte, contro %d all'ingresso", 6L * phonePhoto.length)
                .isLessThan(6L * phonePhoto.length / 3);
    }

    /**
     * <b>Scan S-133.</b> Quello che il JDK non sa ricodificare partiva com'era, metadati compresi:
     * un WebP con la posizione di casa nell'EXIF arrivava al fornitore identico byte per byte, e un
     * HEIC il fornitore non lo legge nemmeno - la chiamata falliva dopo aver speso la corsia delle
     * foto. Al modello va solo quello che è stato decodificato e riscritto qui.
     */
    @Test
    @DisplayName("una foto che non si può ricodificare non parte, e l'atleta legge cosa mandare")
    void whatCannotBeReencodedIsNotSent() {
        byte[] heic = new byte[] {0, 0, 0, 24, 'f', 't', 'y', 'p', 'h', 'e', 'i', 'c'};
        byte[] webp = "RIFF\u0020\0\0\0WEBPVP8X\n\0\0\0\u0008\0\0\0EXIF".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        byte[] notReallyAJpeg = "questo non è un JPEG".getBytes(java.nio.charset.StandardCharsets.UTF_8);

        for (MockMultipartFile upload : List.of(
                new MockMultipartFile("photos", "foto.heic", "image/heic", heic),
                new MockMultipartFile("photos", "foto.webp", "image/webp", webp),
                new MockMultipartFile("photos", "foto.jpg", "image/jpeg", notReallyAJpeg))) {
            PhotoIntake.Taken taken = new PhotoIntake().from(List.of(upload), app.myono.controller.PhotoIntake.PAPER);

            assertThat(taken.refused()).as(upload.getOriginalFilename()).isTrue();
            assertThat(taken.errorKey()).isEqualTo("photo.error.notAnImage");
            assertThat(taken.images()).isEmpty();
        }
    }

    /** Un foglio stampato fotografato: fondo chiaro con grana, righe di testo scuro. */
    private static byte[] aPhotographedSheet(int width, int height) throws IOException {
        BufferedImage sheet = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Random grain = new Random(7);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int light = 215 + grain.nextInt(30);
                sheet.setRGB(x, y, new Color(light, light - 5, light - 12).getRGB());
            }
        }
        Graphics2D pen = sheet.createGraphics();
        pen.setColor(Color.DARK_GRAY);
        pen.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 60));
        for (int line = 1; line * 90 < height; line++) {
            pen.drawString("Colazione: avena 60 g, latte 200 ml, banana " + line, 120, line * 90);
        }
        pen.dispose();
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            var params = writer.getDefaultWriteParam();
            params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            params.setCompressionQuality(0.92f);
            writer.write(null, new IIOImage(sheet, null, null), params);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
