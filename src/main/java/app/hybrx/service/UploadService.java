package app.hybrx.service;

import app.hybrx.dto.UploadResult;
import app.hybrx.dto.UploadedFile;
import app.hybrx.repository.ImportJobRepository;
import app.hybrx.util.IdGenerator;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Accepts uploaded files and puts them on the durable FIT queue (RF-04, RF-05).
 *
 * <p>Each file is independent. There is deliberately no transaction around the whole batch: one
 * database failure must not roll back queue rows already created for other files while their bytes
 * remain on disk. Each insert owns its own short repository transaction instead.
 */
@Service
public class UploadService {

    private static final Logger log = LoggerFactory.getLogger(UploadService.class);

    private final ImportJobRepository jobs;
    private final FitFileValidator validator;
    private final FitFileStorage storage;
    private final IdGenerator idGenerator;

    /**
     * Files one athlete may queue in a rolling day.
     *
     * <p>The hourly limit of the upload page bounded the requests, not the disk: ten requests of
     * twenty files an hour were enough to fill the database volume (scan S-088). With at most
     * {@link TelemetryIntake#MOST_SAMPLES_KEPT} readings kept per file, sixty files are some tens of
     * megabytes on the worst day of the worst athlete - and a year of history imported in a week.
     */
    static final int FILES_PER_DAY = 60;

    public UploadService(
            ImportJobRepository jobs, FitFileValidator validator, FitFileStorage storage, IdGenerator idGenerator) {
        this.jobs = jobs;
        this.validator = validator;
        this.storage = storage;
        this.idGenerator = idGenerator;
    }

    /** Queues each uploaded file independently and returns results in request order. */
    public List<UploadResult> queue(UUID userId, List<UploadedFile> files) {
        List<UploadResult> results = new ArrayList<>(files.size());
        for (UploadedFile file : files) {
            results.add(queueOne(userId, file, null));
        }
        return results;
    }

    /**
     * Un file per un allenamento scelto, dal «+» della sua riga (13/10): si unira' a lui quando sara' letto
     * ({@code FitImportService}). Chi chiama ha gia' controllato che l'allenamento sia dell'atleta.
     */
    public UploadResult queueOnto(UUID userId, UploadedFile file, UUID activityId) {
        return queueOne(userId, file, activityId);
    }

    /**
     * The answer for a file that was too large to read at all.
     *
     * <p>The controller asks this before copying the part into the heap, from the size the request
     * declared: the validator's own size check comes after {@code getBytes()}, which is the copy
     * the limit exists to prevent (scan S-014). Same message as a file the validator refuses.
     */
    public UploadResult tooLarge(String filename) {
        return UploadResult.rejected(sanitizeForDisplay(filename), FitFileValidator.Rejection.TOO_LARGE);
    }

    /** The largest file worth reading, for the controller's check before the copy. */
    public static long maxFileBytes() {
        return FitFileValidator.MAX_SIZE;
    }

    private UploadResult queueOne(UUID userId, UploadedFile file, UUID onto) {
        String originalName = sanitizeForDisplay(file.filename());
        byte[] content = file.content();

        FitFileValidator.Rejection rejection = validator.validate(file.filename(), content);
        if (rejection != null) {
            log.info("Rejected upload from user {}: {}", userId, rejection);
            return UploadResult.rejected(originalName, rejection);
        }

        String hash = storage.sha256(content);
        // A failed attempt at the same file, or one whose workout was deleted, does not make this
        // one a duplicate (S-005, and round 3 C-3).
        jobs.forgetWhatKeptNothing(userId, hash);
        if (jobs.existsByUserIdAndFileSha256(userId, hash)) {
            // Fast path only. Correctness still comes from the unique constraint in the atomic
            // insert below because another request can race after this check.
            return UploadResult.duplicate(originalName);
        }
        // After the duplicate, which costs nothing and says something truer; before the file is
        // stored. Counted in the database, so it holds across restarts (scan S-088).
        if (jobs.countByUserIdAndCreatedAtAfter(userId, Instant.now().minus(Duration.ofDays(1)))
                >= FILES_PER_DAY) {
            log.info("Upload from user {} refused: the daily limit of files is reached", userId);
            return UploadResult.overTheDailyLimit(originalName);
        }

        UUID jobId = idGenerator.newId();
        String storedPath = storage.store(userId, jobId, content);

        final int inserted;
        try {
            inserted = jobs.insertPendingIfAbsent(
                    jobId, userId, originalName, storedPath, hash, Instant.now(), onto);
        } catch (RuntimeException databaseFailure) {
            // Filesystem and PostgreSQL cannot share one transaction. Compensate the file write so
            // a failed DB insert does not leave unreferenced health data on disk. Preserve the DB
            // exception as the primary failure if cleanup itself also fails.
            try {
                storage.delete(storedPath);
            } catch (RuntimeException cleanupFailure) {
                databaseFailure.addSuppressed(cleanupFailure);
                log.error("Could not clean stored FIT file {} after database failure", storedPath, cleanupFailure);
            }
            throw databaseFailure;
        }

        if (inserted == 0) {
            // A concurrent request with the same (user, hash) won the unique constraint. Each upload
            // has its own server-generated path, so deleting this path cannot touch the winner.
            storage.delete(storedPath);
            return UploadResult.duplicate(originalName);
        }

        return UploadResult.queued(originalName);
    }

    /** Strips directory separators and control characters from the display-only filename. */
    private String sanitizeForDisplay(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return "unnamed.fit";
        }
        String cleaned = rawName.replaceAll("[\\p{Cntrl}/\\\\]", "_").trim();
        return cleaned.length() > 255 ? cleaned.substring(0, 255) : cleaned;
    }
}
