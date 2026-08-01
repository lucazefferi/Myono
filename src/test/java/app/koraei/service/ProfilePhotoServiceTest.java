package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import app.koraei.repository.ProfilePhotoRepository;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The only photograph this application keeps.
 *
 * <p>Everything else is scan-and-discard, so this one carries obligations the others do not. It has
 * to come out small, because it is drawn the size of a coin and there is no reason to store a
 * twelve-megapixel file for that. It has to be re-encoded rather than kept as uploaded, which is
 * what strips the EXIF block — the GPS coordinates of somebody's kitchen have no business in the
 * database along with their face. And the decode has to be bounded, because a few kilobytes can
 * declare enormous dimensions and a decoder that believes them allocates the memory for it.
 */
class ProfilePhotoServiceTest {

    private final UUID athlete = UUID.randomUUID();
    private ProfilePhotoRepository photos;
    private ProfilePhotoService service;

    @BeforeEach
    void setUp() {
        photos = mock(ProfilePhotoRepository.class);
        service = new ProfilePhotoService(photos);
    }

    /** A real image, made here so nothing depends on a fixture file. */
    private static byte[] image(int width, int height, String format) throws IOException {
        BufferedImage picture = new BufferedImage(width, height,
                "png".equals(format) ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D canvas = picture.createGraphics();
        canvas.setColor(Color.MAGENTA);
        canvas.fillRect(0, 0, width, height);
        canvas.dispose();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(picture, format, out);
        return out.toByteArray();
    }

    private byte[] storedFrom(byte[] upload, String type) {
        assertThat(service.replace(athlete, type, upload)).isNull();
        ArgumentCaptor<byte[]> stored = ArgumentCaptor.forClass(byte[].class);
        verify(photos).replace(eq(athlete), eq(ProfilePhotoService.STORED_TYPE), stored.capture());
        return stored.getValue();
    }

    @Test
    @DisplayName("a large photograph is stored small, as a JPEG")
    void shrinksWhatIsUploaded() throws IOException {
        byte[] big = image(2400, 1800, "jpeg");

        byte[] stored = storedFrom(big, "image/jpeg");
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(stored));

        assertThat(Math.max(decoded.getWidth(), decoded.getHeight()))
                .isEqualTo(ProfilePhotoService.MAX_EDGE_PX);
        // The aspect ratio survives: 4:3 in, 4:3 out, so nobody comes out stretched.
        assertThat(decoded.getWidth()).isEqualTo(256);
        assertThat(decoded.getHeight()).isEqualTo(192);
        // "Not high quality" in bytes: a coin-sized avatar has no business being 100 kB.
        assertThat(stored.length).isLessThan(40_000);
    }

    @Test
    @DisplayName("a small picture is not enlarged")
    void doesNotUpscale() throws IOException {
        BufferedImage decoded = ImageIO.read(
                new ByteArrayInputStream(storedFrom(image(64, 64, "jpeg"), "image/jpeg")));

        assertThat(decoded.getWidth()).isEqualTo(64);
        assertThat(decoded.getHeight()).isEqualTo(64);
    }

    /**
     * A PNG with transparency becomes a JPEG, which has no alpha. Without a white fill first the
     * transparent parts come out black, which is how an avatar with a cut-out background turns
     * into a silhouette.
     */
    @Test
    @DisplayName("a transparent PNG does not come out black")
    void flattensTransparencyOntoWhite() throws IOException {
        BufferedImage transparent = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(transparent, "png", out);

        BufferedImage decoded = ImageIO.read(
                new ByteArrayInputStream(storedFrom(out.toByteArray(), "image/png")));

        Color corner = new Color(decoded.getRGB(0, 0));
        assertThat(corner.getRed()).isGreaterThan(200);
        assertThat(corner.getGreen()).isGreaterThan(200);
        assertThat(corner.getBlue()).isGreaterThan(200);
    }

    /**
     * The declared type is a claim by the client, and the decode is the real check. A PDF renamed
     * to look like a JPEG has to be refused, and nothing may be stored.
     */
    @Test
    @DisplayName("a file that is not an image is refused however it is labelled")
    void refusesWhatIsNotAnImage() {
        byte[] notAnImage = "%PDF-1.4 this is not a photograph".getBytes();

        assertThat(service.replace(athlete, "image/jpeg", notAnImage))
                .isEqualTo("photo.error.notAnImage");
        verify(photos, never()).replace(any(), any(), any());
    }

    @Test
    @DisplayName("an unacceptable declared type is refused before the decoder runs")
    void refusesAnUnacceptableType() throws IOException {
        assertThat(service.replace(athlete, "application/pdf", image(64, 64, "jpeg")))
                .isEqualTo("photo.error.notAnImage");
        assertThat(service.replace(athlete, null, image(64, 64, "jpeg")))
                .isEqualTo("photo.error.notAnImage");
        verify(photos, never()).replace(any(), any(), any());
    }

    @Test
    @DisplayName("nothing, and too much, are both refused")
    void refusesEmptyAndOversized() {
        assertThat(service.replace(athlete, "image/jpeg", new byte[0]))
                .isEqualTo("photo.error.missing");
        assertThat(service.replace(athlete, "image/jpeg", null))
                .isEqualTo("photo.error.missing");
        assertThat(service.replace(athlete, "image/jpeg",
                new byte[(int) AiPhotoRules.MAX_IMAGE_BYTES + 1]))
                .isEqualTo("photo.error.tooLarge");

        verify(photos, never()).replace(any(), any(), any());
    }

    /**
     * Re-encoding is what removes the metadata, and this is the property that makes it worth doing
     * rather than storing the original: an EXIF block with GPS coordinates does not survive.
     */
    @Test
    @DisplayName("what comes out carries none of what went in besides the pixels")
    void doesNotKeepMetadata() throws IOException {
        // A JPEG with a recognisable string in a comment segment, standing in for an EXIF block.
        byte[] original = image(300, 300, "jpeg");
        byte[] tagged = new byte[original.length + 20];
        System.arraycopy(original, 0, tagged, 0, 2);            // SOI
        System.arraycopy("SECRETLOCATION".getBytes(), 0, tagged, 2, 14);
        System.arraycopy(original, 2, tagged, 16, original.length - 2);

        // The tagged file may or may not decode; what must never happen is the marker being stored.
        service.replace(athlete, "image/jpeg", tagged);
        ArgumentCaptor<byte[]> stored = ArgumentCaptor.forClass(byte[].class);
        try {
            verify(photos).replace(any(), any(), stored.capture());
        } catch (AssertionError refusedInstead) {
            return; // refused outright, which is also fine
        }
        assertThat(new String(stored.getValue())).doesNotContain("SECRETLOCATION");
    }

    @Test
    @DisplayName("removing it asks the table to remove it, and nothing else")
    void removesThePicture() {
        service.remove(athlete);

        verify(photos).delete(athlete);
    }
}
