package app.hybrx.model;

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
 * Il blocco di preparazione: una gara, una data, e le settimane che ci stanno in mezzo.
 *
 * <p><i>"L'utente definisce la destinazione, Hybrx calcola il percorso."</i> Questa riga è la
 * destinazione. Il percorso non è salvato da nessuna parte ed è deliberato: le settimane le calcola
 * {@code Periodisation} da {@code startedOn} e {@code raceOn} ogni volta che servono. Salvarle
 * vorrebbe dire avere due verità — la tabella e il conto — e la prima volta che una data cambia
 * sarebbero due verità diverse.
 *
 * <p>L'ownership è dentro la query come ovunque qui: non c'è nessun {@code findById} su questa
 * tabella che non nomini anche l'atleta.
 *
 * <p>Nessun legame JPA verso {@link AthleteEvent}: solo l'id. La gara sul calendario si può
 * cancellare, e il blocco deve sopravviverle portandosi dietro {@code raceOn}, che è il dato da cui
 * dipende tutto il resto. Un {@code @ManyToOne} avrebbe reso questa sopravvivenza una cosa da
 * ricordarsi invece che una conseguenza della forma.
 */
@Entity
@Table(name = "macro_cycles")
public class MacroCycle {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "goal", nullable = false, length = 20, updatable = false)
    private RaceGoal goal;

    @Column(name = "event_id")
    private UUID eventId;

    @Column(name = "race_on", nullable = false)
    private LocalDate raceOn;

    @Column(name = "started_on", nullable = false, updatable = false)
    private LocalDate startedOn;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private CycleStatus status = CycleStatus.ACTIVE;

    @Column(name = "days_per_week")
    private Short daysPerWeek;

    @Column(name = "target_time_seconds")
    private Integer targetTimeSeconds;

    @Column(name = "baseline_km_per_week", precision = 5, scale = 1)
    private BigDecimal baselineKmPerWeek;

    @Column(name = "baseline_pace_sec_per_km")
    private Short baselinePaceSecPerKm;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected MacroCycle() {
    }

    public MacroCycle(UUID userId, RaceGoal goal, LocalDate startedOn, LocalDate raceOn) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.goal = goal;
        this.startedOn = startedOn;
        this.raceOn = raceOn;
    }

    /**
     * I numeri di partenza, tutti insieme.
     *
     * <p>Un metodo solo e non quattro setter: sono le risposte di un modulo unico, e arrivano o non
     * arrivano insieme. Quattro setter sono quattro punti in cui il terzo può essere dimenticato.
     */
    public void startFrom(Short daysPerWeek, Integer targetTimeSeconds,
            BigDecimal baselineKmPerWeek, Short baselinePaceSecPerKm) {
        this.daysPerWeek = daysPerWeek;
        this.targetTimeSeconds = targetTimeSeconds;
        this.baselineKmPerWeek = baselineKmPerWeek;
        this.baselinePaceSecPerKm = baselinePaceSecPerKm;
        touch();
    }

    /** La gara si è spostata: succede, e sposta ogni confine di fase con sé. */
    public void raceMovedTo(LocalDate day) {
        this.raceOn = day;
        touch();
    }

    public void linkTo(UUID eventId) {
        this.eventId = eventId;
        touch();
    }

    public void close(CycleStatus outcome) {
        this.status = outcome;
        touch();
    }

    private void touch() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public RaceGoal getGoal() {
        return goal;
    }

    public UUID getEventId() {
        return eventId;
    }

    public LocalDate getRaceOn() {
        return raceOn;
    }

    public LocalDate getStartedOn() {
        return startedOn;
    }

    public CycleStatus getStatus() {
        return status;
    }

    public Short getDaysPerWeek() {
        return daysPerWeek;
    }

    public Integer getTargetTimeSeconds() {
        return targetTimeSeconds;
    }

    public BigDecimal getBaselineKmPerWeek() {
        return baselineKmPerWeek;
    }

    public Short getBaselinePaceSecPerKm() {
        return baselinePaceSecPerKm;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
