package app.myono.repository;

import app.myono.model.ImportJob;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Queue operations for {@link ImportJob}, plus the tenant-scoped reads the UI needs. */
public interface ImportJobRepository extends JpaRepository<ImportJob, UUID> {

    /**
     * Locks the next queued rows long enough to assign each one a worker claim.
     *
     * <p>{@code SKIP LOCKED} keeps callers from waiting on the same rows. Claim tokens provide the
     * second half of the guarantee: after the lock is released, only the worker holding the current
     * token may record an outcome for that RUNNING attempt.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("SELECT j FROM ImportJob j WHERE j.status = :status ORDER BY j.createdAt")
    List<ImportJob> claimPending(@Param("status") ImportJob.Status status, Pageable limit);

    /** Locks one job while checking and applying a token-fenced state transition. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM ImportJob j WHERE j.id = :id")
    Optional<ImportJob> findForUpdateById(@Param("id") UUID id);

    /** Locks watchdog candidates so recovery and a worker transition cannot update the row together. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM ImportJob j WHERE j.status = :status AND j.startedAt < :threshold")
    List<ImportJob> findStuckForUpdate(
            @Param("status") ImportJob.Status status,
            @Param("threshold") Instant threshold);

    /**
     * Inserts a new PENDING upload if and only if this athlete has not already queued the same
     * content hash.
     *
     * <p>The database unique constraint is authoritative. The return value makes a concurrent
     * duplicate a normal result instead of an exception discovered later at transaction commit.
     */
    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO import_jobs
                (id, user_id, original_filename, stored_path, file_sha256, status, attempts, created_at, onto_activity_id)
            VALUES
                (:id, :userId, :originalFilename, :storedPath, :fileSha256, 'PENDING', 0, :createdAt, :onto)
            ON CONFLICT (user_id, file_sha256) DO NOTHING
            """, nativeQuery = true)
    int insertPendingIfAbsent(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("originalFilename") String originalFilename,
            @Param("storedPath") String storedPath,
            @Param("fileSha256") String fileSha256,
            @Param("createdAt") Instant createdAt,
            @Param("onto") UUID onto);

    boolean existsByUserIdAndFileSha256(UUID userId, String fileSha256);

    /**
     * Mette in fila i caricamenti dello stesso atleta fino alla fine della transazione (14/11): i conti del giorno e della
     * coda e l'inserimento stanno sotto lo stesso lucchetto, o due richieste insieme leggono tutte e due «59» e scrivono
     * il sessantunesimo. Un lucchetto consultivo e non una riga: non c'e' una riga dell'atleta da prendere, e quella di
     * {@code users} la tengono altre strade. La chiave porta il nome della coda, cosi' non si incrocia con gli altri
     * lucchetti consultivi.
     */
    @Query(value = "SELECT CAST(pg_advisory_xact_lock(hashtextextended(:key, 0)) AS text)", nativeQuery = true)
    String lockUploadsOf(@Param("key") String key);

    /** Quanti file di questo atleta aspettano di essere letti: il tetto della coda (14/11). */
    long countByUserIdAndStatus(UUID userId, ImportJob.Status status);

    /** How many files this athlete queued since {@code after}: the daily limit of uploads (scan S-088). */
    long countByUserIdAndCreatedAtAfter(UUID userId, Instant after);

    /**
     * Forgets an attempt at this file that holds nothing, so the file can be uploaded again.
     *
     * <p>The unique key on {@code (user_id, file_sha256)} is what stops the same file being imported
     * twice, and it should stop exactly that. It also stopped a file whose import had failed for a
     * reason that was not the file's - the stored copy gone with a redeploy, reported to the athlete
     * as "damaged" - so the athlete who uploaded it again was told it was a duplicate, for ever
     * (scan S-005). A failed attempt imported nothing, so there is nothing for the key to protect.
     *
     * <p>Nor does a completed one whose workout was deleted: the foreign key sets the activity to
     * null, and the athlete who deleted a run by mistake read «duplicate» for ever when uploading the
     * same file again (scan round 3, C-3). A job completes with an activity, always - merged or not -
     * so a completed job without one is exactly that case.
     */
    @Modifying
    @Transactional
    @Query(value = """
            DELETE FROM import_jobs
             WHERE user_id = :userId AND file_sha256 = :fileSha256
               AND (status = 'FAILED' OR (status = 'COMPLETED' AND activity_id IS NULL))
            """, nativeQuery = true)
    int forgetWhatKeptNothing(@Param("userId") UUID userId, @Param("fileSha256") String fileSha256);

    /** Clears this athlete's uploads, waiting for an import in flight ({@link #holdForImport}); one still queued never starts. */
    @Modifying
    @Query(value = "DELETE FROM import_jobs WHERE user_id = :userId", nativeQuery = true)
    int forgetAllOf(@Param("userId") UUID userId);

    List<ImportJob> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    /**
     * Holds this athlete's job row for the length of the import's transaction ({@code FOR SHARE}), and
     * says whether it is still there.
     *
     * <p>Taglio 9, D9 (27/09): the import read the file and wrote the workout in a transaction that
     * never touched its job, and a «Ricomincia da zero» arriving half way cleared the jobs and the
     * workouts without seeing one not yet committed - the import committed after, and the workout
     * outlived the reset. With the row held, the reset and the deletion of the account (which clear
     * {@code import_jobs} first, with the consents: {@code AccountResetRepository.takeTheGates}) wait for the
     * import and then take what it wrote; and an import that starts after them finds nothing to hold and
     * writes nothing.
     *
     * @return 1 when the job is there and now held, 0 when it is gone
     */
    @Query(value = """
            SELECT count(*) FROM (
                SELECT 1 FROM import_jobs WHERE id = :id AND user_id = :userId FOR SHARE
            ) held
            """, nativeQuery = true)
    long holdForImport(@Param("id") UUID id, @Param("userId") UUID userId);
}
