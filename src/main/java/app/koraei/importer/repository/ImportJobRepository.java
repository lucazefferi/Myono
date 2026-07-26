package app.koraei.importer.repository;

import app.koraei.importer.model.ImportJob;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

/** Queue operations for {@link ImportJob}, plus the tenant-scoped reads the UI needs. */
public interface ImportJobRepository extends JpaRepository<ImportJob, UUID> {

    /**
     * Claims the next batch of queued jobs.
     *
     * <p>{@code FOR UPDATE SKIP LOCKED} is what makes this safe: each caller locks the rows it takes
     * and simply steps over rows another worker already holds, instead of blocking behind them.
     * Several workers — today threads, tomorrow separate instances — can therefore share one queue
     * with no coordination and no risk of importing the same file twice (spec §8.2).
     *
     * <p>Must run inside a transaction: the locks are held until it commits.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2")) // -2 = SKIP LOCKED
    @Query("SELECT j FROM ImportJob j WHERE j.status = app.koraei.importer.ImportJob$Status.PENDING "
            + "ORDER BY j.createdAt")
    List<ImportJob> claimPending(Pageable limit);

    /**
     * Finds jobs stuck in {@code RUNNING}, which means the process died mid-import. A watchdog
     * returns them to the queue rather than leaving them wedged forever (spec §8.2).
     */
    @Query("SELECT j FROM ImportJob j WHERE j.status = app.koraei.importer.ImportJob$Status.RUNNING "
            + "AND j.startedAt < :threshold")
    List<ImportJob> findStuck(@Param("threshold") Instant threshold);

    boolean existsByUserIdAndFileSha256(UUID userId, String fileSha256);

    List<ImportJob> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    Optional<ImportJob> findByIdAndUserId(UUID id, UUID userId);
}
