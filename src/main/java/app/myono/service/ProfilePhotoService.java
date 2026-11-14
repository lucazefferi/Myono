package app.myono.service;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import app.myono.dto.ProfilePhoto;
import app.myono.dto.UploadedImage;
import app.myono.repository.ProfilePhotoRepository;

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
 * the image is materialised - in {@link ImageShrink}, which the photographs sent to the model share.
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
        String rejection = AiPhotoRules.reject(new UploadedImage(contentType, upload));
        if (rejection != null) {
            return rejection;
        }

        byte[] stored;
        try {
            stored = ImageShrink.toJpeg(upload, MAX_EDGE_PX, JPEG_QUALITY);
        } catch (ImageShrink.Busy busy) {
            // Le decodifiche del processo sono tutte prese (14/11): la foto non è sbagliata, si riprova fra poco.
            return "photo.error.busy";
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
}
