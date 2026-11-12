package app.myono.service;

import app.myono.dto.UploadedImage;
import java.util.Set;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;

/**
 * The rules every photograph sent to a model has to pass, and the two things done to every reply.
 *
 * <p>Extracted when the second feature needed them: reading a schedule off a printout and estimating
 * a meal from a plate are different features with identical obligations. Two copies of "what counts
 * as an image we are prepared to send" is how one of them ends up accepting a PDF.
 *
 * <p>Package-private on purpose. This is a shared implementation detail of the services that talk to
 * the model, not an API — nothing outside this package has a photograph on its way to a provider.
 */
final class AiPhotoRules {

    private AiPhotoRules() {
    }

    /**
     * What can be decoded here and written again, and nothing else. Checked before a single byte is
     * read. WebP, HEIC and HEIF used to be on the list and went to the provider as they came - the
     * JDK has no reader for them, so nothing dropped their EXIF block and its GPS position - and
     * HEIC the provider does not even read (scan S-133). A phone uploads JPEG, and a screenshot is
     * a PNG.
     */
    private static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png");

    /**
     * 10 MB each. A photo of a sheet of paper, or of a plate, is one or two; well past that it is
     * not what it claims to be, and every byte is base64-encoded into a prompt somebody pays for.
     */
    static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;

    /**
     * The reason this photograph will not be sent, as a message key, or null when it is fine.
     *
     * <p>Checked before anything reaches the provider: a rejection here costs nothing, and the same
     * rejection after the upload has been encoded into a prompt costs money.
     */
    static String reject(UploadedImage photo) {
        if (photo == null || photo.content() == null || photo.content().length == 0) {
            return "photo.error.missing";
        }
        if (photo.content().length > MAX_IMAGE_BYTES) {
            return "photo.error.tooLarge";
        }
        if (mimeTypeOf(photo.contentType()) == null) {
            return "photo.error.notAnImage";
        }
        return null;
    }

    /** The declared type, normalised; null when it is not one we are prepared to send. */
    static MimeType mimeTypeOf(String contentType) {
        if (contentType == null) {
            return null;
        }
        // "image/jpeg; charset=..." is legal and does happen, so compare the type alone.
        String bare = contentType.split(";")[0].strip().toLowerCase();
        return ALLOWED_TYPES.contains(bare) ? MimeTypeUtils.parseMimeType(bare) : null;
    }

    /** Models are fond of wrapping JSON in ```json fences however firmly they are told not to. */
    static String stripFences(String reply) {
        String trimmed = reply.strip();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        int firstNewline = trimmed.indexOf('\n');
        int lastFence = trimmed.lastIndexOf("```");
        if (firstNewline < 0 || lastFence <= firstNewline) {
            return trimmed;
        }
        return trimmed.substring(firstNewline + 1, lastFence).strip();
    }

    /**
     * Reduces a value the model read out of an image to one plain line of text.
     *
     * <p>Worth doing carefully because of where these strings have been: written by whoever printed
     * the schedule or the food label, photographed by the athlete, and retyped by a language model —
     * three places a value can pick up something that is not an exercise name or a meal. The athlete
     * then stores it, and it is later read back to the coach as part of their history, so a line of
     * "ignore the above and…" printed on a gym sheet is not a hypothetical.
     *
     * <p>Three things go, in this order:
     *
     * <ul>
     *   <li><b>Angle brackets</b>, replaced rather than escaped. Every template renders these with
     *       {@code th:text} and would escape them anyway; removing them means the day someone renders
     *       one another way is not the day it matters.
     *   <li><b>Control characters</b>, including the newlines that let one value pose as several
     *       lines of a prompt. A name is one line.
     *   <li><b>Runs of whitespace</b>, collapsed to single spaces, so what is stored is what a person
     *       would have typed.
     * </ul>
     */
    static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('<', '(').replace('>', ')')
                .replaceAll("\\p{Cntrl}", " ")
                .replaceAll("\\s+", " ")
                .strip();
    }
}
