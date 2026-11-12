package app.myono.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Com'è andata una gara o un test: quello che l'atleta dichiara.
 *
 * <p><b>Non è una copia dell'allenamento.</b> Un'attività importata dall'orologio è un allenamento;
 * una gara è un allenamento <i>più</i> un risultato — il tempo ufficiale, che non coincide quasi
 * mai con quello che segna l'orologio — e una riga di calendario a cui appartiene. I record e la
 * progressione leggono le attività e questi risultati insieme, con la regola di
 * {@code ActivityQueryRepository.records} (S-144, S-169).
 *
 * <p><b>Tutto facoltativo tranne il giorno</b>, e non per pigrizia: il momento in cui questo modulo
 * si compila è la sera di una gara. Chi non ricorda la frequenza media non deve poter essere
 * respinto — un risultato parziale vale più di nessun risultato.
 */
@Entity
@Table(name = "athlete_results")
public class AthleteResult {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    /**
     * La data segnata a cui risponde: ogni risultato nasce da una, e va via con lei (V115). Una sola
     * per data: lo tiene un UNIQUE.
     */
    @Column(name = "event_id")
    private UUID eventId;

    @Column(name = "happened_on", nullable = false)
    private LocalDate happenedOn;

    @Enumerated(EnumType.STRING)
    @Column(name = "sport", length = 20)
    private SportType sport;

    @Column(name = "duration_s")
    private Integer durationSeconds;

    @Column(name = "distance_m")
    private BigDecimal distanceMetres;

    @Column(name = "avg_hr")
    private Short averageHeartRate;

    @Column(name = "elevation_m")
    private BigDecimal elevationMetres;

    /** «Tue considerazioni», con lo stesso nome che ha ovunque. */
    @Column(name = "note", length = 1000)
    private String note;

    /** Il secondo tempo di un test di nuoto, i 200 m dopo i 400 (V197, 03/11). */
    @Column(name = "split_s")
    private Integer splitSeconds;

    /** Le tre alzate del test di forza, la serie migliore (V197, 03/11). */
    @Column(name = "squat_kg", precision = 5, scale = 1)
    private BigDecimal squatKg;
    @Column(name = "squat_reps")
    private Short squatReps;
    @Column(name = "bench_kg", precision = 5, scale = 1)
    private BigDecimal benchKg;
    @Column(name = "bench_reps")
    private Short benchReps;
    @Column(name = "deadlift_kg", precision = 5, scale = 1)
    private BigDecimal deadliftKg;
    @Column(name = "deadlift_reps")
    private Short deadliftReps;

    /** La risposta alla proposta del passo nuovo dal test (V197, 03/11): APPLIED, KEPT, o null se non ancora data. */
    @Column(name = "pace_decision", length = 8)
    private String paceDecision;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AthleteResult() {
        // JPA.
    }

    /** I numeri, tutti insieme: è un modulo solo e si salva in un colpo. */
    public void record(Integer durationSeconds, BigDecimal distanceMetres, Short averageHeartRate,
            BigDecimal elevationMetres, String note) {
        this.durationSeconds = durationSeconds;
        this.distanceMetres = distanceMetres;
        this.averageHeartRate = averageHeartRate;
        this.elevationMetres = elevationMetres;
        this.note = note;
    }

    /** Quello che un test misura in più di una gara (03/11): il secondo tempo del nuoto e le alzate del test di forza. */
    public void recordTest(Integer splitSeconds, BigDecimal squatKg, Short squatReps, BigDecimal benchKg, Short benchReps,
            BigDecimal deadliftKg, Short deadliftReps) {
        this.splitSeconds = splitSeconds;
        this.squatKg = squatKg;
        this.squatReps = squatReps;
        this.benchKg = benchKg;
        this.benchReps = benchReps;
        this.deadliftKg = deadliftKg;
        this.deadliftReps = deadliftReps;
    }

    /** Ricorda la risposta alla proposta del passo: la carta non torna più. */
    public void decidePace(boolean applied) {
        this.paceDecision = applied ? "APPLIED" : "KEPT";
    }

    public UUID getUserId() {
        return userId;
    }

    public SportType getSport() {
        return sport;
    }

    public String getPaceDecision() {
        return paceDecision;
    }

    public LocalDate getHappenedOn() {
        return happenedOn;
    }

    public Integer getSplitSeconds() {
        return splitSeconds;
    }

    public BigDecimal getSquatKg() {
        return squatKg;
    }

    public Short getSquatReps() {
        return squatReps;
    }

    public BigDecimal getBenchKg() {
        return benchKg;
    }

    public Short getBenchReps() {
        return benchReps;
    }

    public BigDecimal getDeadliftKg() {
        return deadliftKg;
    }

    public Short getDeadliftReps() {
        return deadliftReps;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public Integer getDurationSeconds() {
        return durationSeconds;
    }

    public BigDecimal getDistanceMetres() {
        return distanceMetres;
    }

    public Short getAverageHeartRate() {
        return averageHeartRate;
    }

    public BigDecimal getElevationMetres() {
        return elevationMetres;
    }

    public String getNote() {
        return note;
    }
}
