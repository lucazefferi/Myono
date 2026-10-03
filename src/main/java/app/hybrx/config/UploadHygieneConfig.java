package app.hybrx.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import javax.imageio.ImageIO;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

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
 *
 * <p><b>And it says, at start-up, what the spool is sitting on</b> (scan S-117). Pointing it at
 * {@code /dev/shm} is a promise about memory only if that is a tmpfs, and big enough for the largest
 * request; neither was checked, and an empty {@code UPLOAD_TMP_DIR} returned in silence. The answer
 * used to need a shell on the running container ({@code df -h /dev/shm}); now it is one line of the
 * deploy log. Said, not enforced: a start refused over it would hold back every deploy, fixes
 * included, over a spool that works.
 *
 * <p><b>One request, not two</b> (scan S-241). The line compared the space with two of the largest
 * requests, and in production it read "61 MB free: two uploads of the largest size (64 MB) fill it"
 * - when not even one fitted. A spool that holds one is what the limit has to promise; two at the
 * same moment that fill it are refused with a 413 by {@code GlobalMvcExceptionHandler}, not a 500.
 */
@Configuration
public class UploadHygieneConfig {

    private static final Logger log = LoggerFactory.getLogger(UploadHygieneConfig.class);

    /** File systems that live in memory. */
    private static final Set<String> MEMORY = Set.of("tmpfs", "ramfs");

    /** What the spool sits on, as the start-up log says it. */
    enum Spool { NOT_CONFIGURED, DISK, TOO_SMALL, MEMORY, UNKNOWN }

    /** How the file system under the spool is read: {@link Files#getFileStore}, or a stand-in. */
    interface StoreReader {
        FileStore read(Path directory) throws IOException;
    }

    private final String multipartLocation;
    private final DataSize largestRequest;

    public UploadHygieneConfig(
            @Value("${spring.servlet.multipart.location:}") String multipartLocation,
            @Value("${spring.servlet.multipart.max-request-size:48MB}") String largestRequest) {
        this.multipartLocation = multipartLocation;
        this.largestRequest = DataSize.parse(largestRequest);
    }

    @PostConstruct
    void switchOffTheDiskDefaults() {
        keepImageIoInMemory();
        ensureUploadDirectoryExists(multipartLocation, largestRequest.toBytes());
    }

    /** ImageIO decodes from memory: no temporary copy of the original anywhere on disk. */
    static void keepImageIoInMemory() {
        ImageIO.setUseCache(false);
    }

    /**
     * Creates the multipart spool directory when one is configured and missing, and says what it
     * sits on.
     *
     * <p>Fails loudly rather than falling back to {@code java.io.tmpdir}: an operator who pointed
     * uploads at a tmpfs meant it, and quietly using the disk instead would be the defect this
     * class exists to end, with nothing in the log to say so. The measurement after it is the
     * opposite: said, not enforced - a file system that cannot say what it is gets a warning, and
     * the start goes on (scan, giro 3, S-185: it shared the directory's {@code try}, and an
     * {@code IOException} from {@code getFileStore} stopped the start).
     */
    static Spool ensureUploadDirectoryExists(String location, long largestRequest) {
        return ensureUploadDirectoryExists(location, largestRequest, Files::getFileStore);
    }

    static Spool ensureUploadDirectoryExists(String location, long largestRequest, StoreReader stores) {
        if (location == null || location.isBlank()) {
            log.warn("Multipart uploads spool to the system temp directory, which is the disk: "
                    + "UPLOAD_TMP_DIR is empty (scan S-117)");
            return Spool.NOT_CONFIGURED;
        }
        Path directory = Path.of(location).toAbsolutePath();
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException(
                    "Cannot create the multipart upload directory " + directory, e);
        }
        FileStore store;
        long free;
        try {
            store = stores.read(directory);
            free = store.getUsableSpace();
        } catch (IOException e) {
            log.warn("Multipart uploads spool to {}, and what it sits on cannot be read ({}): check "
                    + "it is a tmpfs by hand (scan S-117)", directory, e.getClass().getSimpleName());
            return Spool.UNKNOWN;
        }
        Spool spool = judge(store.type(), free, largestRequest);
        long freeMb = free / (1024 * 1024);
        switch (spool) {
            case DISK -> log.error("Multipart uploads spool to {} on {}, which is not memory: every "
                    + "photograph is written to disk before it is read. Point UPLOAD_TMP_DIR at a tmpfs "
                    + "(scan S-117)", directory, store.type());
            case TOO_SMALL -> log.warn("Multipart uploads spool to {} ({}), which has {} MB free: one "
                    + "upload of the largest size ({} MB) does not fit, and a full spool refuses the "
                    + "upload. Give the container more shared memory or lower "
                    + "spring.servlet.multipart.max-request-size (scan S-117, S-241)",
                    directory, store.type(), freeMb, largestRequest / (1024 * 1024));
            default -> log.info("Multipart uploads spool to {} ({}, {} MB free)", directory,
                    store.type(), freeMb);
        }
        return spool;
    }

    /** Memory, and room for the largest request (one: two at once that fill it are a 413, S-241). */
    static Spool judge(String fileSystem, long freeBytes, long largestRequest) {
        if (!MEMORY.contains(fileSystem)) {
            return Spool.DISK;
        }
        return freeBytes < largestRequest ? Spool.TOO_SMALL : Spool.MEMORY;
    }
}
