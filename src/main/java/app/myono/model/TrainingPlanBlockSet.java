package app.myono.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * Una serie di un blocco di una scheda degli altri sport (V157, 09/10): la sua misura - i metri o il tempo, secondo le
 * pastiglie del blocco - il suo passo e il suo recupero: i secondi o i metri, e come si fa (V179, la riga «REC» sotto la
 * serie). Luca: <i>«potrei avere due serie dello stesso blocco e voler fare recupero o avere un passo o una distanza
 * diversa»</i>.
 *
 * <p>Il gemello di {@link TrainingPlanSet} per i blocchi. Porta l'atleta del suo blocco, scritto alla nascita e mai
 * cambiato: la chiave esterna composta {@code (user_id, block_id)} fa rifiutare al database una serie con un atleta
 * diverso. Si raggiunge solo dal blocco ({@link TrainingPlanBlock#getSets}).
 */
@Entity
@Table(name = "training_plan_block_sets")
public class TrainingPlanBlockSet {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "block_id", nullable = false, updatable = false)
    private TrainingPlanBlock block;

    @Column(name = "position", nullable = false)
    private short position;

    @Column(name = "distance_m")
    private Integer distanceM;

    @Column(name = "duration_s")
    private Integer durationS;

    @Column(name = "target", length = 40)
    private String target;

    @Column(name = "recovery_s")
    private Integer recoveryS;

    @Column(name = "recovery_m")
    private Integer recoveryM;

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "recovery_mode", length = 8)
    private TrainingPlanBlock.Recovery recoveryMode;

    /** Le ripetizioni (V272): una stazione o un movimento che si contano, «50» wall ball. Null per la corsa. */
    @Column(name = "reps")
    private Short reps;

    /** I chili (V272): il carico della slitta, della palla, dei manubri. Null senza carico. */
    @Column(name = "weight_kg", precision = 6, scale = 2)
    private java.math.BigDecimal weightKg;

    protected TrainingPlanBlockSet() {
        // for JPA
    }

    TrainingPlanBlockSet(UUID id, UUID userId, TrainingPlanBlock block, short position) {
        this.id = id;
        this.userId = userId;
        this.block = block;
        this.position = position;
    }

    /** Scrive la serie come il blocco l'ha letta ({@link TrainingPlanBlock#writeSets}). */
    void update(TrainingPlanBlock.SetPlan plan) {
        this.distanceM = plan.distanceM();
        this.durationS = plan.durationS();
        this.target = plan.target();
        this.recoveryS = plan.recoveryS();
        this.recoveryM = plan.recoveryM();
        this.recoveryMode = plan.recoveryMode();
        this.reps = plan.reps() == null ? null : plan.reps().shortValue();
        this.weightKg = plan.weightKg();
    }

    public UUID getId() {
        return id;
    }

    public short getPosition() {
        return position;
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

    public Integer getRecoveryM() {
        return recoveryM;
    }

    public TrainingPlanBlock.Recovery getRecoveryMode() {
        return recoveryMode;
    }

    public Integer getReps() {
        return reps == null ? null : reps.intValue();
    }

    public java.math.BigDecimal getWeightKg() {
        return weightKg;
    }

    /** La serie come piano: quello che la seduta copia a «Esegui» e la pagina rimette nei campi. */
    public TrainingPlanBlock.SetPlan plan() {
        return new TrainingPlanBlock.SetPlan(distanceM, durationS, target, recoveryS, recoveryM, recoveryMode, getReps(),
                weightKg);
    }
}
