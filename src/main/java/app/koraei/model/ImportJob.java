package app.koraei.model;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One uploaded file working its way through the import pipeline.
 *
 * <p>This table <em>is</em> the work queue (spec §8.2). Keeping the queue in the database rather
 * than in memory buys three things for almost nothing: a restart loses no work, uploading a hundred
 * files creates a hundred rows instead of a hundred in-flight tasks, and retries operate on data a
 * human can inspect with a SQL query. A message broker would give the same semantics at these
 * volumes while adding a whole system to operate.
 */
@Entity
@Table(name = "import_jobs")
public class ImportJob {

    /** Where a job is in its life cycle; mirrors the CHECK constraint in the migration. */
    public enum Status {
        /** Waiting to be picked up by the poller. */
        PENDING,
        /** Claimed by a worker and being processed right now. */
        RUNNING,
        /** Telemetry and activity stored successfully. */
        COMPLETED,
        /** Gave up after repeated failures; {@code errorMessage} explains why, in plain language. */
        FAILED,
        /**
         * The same file had already been imported by this athlete, so nothing was re-imported.
         *
         * <p>Nothing sets this today: a duplicate is recognised by its hash at upload time and
         * never becomes a job at all — see {@code UploadResult.Outcome.DUPLICATE}, which is what
         * the athlete is actually shown. Kept because the CHECK constraint in the migration lists
         * it and this enum mirrors that constraint.
         */
        DUPLICATE
    }

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    /** Shown in the UI only. Escaped on output; never used to build a filesystem path. */
    @Column(name = "original_filename", nullable = false, length = 255)
    private String originalFilename;

    /** Server-generated path relative to the storage root (spec §7.7). */
    @Column(name = "stored_path", nullable = false, length = 255)
    private String storedPath;

    /**
     * Hash of the file contents. Together with the unique constraint on {@code (user_id,
     * file_sha256)} this is what makes re-uploading the same file harmless — a property that will
     * matter again for provider webhooks, which guarantee at-least-once delivery.
     */
    @Column(name = "file_sha256", nullable = false, length = 64)
    private String fileSha256;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 15)
    private Status status = Status.PENDING;

    /** User-safe explanation of a failure. Never a stack trace (spec RF-06). */
    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "attempts", nullable = false)
    private short attempts;

    /** Set once the import succeeds, so the UI can link straight to the new workout. */
    @Column(name = "activity_id")
    private UUID activityId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    /** Required by JPA. */
    protected ImportJob() {
    }

    public ImportJob(UUID id, UUID userId, String originalFilename, String storedPath, String fileSha256) {
        this.id = id;
        this.userId = userId;
        this.originalFilename = originalFilename;
        this.storedPath = storedPath;
        this.fileSha256 = fileSha256;
    }

    /** Marks the job as claimed by a worker. */
    public void markRunning() {
        this.status = Status.RUNNING;
        this.startedAt = Instant.now();
        this.attempts++;
    }

    /**
     * A claim was made but no worker accepted it, so it was never an import attempt.
     *
     * <p>This is different from {@link #markForRetry}: retry means parsing actually started and
     * failed, while executor rejection means the process had no capacity after all. Returning the
     * row to PENDING also gives the attempt back, otherwise a busy executor could exhaust a file's
     * retry budget without reading one byte of it.
     */
    public void releaseUnstartedClaim() {
        if (status != Status.RUNNING) {
            return;
        }
        this.status = Status.PENDING;
        this.startedAt = null;
        this.errorMessage = null;
        if (this.attempts > 0) {
            this.attempts--;
        }
    }

    public void markCompleted(UUID activityId) {
        this.status = Status.COMPLETED;
        this.activityId = activityId;
        this.errorMessage = null;
        this.finishedAt = Instant.now();
    }

    /** Gives up permanently, recording a message the athlete can actually act on. */
    public void markFailed(String userSafeMessage) {
        this.status = Status.FAILED;
        this.errorMessage = userSafeMessage;
        this.finishedAt = Instant.now();
    }

    /** Returns the job to the queue for another attempt. */
    public void markForRetry(String userSafeMessage) {
        this.status = Status.PENDING;
        this.errorMessage = userSafeMessage;
        this.startedAt = null;
    }

    /** True while the UI should keep polling for updates. */
    public boolean isActive() {
        return status == Status.PENDING || status == Status.RUNNING;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public String getStoredPath() {
        return storedPath;
    }

    public String getFileSha256() {
        return fileSha256;
    }

    public Status getStatus() {
        return status;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public short getAttempts() {
        return attempts;
    }

    public UUID getActivityId() {
        return activityId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }
}
