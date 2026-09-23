package app.hybrx.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageWriteParam;

import app.hybrx.dto.UploadedImage;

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

    private ImageShrink() {
    }

    /**
     * The photograph as it will be sent to the model: a JPEG no larger than {@link #MODEL_EDGE_PX}.
     *
     * <p>What the decoder cannot read goes as it came (HEIC and WebP have no reader in the JDK):
     * it is still bounded by the per-image ceiling, and refusing it here would refuse a photo the
     * provider reads fine. Re-encoding also drops the EXIF block, so the phone's GPS position does
     * not travel to the provider with the picture.
     */
    public static UploadedImage forTheModel(UploadedImage photo) {
        try {
            byte[] smaller = toJpeg(photo.content(), MODEL_EDGE_PX, MODEL_JPEG_QUALITY);
            return smaller == null ? photo : new UploadedImage("image/jpeg", smaller);
        } catch (IOException | RuntimeException e) {
            // A header that lies or a broken file: the rules downstream decide, as before.
            return photo;
        }
    }

    /**
     * Decodes, scales to fit {@code maxEdge}, and writes a JPEG.
     *
     * @return the encoded bytes, or null when the input is not a decodable image
     */
    static byte[] toJpeg(byte[] upload, int maxEdge, float quality) throws IOException {
        BufferedImage source = readBounded(upload, maxEdge);
        if (source == null) {
            return null;
        }
        int width = source.getWidth();
        int height = source.getHeight();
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
            canvas.drawImage(source, 0, 0, targetWidth, targetHeight, null);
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
     * 48-megapixel photo for a 2048 edge is decoded at a quarter of the memory. Not further than
     * twice, because the smooth scaling afterwards is what keeps the picture from looking jagged.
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
                int step = Math.max(1, Math.max(width, height) / (2 * maxEdge));
                param.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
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
