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
 *
 * <p><b>La colonna {@code note} c'è e non è mappata.</b> La casella della nota ha lasciato la
 * pagina il 22/09, il server ha continuato a leggerla, e ogni correzione con la penna la riscriveva
 * vuota (scan S-143). Le note scritte prima restano nel database finché non si decide se rimettere
 * la casella o togliere la colonna con una migrazione: qui non le legge e non le tocca nessuno.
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

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Quando è stata corretta l'ultima volta. Null: mai, da quando è stata scritta. */
    @Column(name = "updated_at")
    private Instant updatedAt;

    protected AthleteRecord() {
        // JPA.
    }

    public AthleteRecord(UUID userId, RecordArea area, String label, BigDecimal value,
            LocalDate achievedOn) {
        this(userId, new RecordChoice(area, false), label, value, achievedOn);
    }

    /**
     * Uno nuovo, dalla voce scelta nella tendina: l'area, o la sua distanza più lunga (05/10).
     *
     * <p>La misura la decide la voce e non il modulo: un record Hyrox e' un tempo perche' le stazioni sono statiche, e
     * lasciarla scegliere a chi compila vorrebbe dire permettere un Hyrox misurato in chilogrammi. La distanza più lunga
     * ha un nome fisso ({@link RecordChoice#LONGEST}), qualunque cosa sia stata scritta.
     */
    public AthleteRecord(UUID userId, RecordChoice choice, String label, BigDecimal value,
            LocalDate achievedOn) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.area = choice.area();
        this.label = choice.longest() ? RecordChoice.LONGEST : label;
        this.measure = choice.measure();
        this.value = value;
        this.achievedOn = achievedOn;
        this.createdAt = Instant.now();
    }

    /**
     * Lo riscrive: un record battuto è lo stesso record con un numero nuovo.
     *
     * <p><b>Un campo nullo lascia stare quel campo</b>, non lo svuota: una data lasciata vuota non
     * cancella quella che c'era. Il numero arriva sempre letto - un numero illeggibile il servizio lo
     * rifiuta prima, senza scrivere niente (27/09, taglio 8: prima «illeggibile vuol dire non l'ha
     * detto», e «1.0» nelle ore scriveva 0:30:00 sopra al tempo).
     *
     * <p>L'area non si tocca ed è per questo che non è un parametro: è lei a decidere la misura, e
     * spostare un tempo in palestra vorrebbe dire un carico di 4360 kg.
     */
    public void rewrite(String label, BigDecimal value, LocalDate achievedOn) {
        if (label != null) {
            this.label = label;
        }
        if (value != null) {
            this.value = value;
        }
        if (achievedOn != null) {
            this.achievedOn = achievedOn;
        }
        // Quando è stata TOCCATA, che è ciò che la tessera mostra sotto al nome: "la data di
        // inserimento o modifica nel caso sia stata modificata". Segnata qui e non nel servizio,
        // perché è un fatto della riga e non della schermata che la riscrive.
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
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
