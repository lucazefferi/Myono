package app.koraei.service;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import app.koraei.dto.ProfilePhoto;
import app.koraei.dto.SchedulePhoto;
import app.koraei.repository.ProfilePhotoRepository;

/**
 * The athlete's profile picture: taken in at any size, kept at one small one.
 *
 * <p>Every other image in this application is read once and thrown away. This one is stored, which
 * is a different set of obligations, and three decisions carry them.
 *
 * <p><b>It is re-encoded, never stored as uploaded.</b> A phone photograph is three to twelve
 * megapixels and several megabytes, for something drawn at 40 pixels in a corner. Decoding it here
 * and writing out a small JPEG makes the stored object about 15 kB — and re-encoding is also what
 * removes the EXIF block, so the GPS coordinates of the athlete's kitchen do not travel into the
 * database along with their face. That is a privacy property, not a size optimisation.
 *
 * <p><b>The decode is the type check.</b> A declared content type is a claim by the client; a file
 * that {@link ImageIO} cannot turn into pixels is not an image whatever it says on the envelope, and
 * it is refused before anything is stored. Nothing that comes back out was not produced by this
 * class, which is what makes serving it safe.
 *
 * <p><b>There is a hard ceiling on what is decoded.</b> A small file can declare enormous
 * dimensions, and a decoder that believes it allocates the memory for them — the classic decompression
 * bomb. The bytes are bounded before the read, and the pixel count is checked from the header before
 * the image is materialised.
 */
@Service
public class ProfilePhotoService {

    private static final Logger log = LoggerFactory.getLogger(ProfilePhotoService.class);

    /**
     * The longest edge of the stored image, in pixels.
     *
     * <p>Deliberately small. It is drawn at 40 pixels in the top bar and at 96 in the profile, so
     * 256 covers a high-density screen twice over and anything beyond it is bytes nobody sees. The
     * athlete asked for it not to be high quality; this is what that means in practice.
     */
    static final int MAX_EDGE_PX = 256;

    /** JPEG quality of the stored image. 0.75 is where the artefacts stop being visible at this size. */
    private static final float JPEG_QUALITY = 0.75f;

    /**
     * The most pixels this will decode, from the header, before allocating anything.
     *
     * <p>50 megapixels is more than any phone and far less than a crafted file claiming 60,000 by
     * 60,000 — which is a few kilobytes on disk and fourteen gigabytes of heap once decoded.
     */
    private static final long MAX_DECODED_PIXELS = 50L * 1_000_000L;

    /** Everything stored is a JPEG, whatever arrived. */
    public static final String STORED_TYPE = "image/jpeg";

    private final ProfilePhotoRepository photos;

    public ProfilePhotoService(ProfilePhotoRepository photos) {
        this.photos = photos;
    }

    /**
     * Stores a new picture, replacing whatever was there.
     *
     * @param contentType the type the browser declared; checked, but not trusted on its own
     * @param upload      the bytes as they arrived
     * @return null when it was stored, or a message key explaining the refusal
     */
    public String replace(UUID userId, String contentType, byte[] upload) {
        // The same gate every other upload passes: present, under 10 MB, and a type a phone camera
        // actually produces. Written once in AiPhotoRules rather than copied here - two definitions
        // of "an image we will accept" is how one of them ends up accepting a PDF.
        String rejection = AiPhotoRules.reject(new SchedulePhoto(contentType, upload));
        if (rejection != null) {
            return rejection;
        }

        byte[] stored;
        try {
            stored = shrinkToJpeg(upload);
        } catch (IOException | RuntimeException e) {
            // Anything the decoder refuses, for any reason, is simply not an image we can keep.
            // The exception text is logged and never shown: it names library internals.
            log.info("Profile photo refused for user {}: {}", userId, e.toString());
            return "photo.error.notAnImage";
        }
        if (stored == null) {
            return "photo.error.notAnImage";
        }

        photos.replace(userId, STORED_TYPE, stored);
        log.info("Profile photo stored for user {} ({} bytes)", userId, stored.length);
        return null;
    }

    /** The stored picture, or empty. Scoped by user id: there is no route to anybody else's. */
    public Optional<ProfilePhoto> find(UUID userId) {
        return photos.find(userId);
    }

    public boolean hasPhoto(UUID userId) {
        return photos.exists(userId);
    }

    /** Removes it at the athlete's request. Deleting the account removes it too, via the schema. */
    public void remove(UUID userId) {
        if (photos.delete(userId)) {
            log.info("Profile photo removed for user {}", userId);
        }
    }

    /**
     * Decodes, scales to fit {@link #MAX_EDGE_PX}, and writes a JPEG.
     *
     * @return the encoded bytes, or null when the input is not a decodable image
     */
    private static byte[] shrinkToJpeg(byte[] upload) throws IOException {
        BufferedImage source = readBounded(upload);
        if (source == null) {
            return null;
        }

        int width = source.getWidth();
        int height = source.getHeight();
        double scale = Math.min(1.0, (double) MAX_EDGE_PX / Math.max(width, height));
        int targetWidth = Math.max(1, (int) Math.round(width * scale));
        int targetHeight = Math.max(1, (int) Math.round(height * scale));

        // TYPE_INT_RGB, not ARGB: the output is a JPEG, which has no alpha channel, and drawing a
        // transparent PNG straight into it turns the transparent parts black. Filling white first
        // is what makes a logo with a cut-out background look like it did before the upload.
        BufferedImage target = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D canvas = target.createGraphics();
        try {
            canvas.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            canvas.setRenderingHint(RenderingHints.KEY_RENDERING,
                    RenderingHints.VALUE_RENDER_QUALITY);
            canvas.setColor(java.awt.Color.WHITE);
            canvas.fillRect(0, 0, targetWidth, targetHeight);
            canvas.drawImage(source, 0, 0, targetWidth, targetHeight, null);
        } finally {
            canvas.dispose();
        }

        return encodeJpeg(target);
    }

    /**
     * Reads the header first and refuses an image whose declared dimensions are absurd.
     *
     * <p>{@code ImageIO.read} allocates width × height × 4 bytes the moment it starts, so checking
     * afterwards is checking after the damage. A few kilobytes declaring 60,000 by 60,000 is the
     * whole trick.
     */
    private static BufferedImage readBounded(byte[] upload) throws IOException {
        try (var stream = ImageIO.createImageInputStream(new ByteArrayInputStream(upload))) {
            if (stream == null) {
                return null;
            }
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                return null;
            }
            var reader = readers.next();
            try {
                reader.setInput(stream);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > MAX_DECODED_PIXELS) {
                    throw new IOException("image declares " + pixels + " pixels");
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }

    /** Writes a JPEG at {@link #JPEG_QUALITY}, rather than the writer's default of "as large as it likes". */
    private static byte[] encodeJpeg(BufferedImage image) throws IOException {
        var writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new IOException("no JPEG writer available");
        }
        var writer = writers.next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            var params = writer.getDefaultWriteParam();
            params.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
            params.setCompressionQuality(JPEG_QUALITY);
            writer.write(null, new javax.imageio.IIOImage(image, null, null), params);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
