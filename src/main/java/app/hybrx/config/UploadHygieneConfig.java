package app.hybrx.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;

/**
 * Two runtime defaults that put every uploaded photograph on the disk, switched off.
 *
 * <p>The rule of the house is that photographs are read and thrown away - meals, bodies, referti
 * never reach storage - and the privacy notice says the same. Two defaults nobody had turned off
 * made that true of the database and false of the filesystem. Security audit of September 2026,
 * M-6.
 *
 * <p><b>Tomcat spools every multipart file to disk</b> before the controller runs: Boot's default
 * for {@code file-size-threshold} is zero bytes, so nothing is held in memory and
 * {@code upload.getBytes()} re-reads a file already written under {@code java.io.tmpdir}. The
 * two-pass intake written to avoid allocating heap before judging the size was preceded by a write
 * to the filesystem nobody had configured. The fix is not to raise the threshold - that would commit
 * heap before the checks, exactly what the two passes exist to avoid - but to point
 * {@code spring.servlet.multipart.location} at a tmpfs, which the Dockerfile does through
 * {@code UPLOAD_TMP_DIR}. That directory has to exist before the first request or Tomcat refuses
 * the upload, and a tmpfs is empty at every start, so it is created here.
 *
 * <p><b>ImageIO caches to disk</b> when reading an image stream: with the cache on, the default,
 * {@code createImageInputStream} copies the whole stream into a temporary file - the original from
 * the phone, EXIF block intact, GPS coordinates of the kitchen included. The re-encoded 256-pixel
 * profile picture that strips them arrives only afterwards. Both windows are closed by the
 * {@code close()} that follows, except when the process dies first - and with
 * {@code ExitOnOutOfMemoryError} that is not hypothetical.
 */
@Configuration
public class UploadHygieneConfig {

    private static final Logger log = LoggerFactory.getLogger(UploadHygieneConfig.class);

    private final String multipartLocation;

    public UploadHygieneConfig(
            @Value("${spring.servlet.multipart.location:}") String multipartLocation) {
        this.multipartLocation = multipartLocation;
    }

    @PostConstruct
    void switchOffTheDiskDefaults() {
        keepImageIoInMemory();
        ensureUploadDirectoryExists(multipartLocation);
    }

    /** ImageIO decodes from memory: no temporary copy of the original anywhere on disk. */
    static void keepImageIoInMemory() {
        ImageIO.setUseCache(false);
    }

    /**
     * Creates the multipart spool directory when one is configured and missing.
     *
     * <p>Fails loudly rather than falling back to {@code java.io.tmpdir}: an operator who pointed
     * uploads at a tmpfs meant it, and quietly using the disk instead would be the defect this
     * class exists to end, with nothing in the log to say so.
     */
    static void ensureUploadDirectoryExists(String location) {
        if (location == null || location.isBlank()) {
            return;
        }
        Path directory = Path.of(location);
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException(
                    "Cannot create the multipart upload directory " + directory, e);
        }
        log.info("Multipart uploads spool to {}", directory.toAbsolutePath());
    }
}
