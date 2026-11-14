package app.myono.service;

import app.myono.dto.UploadResult;
import app.myono.dto.UploadedFile;
import app.myono.model.ImportJob;
import app.myono.repository.ImportJobRepository;
import app.myono.util.IdGenerator;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Accepts uploaded files and puts them on the durable FIT queue (RF-04, RF-05).
 *
 * <p>Each file is independent. There is deliberately no transaction around the whole batch: one
 * database failure must not roll back queue rows already created for other files while their bytes
 * remain on disk. Each file owns its own short transaction instead, which holds the athlete's upload
 * lock from the counts to the insert ({@link #queueHeld}).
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

    /**
     * File di un atleta che aspettano di essere letti, al più (14/11): due richieste piene da
     * {@code ImportController.MAX_FILES_PER_REQUEST}, cioè chi carica un anno di storia in due volte senza aspettare.
     * {@code TheUploadQueueHasAPlacePerAthleteTest} tiene legati i due numeri.
     */
    static final int MOST_PENDING = 40;

    private final TransactionTemplate transactions;
    private final DiskSpace disk;

    public UploadService(ImportJobRepository jobs, FitFileValidator validator, FitFileStorage storage,
            IdGenerator idGenerator, TransactionTemplate transactions, DiskSpace disk) {
        this.jobs = jobs;
        this.validator = validator;
        this.storage = storage;
        this.idGenerator = idGenerator;
        this.transactions = transactions;
        this.disk = disk;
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

        // Il volume del database quasi pieno (S-008): un .FIT sono migliaia di campioni, e il disco li deve tenere.
        if (disk.almostFull()) {
            return UploadResult.storageFull(originalName);
        }

        String hash = storage.sha256(content);
        String[] stored = new String[1];
        try {
            return transactions.execute(status -> queueHeld(userId, originalName, content, hash, onto, stored));
        } catch (RuntimeException databaseFailure) {
            // Filesystem and PostgreSQL cannot share one transaction. Compensate the file write so
            // a failed DB insert - or a commit that did not happen - does not leave unreferenced health
            // data on disk. Preserve the DB exception as the primary failure if cleanup itself also fails.
            if (stored[0] != null) {
                try {
                    storage.delete(stored[0]);
                } catch (RuntimeException cleanupFailure) {
                    databaseFailure.addSuppressed(cleanupFailure);
                    log.error("Could not clean stored FIT file {} after database failure", stored[0], cleanupFailure);
                }
            }
            throw databaseFailure;
        }
    }

    /**
     * I conti e l'inserimento di un file, sotto il lucchetto dei caricamenti dell'atleta (14/11).
     *
     * <p>Senza lucchetto, due richieste insieme dello stesso atleta leggevano lo stesso conto e scrivevano tutte e due
     * oltre il tetto: con dieci schede aperte, dieci volte. Il lucchetto vale fino al commit, che è anche il momento in
     * cui la riga nuova comincia a contare; un atleta aspetta solo i propri caricamenti, mai quelli degli altri.
     *
     * @param stored dove si scrive il percorso del file salvato, per toglierlo se la transazione non va a buon fine
     */
    private UploadResult queueHeld(UUID userId, String originalName, byte[] content, String hash, UUID onto,
            String[] stored) {
        jobs.lockUploadsOf("import-jobs:" + userId);
        // Il conto del giorno PRIMA di dimenticare un tentativo fallito, e al tetto il rifiuto prima anche lui (14/11):
        // contato dopo, ricaricare un file fallito toglieva la sua riga dal conto, e al sessantesimo file del giorno ne
        // passava un altro; e dimenticato prima di rifiutare, il rifiuto la cancellava lo stesso, e il secondo tentativo
        // passava. Al tetto quindi anche un doppione si sente dire «domani»: è il prezzo di non toccare niente.
        // Counted in the database, so it holds across restarts (scan S-088).
        if (jobs.countByUserIdAndCreatedAtAfter(userId, Instant.now().minus(Duration.ofDays(1))) >= FILES_PER_DAY) {
            log.info("Upload from user {} refused: the daily limit of files is reached", userId);
            return UploadResult.overTheDailyLimit(originalName);
        }
        // A failed attempt at the same file, or one whose workout was deleted, does not make this
        // one a duplicate (S-005, and round 3 C-3).
        jobs.forgetWhatKeptNothing(userId, hash);
        if (jobs.existsByUserIdAndFileSha256(userId, hash)) {
            // Fast path only. Correctness still comes from the unique constraint in the atomic
            // insert below.
            return UploadResult.duplicate(originalName);
        }
        // La coda dell'atleta (14/11): i lavori PENDING li leggono due lettori per tutti, in ordine di arrivo, e sessanta
        // file di un atleta davanti a quelli degli altri erano mezz'ora d'attesa per chi caricava una corsa sola. L'ordine
        // della coda resta quello: questo tetto dice quanti posti in fila tiene un atleta.
        if (jobs.countByUserIdAndStatus(userId, ImportJob.Status.PENDING) >= MOST_PENDING) {
            log.info("Upload from user {} refused: {} files already waiting", userId, MOST_PENDING);
            return UploadResult.overTheQueue(originalName);
        }

        UUID jobId = idGenerator.newId();
        stored[0] = storage.store(userId, jobId, content);
        int inserted = jobs.insertPendingIfAbsent(jobId, userId, originalName, stored[0], hash, Instant.now(), onto);
        if (inserted == 0) {
            // A concurrent request with the same (user, hash) won the unique constraint. Each upload
            // has its own server-generated path, so deleting this path cannot touch the winner.
            storage.delete(stored[0]);
            stored[0] = null;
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
