package app.hybrx.model;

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

    @Column(name = "plan_distance_m", updatable = false)
    private Integer planDistanceM;

    @Column(name = "plan_duration_s", updatable = false)
    private Integer planDurationS;

    @Column(name = "plan_target", length = 40, updatable = false)
    private String planTarget;

    @Column(name = "plan_recovery_s", updatable = false)
    private Integer planRecoveryS;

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
    }

    /** Il piano della sua serie, o null quando non ne ha uno suo (prima di V157, o aggiunta in seduta). */
    public TrainingPlanBlock.SetPlan getPlan() {
        TrainingPlanBlock.SetPlan plan = new TrainingPlanBlock.SetPlan(planDistanceM, planDurationS, planTarget,
                planRecoveryS);
        return plan.isEmpty() ? null : plan;
    }

    /** Quello che l'atleta ha scritto: un vuoto e' «non l'ha detto», e si scrive vuoto. */
    public void update(Integer timeS, Integer distanceM, Integer recoveryS) {
        this.timeS = timeS;
        this.distanceM = distanceM;
        this.recoveryS = recoveryS;
    }

    /**
     * I giri dell'orologio (V156, 09/10): riempiono quello che l'atleta non ha scritto - il tempo, la distanza su un blocco
     * a tempo, il recupero - e spuntano la ripetuta, che l'orologio dice fatta. Quello scritto resta: Luca, «i tempi
     * scritti restano». Il giro si ricorda solo quando ha dato il tempo.
     *
     * @return se qualcosa e' cambiato: rifatto con gli stessi giri, niente
     */
    public boolean fillFromLap(int lap, Integer timeS, Integer distanceM, Integer recoveryS) {
        boolean changed = false;
        if (this.timeS == null && timeS != null) {
            this.timeS = timeS;
            this.fromLap = (short) lap;
            changed = true;
        }
        if (this.distanceM == null && distanceM != null) {
            this.distanceM = distanceM;
            changed = true;
        }
        if (this.recoveryS == null && recoveryS != null) {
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

    public boolean isAddedDuringSession() {
        return addedDuringSession;
    }
}
