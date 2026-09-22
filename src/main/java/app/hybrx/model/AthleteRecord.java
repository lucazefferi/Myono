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

    /** Quando è stata corretta l'ultima volta. Null: mai, da quando è stata scritta. */
    @Column(name = "updated_at")
    private Instant updatedAt;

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

    /**
     * Lo riscrive: un record battuto è lo stesso record con un numero nuovo.
     *
     * <p><b>Un campo nullo lascia stare quel campo</b>, non lo svuota. Il modulo manda quello che
     * riesce a leggere e «illeggibile vuol dire non l'ha detto»: correggere la data e sbagliare a
     * ribattere il numero deve salvare la data, non azzerare il record. L'unico campo che si può
     * davvero svuotare è la nota, e si svuota scrivendoci dentro uno spazio — cosa che nessuno fa
     * per sbaglio.
     *
     * <p>L'area non si tocca ed è per questo che non è un parametro: è lei a decidere la misura, e
     * spostare un tempo in palestra vorrebbe dire un carico di 4360 kg.
     */
    public void rewrite(String label, BigDecimal value, LocalDate achievedOn, String note) {
        if (label != null) {
            this.label = label;
        }
        if (value != null) {
            this.value = value;
        }
        if (achievedOn != null) {
            this.achievedOn = achievedOn;
        }
        this.note = note;
        // Quando è stata TOCCATA, che è ciò che la tessera mostra sotto al nome: "la data di
        // inserimento o modifica nel caso sia stata modificata". Segnata qui e non nel servizio,
        // perché è un fatto della riga e non della schermata che la riscrive.
        this.updatedAt = Instant.now();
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

    /**
     * Quando la riga è entrata in elenco: corretta se lo è stata, scritta altrimenti.
     *
     * <p>Una domanda sola e una risposta sola, qui dentro. Chiederlo a chi legge vorrebbe dire lo
     * stesso ternario in ogni schermata, e la seconda copia sbagliata il giorno che se ne aggiunge
     * una terza.
     */
    public Instant getWrittenAt() {
        return updatedAt != null ? updatedAt : createdAt;
    }
}
