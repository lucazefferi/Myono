package app.myono.model;

import java.time.Instant;
import java.util.Objects;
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
        PENDING,
        RUNNING,
        COMPLETED,
        FAILED,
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

    /** SHA-256 deduplication key, unique together with {@code userId}. */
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

    /**
     * Fencing token for the current RUNNING attempt.
     *
     * <p>A token is created for every claim and cleared when that claim ends. A worker may mutate
     * the row only while this value still equals the token it received. That prevents an old worker
     * from completing or retrying a newer claim after watchdog recovery.
     */
    @Column(name = "claim_token")
    private UUID claimToken;

    /** Set once the import succeeds, so the UI can link straight to the new workout. */
    @Column(name = "activity_id")
    private UUID activityId;

    /**
     * L'allenamento a cui il file va, scelto dal «+» della sua riga (V162, 13/10): il file si unisce a lui e non a quello
     * che l'orario sceglierebbe. Nullo per un caricamento da /import.
     */
    @Column(name = "onto_activity_id", updatable = false)
    private UUID ontoActivityId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "started_at")
    private Instant startedAt;

    /** Required by JPA. */
    protected ImportJob() {
    }

    /**
     * A job built by hand, for the tests. In production the row is written by
     * {@code ImportJobRepository.insertPendingIfAbsent}, one statement that is also the duplicate
     * check, and Hibernate reads it back through the constructor above.
     */
    public ImportJob(UUID id, UUID userId, String originalFilename, String storedPath, String fileSha256) {
        this.id = id;
        this.userId = userId;
        this.originalFilename = originalFilename;
        this.storedPath = storedPath;
        this.fileSha256 = fileSha256;
    }

    /** Marks the job as claimed by exactly one worker attempt. */
    public void markRunning(UUID token) {
        this.status = Status.RUNNING;
        this.claimToken = Objects.requireNonNull(token, "claim token");
        this.startedAt = Instant.now();
        this.attempts++;
    }

    /** True only while {@code token} owns the current RUNNING attempt. */
    public boolean isOwnedBy(UUID token) {
        return status == Status.RUNNING && claimToken != null && claimToken.equals(token);
    }

    /**
     * A claim was made but no worker accepted it, so it was never an import attempt.
     */
    public void releaseUnstartedClaim() {
        if (status != Status.RUNNING) {
            return;
        }
        this.status = Status.PENDING;
        clearClaim();
        this.errorMessage = null;
        if (this.attempts > 0) {
            this.attempts--;
        }
    }

    public void markCompleted(UUID activityId) {
        this.status = Status.COMPLETED;
        this.activityId = activityId;
        this.errorMessage = null;
        this.claimToken = null;
    }

    /**
     * What goes in {@code error_message}: a message key, translated by the page in the athlete's
     * language. It held English sentences, printed as they were on an Italian page (scan, giro 3,
     * S-190); a row written before keeps its sentence, and the page falls back to
     * {@link #FAILED_KEY} for it.
     */
    public static final String DAMAGED = "import.error.damaged";
    public static final String LOST = "import.error.lost";
    public static final String FAILED_KEY = "import.error.failed";
    public static final String INTERRUPTED = "import.error.interrupted";
    public static final String RETRYING = "import.error.retrying";
    public static final java.util.List<String> ERROR_KEYS =
            java.util.List.of(DAMAGED, LOST, FAILED_KEY, INTERRUPTED, RETRYING);

    /** Gives up permanently, recording why as one of the {@link #ERROR_KEYS}. */
    public void markFailed(String userSafeMessage) {
        this.status = Status.FAILED;
        this.errorMessage = userSafeMessage;
        this.claimToken = null;
    }

    /** Returns the job to the queue for another attempt. */
    public void markForRetry(String userSafeMessage) {
        this.status = Status.PENDING;
        this.errorMessage = userSafeMessage;
        clearClaim();
    }

    private void clearClaim() {
        this.claimToken = null;
        this.startedAt = null;
    }

    /** True while the UI should keep polling for updates. */
    public boolean isActive() {
        return status == Status.PENDING || status == Status.RUNNING;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getOriginalFilename() { return originalFilename; }
    public String getStoredPath() { return storedPath; }
    public String getFileSha256() { return fileSha256; }
    public Status getStatus() { return status; }
    public String getErrorMessage() { return errorMessage; }
    public short getAttempts() { return attempts; }
    public UUID getActivityId() { return activityId; }

    public UUID getOntoActivityId() { return ontoActivityId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getStartedAt() { return startedAt; }
}
