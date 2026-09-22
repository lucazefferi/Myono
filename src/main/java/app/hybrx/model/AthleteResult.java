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
 * Com'è andata una gara o un test: quello che l'atleta dichiara.
 *
 * <p><b>Non è una copia dell'allenamento.</b> Un'attività importata dall'orologio è un allenamento;
 * una gara è un allenamento <i>più</i> un risultato — il tempo ufficiale, che non coincide quasi
 * mai con quello che segna l'orologio — e una riga di calendario a cui appartiene. I record si
 * continuano a calcolare da {@code activities}: due posti che dicono la stessa cosa sono un posto
 * di troppo, e il giorno che divergono nessuno sa quale ha ragione.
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

    /** La data segnata a cui risponde, quando ce n'è una. Una sola per data: lo tiene un UNIQUE. */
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

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AthleteResult() {
        // JPA.
    }

    public AthleteResult(UUID userId, UUID eventId, LocalDate happenedOn, SportType sport) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.eventId = eventId;
        this.happenedOn = happenedOn;
        this.sport = sport;
        this.createdAt = Instant.now();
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

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getEventId() {
        return eventId;
    }

    public LocalDate getHappenedOn() {
        return happenedOn;
    }

    public SportType getSport() {
        return sport;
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
