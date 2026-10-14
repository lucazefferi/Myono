package app.hybrx.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.DynamicUpdate;

/**
 * One workout session: the summary row, with the per-second telemetry stored separately in the
 * {@code telemetry_samples} hypertable.
 *
 * <p>Splitting summary from telemetry is what keeps the common questions cheap. "How much did I run
 * this month?" sums twenty rows here; only "why did I fade after an hour?" needs to touch the
 * hundreds of thousands of samples.
 *
 * <p>{@code source} and {@code externalId} exist from day one even though the MVP only has manual
 * uploads (spec §1.4). They cost nothing now and are what makes the unique constraint {@code
 * (user_id, source, external_id)} able to deduplicate provider webhooks later — adding them to a
 * table with millions of rows afterwards would not be free.
 *
 * <p><b>{@code @DynamicUpdate}: un salvataggio scrive le colonne che ha cambiato</b> (10/10). Dal 10/10 una scheda
 * eseguita cambia lo sport della riga dell'orologio a cui si unisce, e il telefono riempie i buchi della stessa riga a
 * ogni sincronizzazione ({@code ActivityService.fillGaps}): riscritta intera, la sincronizzazione che l'aveva letta prima
 * rimetteva lo sport del telefono sopra quello della scheda. La regola dei due gesti sulla stessa riga
 * ({@code src/main/java/CLAUDE.md}).
 */
@Entity
@DynamicUpdate
@Table(name = "activities")
public class Activity {

    /** Marks activities created by an athlete uploading a file by hand. */
    public static final String SOURCE_FIT_UPLOAD = "FIT_UPLOAD";

    /**
     * Marks the companion row written when a workout is finished inside the application.
     *
     * <p>Its {@code externalId} is the workout session's id, which is what makes the write
     * idempotent against the unique index on {@code (user_id, source, external_id)}: finishing
     * twice, or a retry after a lost response, cannot produce the same workout twice.
     */
    public static final String SOURCE_IN_APP = "IN_APP";

    /**
     * Marks a session the athlete wrote down by hand, because nothing recorded it.
     *
     * <p>Its own source rather than borrowing one of the two above, so a figure a person typed is
     * never mistaken for one a device measured. That distinction matters where it is read: the
     * calories are an estimate from a duration, and there is no heart rate and so no training load.
     *
     * <p>No {@code externalId}: there is nothing outside to be idempotent against, and two identical
     * entries are two sessions the athlete chose to write down twice — which is theirs to delete,
     * not ours to silently merge.
     */
    public static final String SOURCE_MANUAL = "MANUAL";

    /**
     * Un allenamento letto dallo screen di un orologio o di un'app, mandato in chat (10/10).
     *
     * <p>Luca: <i>«l'utente deve caricare foto solo se non ha orologio e fonti esterne importatrici di dati»</i>. I numeri
     * sono quelli che il dispositivo ha misurato, letti dal modello e confermati dall'atleta: valgono più di una riga
     * scritta a mano e meno del dispositivo stesso, che quando arriva li sostituisce
     * ({@code DuplicateWorkoutMerge}, «se arriva da fonte esterna vince lui»). Contano per i record. La foto non si tiene.
     */
    public static final String SOURCE_PHOTO = "PHOTO";

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /** Tenant key. Present on every data table so each query can filter directly (spec §6.1). */
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "source", nullable = false, length = 20)
    private String source = SOURCE_FIT_UPLOAD;

    /** For uploads this is the file's SHA-256, which is what makes re-uploading it harmless. */
    @Column(name = "external_id", length = 120)
    private String externalId;

    /**
     * The provider record folded into this one, when two sources recorded the same workout.
     *
     * <p>A gym session finished in the application and then synced from Strava is one workout that
     * arrives twice. The second arrival enriches this row rather than creating another, and its
     * provider id is kept here — without it the next sync would not recognise the workout as already
     * imported, because {@link #externalId} belongs to whichever source got here first.
     */
    @Column(name = "merged_external_id", length = 64)
    private String mergedExternalId;

    @Column(name = "start_time", nullable = false)
    private Instant startTime;

    @Column(name = "sport_type", nullable = false, length = 30)
    private String sportType;

    /**
     * What the athlete called this workout; for in-app sessions, the schedule that was followed.
     *
     * <p>Null for imports, which are identified perfectly well by their sport and their date. A
     * history that says "Strength training" four times in a week is not.
     */
    @Column(name = "title", length = 120)
    private String title;

    @Column(name = "duration_s")
    private Integer durationSeconds;

    @Column(name = "moving_time_s")
    private Integer movingTimeSeconds;

    /**
     * The time the athlete wrote, for when even the moving time is wrong (V119); null means the
     * provider's. Never written by an import: a resend would otherwise erase the correction.
     */
    @Column(name = "effective_time_s")
    private Integer effectiveTimeSeconds;

    @Column(name = "distance_m", precision = 10, scale = 1)
    private BigDecimal distanceMeters;

    @Column(name = "avg_hr")
    private Short avgHr;

    @Column(name = "max_hr")
    private Short maxHr;

    @Column(name = "avg_pace_s_km", precision = 6, scale = 1)
    private BigDecimal avgPaceSecondsPerKm;

    @Column(name = "avg_power_w")
    private Short avgPowerWatts;

    @Column(name = "max_power_w")
    private Short maxPowerWatts;

    @Column(name = "avg_cadence")
    private Short avgCadence;

    @Column(name = "elevation_gain_m", precision = 6, scale = 1)
    private BigDecimal elevationGainMeters;

    @Column(name = "calories")
    private Integer calories;

    /**
     * La dinamica di corsa, in media (V163, 14/10): dal .FIT o dallo screenshot dell'orologio
     * ({@code ActivityService.recordRunningForm}).
     */
    @Column(name = "avg_vertical_oscillation_mm", precision = 5, scale = 1)
    private BigDecimal avgVerticalOscillationMm;

    @Column(name = "avg_vertical_ratio", precision = 4, scale = 2)
    private BigDecimal avgVerticalRatio;

    @Column(name = "avg_ground_contact_ms")
    private Short avgGroundContactMs;

    /** Banister TRIMP, computed once at import because its inputs never change (spec §9.4). */
    @Column(name = "training_load", precision = 6, scale = 1)
    private BigDecimal trainingLoad;

    /**
     * The coach's grade for this session, one of {@link WorkoutEffectiveness}, or null.
     *
     * <p>Written once, when the card for this workout is first looked at, and never rewritten: it is
     * a reading of a session that is over, so nothing about it can change afterwards, and a grade
     * that moved on every page refresh would be worth nothing to read. Null until then, and null
     * for good on a session with too little comparable history behind it to be judged at all.
     *
     * <p>Stored as the enum name rather than an ordinal. An ordinal in a column is a number whose
     * meaning lives in the order of a Java file, and inserting a step in the ladder would silently
     * re-grade every workout on file.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "effectiveness", length = 12)
    private WorkoutEffectiveness effectiveness;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    /** Required by JPA. */
    protected Activity() {
    }

    public Activity(UUID id, UUID userId, Instant startTime, String sportType) {
        this.id = id;
        this.userId = userId;
        this.startTime = startTime;
        this.sportType = sportType;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getExternalId() {
        return externalId;
    }

    public void setMergedExternalId(String mergedExternalId) {
        this.mergedExternalId = mergedExternalId;
    }

    public void setExternalId(String externalId) {
        this.externalId = externalId;
    }

    public Instant getStartTime() {
        return startTime;
    }

    /**
     * Moves this activity to when the training really happened.
     *
     * <p>Only for the companion row of an in-app session, whose time the athlete can correct. An
     * imported activity carries the time its device recorded and is never moved: that timestamp is
     * evidence, and editing it would make the deduplication window compare a corrected time against
     * a real one.
     */
    public void setStartTime(Instant startTime) {
        this.startTime = startTime;
    }

    public String getSportType() {
        return sportType;
    }

    /** Used only when the observation that supplied the canonical identity is detached. */
    public void setSportType(String sportType) {
        this.sportType = sportType;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Integer getDurationSeconds() {
        return durationSeconds;
    }

    public void setDurationSeconds(Integer durationSeconds) {
        this.durationSeconds = durationSeconds;
    }

    public Integer getMovingTimeSeconds() {
        return movingTimeSeconds;
    }

    /** The time the workout took to do, by {@link ActivityTime}: what every time on screen shows. */
    public Integer getWorkSeconds() {
        return ActivityTime.workSeconds(effectiveTimeSeconds, movingTimeSeconds, durationSeconds);
    }

    /** The provider's working time, without the athlete's correction: where the correction starts. */
    public Integer getRecordedWorkSeconds() {
        return ActivityTime.workSeconds(null, movingTimeSeconds, durationSeconds);
    }

    public Integer getEffectiveTimeSeconds() {
        return effectiveTimeSeconds;
    }

    public void setEffectiveTimeSeconds(Integer effectiveTimeSeconds) {
        this.effectiveTimeSeconds = effectiveTimeSeconds;
    }

    public void setMovingTimeSeconds(Integer movingTimeSeconds) {
        this.movingTimeSeconds = movingTimeSeconds;
    }

    public BigDecimal getDistanceMeters() {
        return distanceMeters;
    }

    public void setDistanceMeters(BigDecimal distanceMeters) {
        this.distanceMeters = distanceMeters;
    }

    public Short getAvgHr() {
        return avgHr;
    }

    public void setAvgHr(Short avgHr) {
        this.avgHr = avgHr;
    }

    public Short getMaxHr() {
        return maxHr;
    }

    public void setMaxHr(Short maxHr) {
        this.maxHr = maxHr;
    }

    public BigDecimal getAvgPaceSecondsPerKm() {
        return avgPaceSecondsPerKm;
    }

    public void setAvgPaceSecondsPerKm(BigDecimal avgPaceSecondsPerKm) {
        this.avgPaceSecondsPerKm = avgPaceSecondsPerKm;
    }

    public Short getAvgPowerWatts() {
        return avgPowerWatts;
    }

    public void setAvgPowerWatts(Short avgPowerWatts) {
        this.avgPowerWatts = avgPowerWatts;
    }

    public Short getMaxPowerWatts() {
        return maxPowerWatts;
    }

    public void setMaxPowerWatts(Short maxPowerWatts) {
        this.maxPowerWatts = maxPowerWatts;
    }

    public Short getAvgCadence() {
        return avgCadence;
    }

    public void setAvgCadence(Short avgCadence) {
        this.avgCadence = avgCadence;
    }

    public BigDecimal getElevationGainMeters() {
        return elevationGainMeters;
    }

    public void setElevationGainMeters(BigDecimal elevationGainMeters) {
        this.elevationGainMeters = elevationGainMeters;
    }

    public Integer getCalories() {
        return calories;
    }

    public void setCalories(Integer calories) {
        this.calories = calories;
    }

    public BigDecimal getAvgVerticalOscillationMm() {
        return avgVerticalOscillationMm;
    }

    public void setAvgVerticalOscillationMm(BigDecimal avgVerticalOscillationMm) {
        this.avgVerticalOscillationMm = avgVerticalOscillationMm;
    }

    public BigDecimal getAvgVerticalRatio() {
        return avgVerticalRatio;
    }

    public void setAvgVerticalRatio(BigDecimal avgVerticalRatio) {
        this.avgVerticalRatio = avgVerticalRatio;
    }

    public Integer getAvgGroundContactMs() {
        return avgGroundContactMs == null ? null : avgGroundContactMs.intValue();
    }

    public void setAvgGroundContactMs(Integer avgGroundContactMs) {
        this.avgGroundContactMs = avgGroundContactMs == null ? null : avgGroundContactMs.shortValue();
    }

    public BigDecimal getTrainingLoad() {
        return trainingLoad;
    }

    public void setTrainingLoad(BigDecimal trainingLoad) {
        this.trainingLoad = trainingLoad;
    }

    public WorkoutEffectiveness getEffectiveness() {
        return effectiveness;
    }

    public void setEffectiveness(WorkoutEffectiveness effectiveness) {
        this.effectiveness = effectiveness;
    }
}
