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
 * Un record che l'applicazione non ha visto, dichiarato dall'atleta.
 *
 * <p>Il 10 km corso prima di installarla, il massimale fatto in una palestra dove non si è aperto
 * il telefono, il tempo di un Hyrox. <b>Non</b> i record che si calcolano: quelli restano calcolati
 * da {@code activities} e dalle serie registrate, o una seconda copia diverge e il giorno che
 * diverge nessuno sa quale ha ragione.
 */
@Entity
@Table(name = "athlete_records")
public class AthleteRecord {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "area", nullable = false, length = 16)
    private RecordArea area;

    @Column(name = "label", nullable = false, length = 120)
    private String label;

    @Enumerated(EnumType.STRING)
    @Column(name = "measure", nullable = false, length = 10)
    private RecordMeasure measure;

    @Column(name = "value", nullable = false)
    private BigDecimal value;

    @Column(name = "achieved_on")
    private LocalDate achievedOn;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AthleteRecord() {
        // JPA.
    }

    public AthleteRecord(UUID userId, RecordArea area, String label, BigDecimal value,
            LocalDate achievedOn, String note) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.area = area;
        this.label = label;
        // La misura la decide l'area e non il modulo: un record Hyrox e' un tempo perche' le
        // stazioni sono statiche, e lasciarlo scegliere a chi compila vorrebbe dire permettere un
        // Hyrox misurato in chilogrammi.
        this.measure = area.measure();
        this.value = value;
        this.achievedOn = achievedOn;
        this.note = note;
        this.createdAt = Instant.now();
    }

    /** Il numero come si legge: {@code 1:42:07}, {@code 110 kg}, {@code 1500 m}. */
    public String valueAsWritten() {
        return measure.format(value);
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public RecordArea getArea() {
        return area;
    }

    public String getLabel() {
        return label;
    }

    public RecordMeasure getMeasure() {
        return measure;
    }

    public BigDecimal getValue() {
        return value;
    }

    public LocalDate getAchievedOn() {
        return achievedOn;
    }

    public String getNote() {
        return note;
    }
}
