package app.hybrx.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.DynamicUpdate;
import java.util.UUID;

/**
 * Un blocco di una scheda che non e' di palestra: «riscaldamento 2 km», «lavoro 6 × 1.000 m a 4:38/km, recupero 90″»,
 * «Sled push 50 m» (V149, DA-FARE §37 L1, 08/10).
 *
 * <p>Un livello solo, di proposito (decisione 3 dell'08/10): un blocco non contiene blocchi. «6 × 1.000 m» si scrive
 * con le ripetizioni e il recupero fra l'una e l'altra; una piramide si scrive con un blocco per gradino.
 *
 * <p>Una distanza o un tempo, non tutti e due (il {@code CHECK} lo pretende): il ritmo a cui coprirli e' il bersaglio,
 * testo libero e corto («4:38/km», «Z2», «facile»). La stazione e' solo di Hyrox; il servizio la toglie alle altre.
 *
 * <p>Porta l'atleta della sua scheda, scritto alla nascita e mai cambiato: la chiave esterna composta
 * {@code (user_id, plan_id)} fa rifiutare al database un blocco con un atleta diverso da quello della scheda.
 * Si raggiunge solo dalla scheda ({@link TrainingPlan#getBlocks}), come gli esercizi: niente repository suo.
 *
 * <p><b>{@code @DynamicUpdate}</b> come gli esercizi della scheda: due gesti della stessa pagina sono due transazioni
 * sulla stessa riga.
 */
@Entity
@DynamicUpdate
@Table(name = "training_plan_blocks")
public class TrainingPlanBlock {

    /** Cosa fa il blocco nella seduta: decide il nome che la pagina gli da', non i numeri. */
    public enum Kind {
        WARMUP, WORK, RECOVERY, COOLDOWN
    }

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false, updatable = false)
    private TrainingPlan plan;

    @Column(name = "position", nullable = false)
    private short position;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 8)
    private Kind kind;

    @Column(name = "repeats", nullable = false)
    private short repeats = 1;

    @Column(name = "distance_m")
    private Integer distanceM;

    @Column(name = "duration_s")
    private Integer durationS;

    @Column(name = "target", length = 40)
    private String target;

    @Column(name = "recovery_s")
    private Integer recoveryS;

    @Enumerated(EnumType.STRING)
    @Column(name = "station", length = 17)
    private HyroxStation station;

    protected TrainingPlanBlock() {
        // for JPA
    }

    TrainingPlanBlock(UUID id, UUID userId, TrainingPlan plan, short position, Kind kind) {
        this.id = id;
        this.plan = plan;
        this.userId = userId;
        this.position = position;
        this.kind = kind;
    }

    /**
     * Scrive i campi del blocco, tutti insieme: il modulo li manda tutti, e il servizio li ha gia' letti e controllati
     * ({@code TrainingPlanService}). Un vuoto qui e' un «non c'e'», detto dall'atleta.
     */
    public void update(Kind kind, short repeats, Integer distanceM, Integer durationS, String target,
            Integer recoveryS, HyroxStation station) {
        this.kind = kind;
        this.repeats = repeats;
        this.distanceM = distanceM;
        this.durationS = durationS;
        this.target = target;
        this.recoveryS = recoveryS;
        this.station = station;
    }

    /** La scheda non e' piu' di Hyrox: la stazione non vuol dire piu' niente. */
    void forgetStation() {
        this.station = null;
    }

    void moveTo(short position) {
        this.position = position;
    }

    public UUID getId() {
        return id;
    }

    public short getPosition() {
        return position;
    }

    public Kind getKind() {
        return kind;
    }

    public short getRepeats() {
        return repeats;
    }

    public Integer getDistanceM() {
        return distanceM;
    }

    public Integer getDurationS() {
        return durationS;
    }

    public String getTarget() {
        return target;
    }

    public Integer getRecoveryS() {
        return recoveryS;
    }

    public HyroxStation getStation() {
        return station;
    }
}
