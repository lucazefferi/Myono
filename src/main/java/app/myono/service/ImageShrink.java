package app.myono.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageWriteParam;

import app.myono.dto.UploadedImage;

/**
 * Turning a photograph into a smaller JPEG, for the two places that need one.
 *
 * <p>The profile picture has always been shrunk before it is stored. The photographs sent to the
 * model were not, and that was scan S-048: Spring AI turns the whole request into a JSON string and
 * reads it back, base64 of the images included, so ten megabytes of photograph became about a
 * hundred of heap. Six ordinary phone photos in one request, which the app accepts, killed the
 * process with an OutOfMemoryError. Shrunk here first, the same six are a few megabytes.
 *
 * <p>One decoder for both, because the dangerous part is the same: a small file can declare enormous
 * dimensions, and the pixel count is checked from the header before anything is allocated.
 *
 * <p>And one rule about what leaves: <b>decoded and written again here, or not at all</b>. Writing
 * the JPEG again is what drops the EXIF block - the phone's GPS position, the device - and it is also
 * what used to drop the orientation, so a portrait photo reached the model lying on its side (scan
 * S-102): the orientation is read before the block goes, and applied to the pixels.
 *
 * <p>E poche alla volta (14/11): al più {@link #DECODERS} foto si decodificano insieme in tutto il processo, e quella che
 * non trova posto entro {@link #DECODER_WAIT_MS} non si legge ({@link Busy}). Il tetto per foto c'era già, quello del
 * processo no.
 */
public final class ImageShrink {

    /**
     * The longest edge of a photograph sent to the model.
     *
     * <p>2048 because it is the provider's own first step: an image is scaled to fit a 2048 square
     * before the model sees it. Sending more is paying in memory for pixels that are thrown away on
     * the other side; sending less would lose detail on a printed schedule.
     */
    static final int MODEL_EDGE_PX = 2048;

    /** JPEG quality for the model: small text on a photographed sheet stays sharp at 0.85. */
    private static final float MODEL_JPEG_QUALITY = 0.85f;

    /**
     * The most pixels this will decode, from the header, before allocating anything.
     *
     * <p>50 megapixels is more than any phone and far less than a crafted file claiming 60,000 by
     * 60,000 - which is a few kilobytes on disk and fourteen gigabytes of heap once decoded.
     */
    static final long MAX_DECODED_PIXELS = 50L * 1_000_000L;

    /**
     * Quante foto si decodificano insieme, in tutto il processo (14/11).
     *
     * <p>Una foto da telefono decodificata e ridisegnata costa 50-60 MB di heap e fino a due secondi di CPU (la lettura a un
     * pixel su due di {@link #subsampling}, il disegno, la JPEG). Senza un tetto, i thread virtuali non ne hanno nessuno:
     * dieci caricamenti nello stesso istante erano dieci decodifiche, 600 MB su un heap di 1536 con
     * {@code ExitOnOutOfMemoryError}, e due CPU occupate per tutti. Due, quante sono le CPU del container.
     */
    static final int DECODERS = 2;

    /**
     * Quanto aspetta una foto il suo turno, in millisecondi: una o due decodifiche davanti, non una coda. Oltre, la foto
     * non si legge e chi l'ha mandata riprova ({@link Busy}).
     */
    static final int DECODER_WAIT_MS = 2_000;

    /**
     * How many passes of a progressive JPEG are read. A camera or an editor writes about ten; every further pass redraws
     * the whole picture, and a file of 100 KB with thousands of them held a decoder for minutes (security audit, 25/12).
     */
    static final int MOST_PASSES = 12;

    /** Equo: chi aspetta da più tempo passa prima, e nessuno resta indietro per sempre. */
    private static final Semaphore DECODING = new Semaphore(DECODERS, true);

    /**
     * Il processo sta già decodificando {@link #DECODERS} foto da più di {@link #DECODER_WAIT_MS}: questa non si legge
     * adesso. Un'{@link IOException} perché è la strada che ogni chiamante già prende per «non letta»: chi non la
     * distingue rifiuta la foto, che è il lato sicuro. {@code PhotoIntake} e {@code ProfilePhotoService} la distinguono, e
     * dicono «riprova fra poco» ({@code photo.error.busy}) invece di «non è una foto».
     */
    public static final class Busy extends IOException {
        private static final long serialVersionUID = 1L;

        Busy() {
            super("image decoders busy");
        }
    }

    private ImageShrink() {
    }

    /**
     * The photograph as it will be sent to the model: a JPEG no larger than {@link #MODEL_EDGE_PX},
     * upright, without its EXIF block - or null, when it cannot be decoded and written again.
     *
     * <p>Null and not the photo as it came, which is what it used to be: a WebP or a HEIC (no reader
     * in the JDK) travelled to the provider byte for byte, GPS position included, and a HEIC the
     * provider does not read at all - the call failed after spending the athlete's photo allowance
     * (scan S-133). A header that lies about its size, or a broken file, is refused the same way.
     *
     * @throws Busy when the decoders are all taken for longer than {@link #DECODER_WAIT_MS}: not a refusal of the photo,
     *     a «try again» (14/11)
     */
    public static UploadedImage forTheModel(UploadedImage photo) throws Busy {
        try {
            byte[] smaller = toJpeg(photo.content(), MODEL_EDGE_PX, MODEL_JPEG_QUALITY);
            return smaller == null ? null : new UploadedImage("image/jpeg", smaller);
        } catch (Busy busy) {
            throw busy;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Decodes, turns upright, scales to fit {@code maxEdge}, and writes a JPEG - holding one of the {@link #DECODERS}
     * permits for the whole of it, because the heap and the CPU go to all three steps, not to the decoding alone.
     *
     * @return the encoded bytes, or null when the input is not a decodable image
     * @throws Busy when no permit came within {@link #DECODER_WAIT_MS}
     */
    static byte[] toJpeg(byte[] upload, int maxEdge, float quality) throws IOException {
        if (!acquireADecoder()) {
            throw new Busy();
        }
        try {
            return decodeAndWrite(upload, maxEdge, quality);
        } finally {
            DECODING.release();
        }
    }

    /** Waits up to {@link #DECODER_WAIT_MS} for a decoder; an interrupted wait keeps the interrupt and gets none. */
    private static boolean acquireADecoder() {
        try {
            return DECODING.tryAcquire(DECODER_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** The decoders free right now. Read by the tests: a permit never given back looks like nothing until the third photo. */
    static int freeDecoders() {
        return DECODING.availablePermits();
    }

    /**
     * Takes a decoder and holds it: for the tests that fill the decoders to see the wait. False when none came within a
     * second - a permit lost by an earlier call, which the test must report rather than wait for.
     */
    static boolean holdADecoder() throws InterruptedException {
        return DECODING.tryAcquire(1, TimeUnit.SECONDS);
    }

    /** Gives back a decoder taken by {@link #holdADecoder}. */
    static void giveBackADecoder() {
        DECODING.release();
    }

    private static byte[] decodeAndWrite(byte[] upload, int maxEdge, float quality) throws IOException {
        BufferedImage source = readBounded(upload, maxEdge);
        if (source == null) {
            return null;
        }
        // The size as the photo is seen, not as it is stored: a portrait from a phone is stored
        // landscape with an orientation of 6 or 8, and those four of the eight swap the two sides.
        int orientation = exifOrientation(upload);
        boolean sidesSwap = orientation >= 5;
        int width = sidesSwap ? source.getHeight() : source.getWidth();
        int height = sidesSwap ? source.getWidth() : source.getHeight();
        double scale = Math.min(1.0, (double) maxEdge / Math.max(width, height));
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
            canvas.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            canvas.setColor(Color.WHITE);
            canvas.fillRect(0, 0, targetWidth, targetHeight);
            // Upright first, then scaled, in one drawing: no second full-size copy of the pixels.
            AffineTransform drawing = AffineTransform.getScaleInstance(
                    (double) targetWidth / width, (double) targetHeight / height);
            drawing.concatenate(upright(orientation, source.getWidth(), source.getHeight()));
            canvas.drawImage(source, drawing, null);
        } finally {
            canvas.dispose();
        }
        return encodeJpeg(target, quality);
    }

    /**
     * Reads the header first and refuses an image whose declared dimensions are absurd.
     *
     * <p>{@code ImageIO.read} allocates width × height × 4 bytes the moment it starts, so checking
     * afterwards is checking after the damage. A few kilobytes declaring 60,000 by 60,000 is the
     * whole trick.
     *
     * <p>And it reads only every n-th pixel when the image is more than twice the size wanted: a
     * 48-megapixel photo for a 2048 edge is decoded at a quarter of the pixels ({@link #subsampling}).
     * Not further than twice, because the smooth scaling afterwards is what keeps the picture from
     * looking jagged.
     */
    private static BufferedImage readBounded(byte[] upload, int maxEdge) throws IOException {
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
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                long pixels = (long) width * height;
                if (pixels > MAX_DECODED_PIXELS) {
                    throw new IOException("image declares " + pixels + " pixels");
                }
                ImageReadParam param = reader.getDefaultReadParam();
                int step = subsampling(width, height, maxEdge);
                param.setSourceSubsampling(step, step, 0, 0);
                param.setSourceProgressivePasses(0, MOST_PASSES);
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
    }

    /**
     * What turns stored pixels into the photo as it is seen, for each of the eight EXIF orientations:
     * {@code (x, y)} of a {@code width} by {@code height} image, to where it is displayed.
     */
    static AffineTransform upright(int orientation, int width, int height) {
        return switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, width, 0);         // mirrored left to right
            case 3 -> new AffineTransform(-1, 0, 0, -1, width, height);   // upside down
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, height);        // mirrored top to bottom
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);              // transposed
            case 6 -> new AffineTransform(0, 1, -1, 0, height, 0);        // a quarter turn clockwise
            case 7 -> new AffineTransform(0, -1, -1, 0, height, width);   // transposed the other way
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, width);         // a quarter turn anticlockwise
            default -> new AffineTransform();
        };
    }

    private static final byte[] EXIF_HEADER = {'E', 'x', 'i', 'f', 0, 0};
    private static final int ORIENTATION_TAG = 0x0112;
    private static final int TIFF_SHORT = 3;

    /**
     * The EXIF orientation of a JPEG, 1 to 8: 1 when there is none, when the file is not a JPEG, or
     * when what it says cannot be read. Walks the segments before the image data and reads the first
     * directory of the Exif block; every offset is checked against the segment, because the bytes
     * are the upload's.
     */
    static int exifOrientation(byte[] jpeg) {
        if (jpeg == null || jpeg.length < 4 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) {
            return 1;
        }
        int at = 2;
        while (at + 4 <= jpeg.length && (jpeg[at] & 0xFF) == 0xFF) {
            int marker = jpeg[at + 1] & 0xFF;
            if (marker == 0xFF) {                 // a fill byte before the marker
                at++;
                continue;
            }
            if (marker == 0xDA || marker == 0xD9) {
                return 1;                         // the image data, or the end: no Exif block before it
            }
            int length = unsigned16(jpeg, at + 2, false);
            int end = Math.min(jpeg.length, at + 2 + length);
            if (length < 2) {
                return 1;
            }
            if (marker == 0xE1 && startsWith(jpeg, at + 4, end, EXIF_HEADER)) {
                return orientationIn(jpeg, at + 4 + EXIF_HEADER.length, end);
            }
            at += 2 + length;
        }
        return 1;
    }

    private static int orientationIn(byte[] bytes, int tiff, int end) {
        if (tiff + 8 > end) {
            return 1;
        }
        boolean little;
        if (bytes[tiff] == 'I' && bytes[tiff + 1] == 'I') {
            little = true;
        } else if (bytes[tiff] == 'M' && bytes[tiff + 1] == 'M') {
            little = false;
        } else {
            return 1;
        }
        long directory = tiff + unsigned32(bytes, tiff + 4, little);
        if (directory < tiff + 8 || directory + 2 > end) {
            return 1;
        }
        int entries = unsigned16(bytes, (int) directory, little);
        for (int i = 0; i < entries; i++) {
            long entry = directory + 2 + 12L * i;
            if (entry + 12 > end) {
                return 1;
            }
            int at = (int) entry;
            if (unsigned16(bytes, at, little) == ORIENTATION_TAG && unsigned16(bytes, at + 2, little) == TIFF_SHORT) {
                int value = unsigned16(bytes, at + 8, little);
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
    }

    private static boolean startsWith(byte[] bytes, int at, int end, byte[] prefix) {
        if (at + prefix.length > end) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[at + i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static int unsigned16(byte[] bytes, int at, boolean little) {
        int first = bytes[at] & 0xFF;
        int second = bytes[at + 1] & 0xFF;
        return little ? (second << 8) | first : (first << 8) | second;
    }

    private static long unsigned32(byte[] bytes, int at, boolean little) {
        long high = unsigned16(bytes, little ? at + 2 : at, little);
        long low = unsigned16(bytes, little ? at : at + 2, little);
        return (high << 16) | low;
    }

    /**
     * Every how many pixels the decoder reads, for an image of this size and the edge wanted: the
     * image read stays between the edge wanted and twice it.
     *
     * <p>Rounded up. It was a plain integer division, which is 1 for every edge up to 8191 pixels:
     * the 48-megapixel photo of a phone (8064) was decoded whole, 328 MB allocated to shrink it
     * against a heap of 1536 (scan S-140). Rounded up it is read one pixel in two each way, 118 MB,
     * as much as a 12-megapixel one - and never below the edge wanted, so nothing is lost.
     */
    static int subsampling(int width, int height, int maxEdge) {
        return Math.max(1, Math.ceilDiv(Math.max(width, height), 2 * maxEdge));
    }

    /** Writes a JPEG at the quality given, rather than the writer's default of "as large as it likes". */
    private static byte[] encodeJpeg(BufferedImage image, float quality) throws IOException {
        var writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new IOException("no JPEG writer available");
        }
        var writer = writers.next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            var params = writer.getDefaultWriteParam();
            params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            params.setCompressionQuality(quality);
            writer.write(null, new IIOImage(image, null, null), params);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
