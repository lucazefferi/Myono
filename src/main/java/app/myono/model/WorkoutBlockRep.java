package app.myono.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.DynamicUpdate;

/**
 * Una ripetuta di un blocco, com'e' andata (V154, 09/10): il gemello di {@link WorkoutSetLog}. Il suo piano e' la serie
 * della scheda da cui viene, copiata a «Esegui» (V157): i metri o il tempo, il passo, il recupero; null sulle ripetute di
 * prima di V157 e su quelle aggiunte in seduta, che prendono il piano del blocco ({@link WorkoutBlockLog}). Accanto il
 * tempo, la distanza (su un blocco a tempo), il recupero dopo, e la spunta con l'ora in cui e' stata messa - la seduta
 * dimenticata aperta si chiude dopo l'ultima, come per le serie (V118).
 *
 * <p>{@code @DynamicUpdate}: l'uscita da un campo e la spunta della stessa riga partono insieme, e una riga riscritta
 * intera rimetterebbe la spunta com'era quando l'aveva letta (la spunta persa del 26/09, {@code src/main/java/CLAUDE.md}).
 */
@Entity
@DynamicUpdate
@Table(name = "workout_block_reps")
public class WorkoutBlockRep {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "block_id", nullable = false, updatable = false)
    private WorkoutBlockLog block;

    @Column(name = "position", nullable = false, updatable = false)
    private short position;

    @Column(name = "time_s")
    private Integer timeS;

    @Column(name = "distance_m")
    private Integer distanceM;

    @Column(name = "recovery_s")
    private Integer recoveryS;

    @Column(name = "completed", nullable = false)
    private boolean completed;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "added_during_session", nullable = false, updatable = false)
    private boolean addedDuringSession;

    /** Il giro dell'orologio da cui viene il tempo (V156): «G4» accanto alla ripetuta. Null se l'ha scritto l'atleta. */
    @Column(name = "from_lap")
    private Short fromLap;

    /** I giri di un AMRAP (V273), o null. */
    @Column(name = "rounds")
    private Short rounds;

    /**
     * Se i numeri li ha misurati il telefono, con le ripetute dal vivo (V160, lotto 2): un giro dell'orologio li sostituisce
     * ({@link #fillFromLap}), perche' l'orologio misura meglio. Si toglie quando l'orologio ha dato il suo tempo.
     */
    @Column(name = "from_phone", nullable = false)
    private boolean fromPhone;

    @Column(name = "plan_distance_m", updatable = false)
    private Integer planDistanceM;

    @Column(name = "plan_duration_s", updatable = false)
    private Integer planDurationS;

    @Column(name = "plan_target", length = 40, updatable = false)
    private String planTarget;

    @Column(name = "plan_recovery_s", updatable = false)
    private Integer planRecoveryS;

    /** I metri del recupero della sua serie, quando la scheda lo misura a distanza (V179). */
    @Column(name = "plan_recovery_m", updatable = false)
    private Integer planRecoveryM;

    /** Le ripetizioni e i chili del piano della sua serie (V272): una stazione o un movimento di un WOD. */
    @Column(name = "plan_reps", updatable = false)
    private Short planReps;

    @Column(name = "plan_weight_kg", precision = 6, scale = 2, updatable = false)
    private java.math.BigDecimal planWeightKg;

    protected WorkoutBlockRep() {
        // for JPA
    }

    WorkoutBlockRep(UUID id, WorkoutBlockLog block, short position, boolean addedDuringSession) {
        this.id = id;
        this.block = block;
        this.position = position;
        this.addedDuringSession = addedDuringSession;
    }

    /** Il piano della sua serie, alla nascita: non cambia piu', come il piano del blocco. */
    void planned(TrainingPlanBlock.SetPlan plan) {
        this.planDistanceM = plan.distanceM();
        this.planDurationS = plan.durationS();
        this.planTarget = plan.target();
        this.planRecoveryS = plan.recoveryS();
        this.planRecoveryM = plan.recoveryM();
        this.planReps = plan.reps() == null ? null : plan.reps().shortValue();
        this.planWeightKg = plan.weightKg();
    }

    /** Il piano della sua serie, o null quando non ne ha uno suo (prima di V157, o aggiunta in seduta). */
    public TrainingPlanBlock.SetPlan getPlan() {
        TrainingPlanBlock.SetPlan plan = new TrainingPlanBlock.SetPlan(planDistanceM, planDurationS, planTarget,
                planRecoveryS, planRecoveryM, null, planReps == null ? null : planReps.intValue(), planWeightKg);
        return plan.isEmpty() ? null : plan;
    }

    /** Quello che l'atleta ha scritto: un vuoto e' «non l'ha detto», e si scrive vuoto. */
    public void update(Integer timeS, Integer distanceM, Integer recoveryS) {
        this.timeS = timeS;
        this.distanceM = distanceM;
        this.recoveryS = recoveryS;
    }

    /**
     * I giri di un AMRAP fatti dal vivo con «Giro completato» (V273, 04/12): sulla finestra, e sui blocchi del giro, che non si
     * eseguono uno per uno e sono fatti quanto i giri. Null fuori da un AMRAP.
     */
    public void roundsDone(int rounds) {
        this.rounds = (short) Math.max(0, Math.min(999, rounds));
        this.completed = true;
        this.completedAt = this.completedAt == null ? Instant.now() : this.completedAt;
    }

    public Integer getRounds() {
        return rounds == null ? null : rounds.intValue();
    }

    /**
     * Quello che il telefono ha misurato con le ripetute dal vivo (V160, lotto 2, 12/10): il tempo, i metri del GPS e il
     * recupero, e la spunta se la serie e' stata corsa. Una serie non arrivata (STOP prima) resta vuota e senza spunta.
     *
     * @param timeS     i secondi della serie, o null se non e' stata corsa
     * @param distanceM i metri del GPS, o null senza GPS
     * @param recoveryS i secondi del recupero dopo, o null
     */
    public void measuredByPhone(Integer timeS, Integer distanceM, Integer recoveryS) {
        this.timeS = timeS;
        this.distanceM = distanceM;
        this.recoveryS = recoveryS;
        this.fromPhone = timeS != null;
        this.completed = timeS != null;
        this.completedAt = timeS != null ? Instant.now() : null;
    }

    /**
     * I giri dell'orologio (V156, 09/10): riempiono quello che l'atleta non ha scritto - il tempo, la distanza su un blocco
     * a tempo, il recupero - e spuntano la ripetuta, che l'orologio dice fatta. Quello scritto resta: Luca, «i tempi
     * scritti restano». Il giro si ricorda solo quando ha dato il tempo. Quello misurato dal telefono (V160) invece lo
     * sostituiscono: l'orologio vince sul telefono, come su ogni numero di una seduta dell'app.
     *
     * @return se qualcosa e' cambiato: rifatto con gli stessi giri, niente
     */
    public boolean fillFromLap(int lap, Integer timeS, Integer distanceM, Integer recoveryS) {
        boolean changed = false;
        boolean phone = fromPhone;
        if ((this.timeS == null || phone) && timeS != null && !timeS.equals(this.timeS)) {
            this.timeS = timeS;
            this.fromLap = (short) lap;
            this.fromPhone = false;
            changed = true;
        }
        if ((this.distanceM == null || phone) && distanceM != null && !distanceM.equals(this.distanceM)) {
            this.distanceM = distanceM;
            changed = true;
        } else if (phone && distanceM == null && this.distanceM != null && planDistanceM != null && timeS != null) {
            // Una serie a metri: il giro da' il tempo e non i metri (sono quelli della serie). Tenere i metri del GPS del
            // telefono faceva un passo col tempo dell'orologio e i metri del telefono (scan del lotto 2).
            this.distanceM = null;
            changed = true;
        }
        if ((this.recoveryS == null || phone) && recoveryS != null && !recoveryS.equals(this.recoveryS)) {
            this.recoveryS = recoveryS;
            changed = true;
        }
        if (!completed) {
            completed = true;
            completedAt = Instant.now();
            changed = true;
        }
        return changed;
    }

    /** Mette o toglie la spunta, con l'ora: un tocco sbagliato si deve poter togliere. */
    public void toggle() {
        completed = !completed;
        completedAt = completed ? Instant.now() : null;
    }

    public UUID getId() {
        return id;
    }

    public short getPosition() {
        return position;
    }

    public Integer getTimeS() {
        return timeS;
    }

    public Integer getDistanceM() {
        return distanceM;
    }

    public Integer getRecoveryS() {
        return recoveryS;
    }

    public boolean isCompleted() {
        return completed;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public Short getFromLap() {
        return fromLap;
    }

    public boolean isFromPhone() {
        return fromPhone;
    }

    public boolean isAddedDuringSession() {
        return addedDuringSession;
    }
}
