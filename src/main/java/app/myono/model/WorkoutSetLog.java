package app.myono.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.hibernate.annotations.DynamicUpdate;

/**
 * One set as it was actually trained, next to what the template said it should be.
 *
 * <p>The {@code planned*} columns are a snapshot taken once, when the athlete pressed "Esegui": a
 * copy of {@link TrainingPlanSet}'s reps, weight and rest at that moment, frozen from then on. The
 * plain columns are what actually happened, and start out equal to the snapshot — the tracker does
 * not begin with blank fields, it begins with the plan, ready to be changed where reality differs.
 *
 * <p><b>Tranne il carico previsto quando l'atleta rifiuta l'aumento del coach</b> ({@link #shiftLoad}): l'aumento
 * si applica a «Esegui», prima che la riga esista, e «Tieni il precedente» lo toglie dopo. Con la colonna
 * {@code updatable = false} Hibernate la lasciava fuori dall'UPDATE senza dire niente, e la serie restava con 60 fatti
 * contro 62,5 previsti: accesa come scostata, «Rimetti» la riportava a 62,5 e l'avviso del dolore la leggeva come già
 * alleggerita (06/10, {@code ADeclinedRaiseIsWrittenIT}).
 *
 * <p>{@link #isDeviated()} is therefore a comparison of two columns on the same row, not a join
 * back to a template that may since have been edited or deleted. That is the point of copying
 * rather than referencing: the plan can change shape next week without rewriting what this session
 * says was done today.
 *
 * <p><b>{@code @DynamicUpdate}: un salvataggio scrive le colonne che ha cambiato, non la riga
 * intera</b> - la spunta persa (26/09). Scrivo il carico e tocco subito la spunta senza uscire dal
 * campo: partono due salvataggi della stessa carta nello stesso istante, l'uscita dal campo e la
 * spunta. Quello del campo leggeva la serie prima che la spunta fosse scritta e la riscriveva intera
 * un attimo dopo, con {@code completed} com'era quando l'aveva letta: a schermo spuntata, nel
 * database no (7 prove su 30 a 390, 11 a 360). Adesso il campo scrive il carico che ha cambiato, e
 * la spunta la scrive soltanto chi la cambia. {@code ATickIsNotLostToTheFieldLeftIT} intreccia le due
 * transazioni su PostgreSQL.
 */
@Entity
@DynamicUpdate
@Table(name = "workout_set_logs")
public class WorkoutSetLog {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exercise_note_id", nullable = false, updatable = false)
    private WorkoutExerciseLog exerciseLog;

    @Column(name = "position", nullable = false)
    private short position;

    @Column(name = "planned_reps", length = 20, updatable = false)
    private String plannedReps;

    @Column(name = "planned_weight_kg", precision = 6, scale = 2)
    private BigDecimal plannedWeightKg;

    @Column(name = "planned_rest_seconds", updatable = false)
    private Short plannedRestSeconds;

    /** The longer end of the planned rest when the schedule wrote a range, «90/120» (V191, 01/11); null otherwise. */
    @Column(name = "planned_rest_up_to_seconds", updatable = false)
    private Short plannedRestUpToSeconds;

    @Column(name = "reps", length = 20)
    private String reps;

    @Column(name = "weight_kg", precision = 6, scale = 2)
    private BigDecimal weightKg;

    @Column(name = "rest_seconds")
    private Short restSeconds;

    @Column(name = "completed", nullable = false)
    private boolean completed;

    /** One side done, on an exercise done one arm or one leg at a time (V280): the first ticked, whichever arm it was. */
    @Column(name = "left_done", nullable = false)
    private boolean leftDone;

    /** The other side done (V280). */
    @Column(name = "right_done", nullable = false)
    private boolean rightDone;

    /**
     * When the set was ticked, null when it is not: the end of a workout nobody closed is the last
     * of these (S-080, V118).
     */
    @Column(name = "completed_at")
    private Instant completedAt;

    /**
     * Aggiunta durante la seduta con «+ Aggiungi serie», e non copiata dalla scheda (V125). Le colonne
     * del piano non bastano a dirlo: una serie della scheda lasciata vuota le ha vuote anche lei. E' cio'
     * che fa comparire «Memorizza per prossime sedute» sotto un esercizio della scheda, e cio' che
     * l'allenamento finito aggiunge alla scheda quando la spunta c'e'.
     */
    @Column(name = "added_during_session", nullable = false, updatable = false)
    private boolean addedDuringSession;

    protected WorkoutSetLog() {
        // for JPA
    }

    /** Copies a template set into a fresh log row: planned and actual start out identical. */
    WorkoutSetLog(UUID id, WorkoutExerciseLog exerciseLog, short position,
            String reps, BigDecimal weightKg, Short restSeconds) {
        this(id, exerciseLog, position, reps, weightKg, restSeconds, true);
    }

    /**
     * One log row, and whether the figures given are also what was planned.
     *
     * <p>They are, for a set copied from the schedule when the workout starts. They are not for a set
     * added during the workout: nobody planned it, so there is nothing for it to have deviated from.
     * Seeding the planned columns from what was just done would print "PIANO 12 × 15 kg" under an
     * exercise the schedule has never heard of — reported from a phone, and it is worse than untidy:
     * {@link #isDeviated} would then read every added set as performed exactly to plan.
     */
    WorkoutSetLog(UUID id, WorkoutExerciseLog exerciseLog, short position,
            String reps, BigDecimal weightKg, Short restSeconds, boolean fromPlan) {
        this.id = id;
        this.exerciseLog = exerciseLog;
        this.position = position;
        this.addedDuringSession = !fromPlan;
        if (fromPlan) {
            this.plannedReps = reps;
            this.plannedWeightKg = weightKg;
            this.plannedRestSeconds = restSeconds;
        }
        this.reps = reps;
        this.weightKg = weightKg;
        this.restSeconds = restSeconds;
    }

    /** Records what the athlete actually did for this set. */
    public void update(String reps, BigDecimal weightKg, Short restSeconds) {
        this.reps = reps;
        this.weightKg = weightKg;
        this.restSeconds = restSeconds;
    }

    /** Flips the tick. One action for both directions, because a mis-tap must be undoable. */
    public void toggle() {
        this.completed = !this.completed;
        this.completedAt = completed ? Instant.now() : null;
        sidesFollowTheTick();
    }

    /**
     * One tap on a set done one arm or one leg at a time (28/12, Davide: «una sola spunta divisa in due [...] ogni tocco ne
     * riempie mezza»): the first fills a half, the second the other and the set is done, a third empties both, because a
     * mis-tap must be undoable. The last half concludes the exercise like the tick of a set on both sides.
     */
    public void toggleHalf() {
        if (leftDone && rightDone) {
            leftDone = false;
            rightDone = false;
        } else if (leftDone) {
            rightDone = true;
        } else {
            leftDone = true;
        }
        boolean both = leftDone && rightDone;
        if (both != completed) {
            completed = both;
            completedAt = completed ? Instant.now() : null;
        }
    }

    /** Both sides as the set's own tick says: switching «Braccio singolo» on or off leaves a done set done. */
    void sidesFollowTheTick() {
        leftDone = completed;
        rightDone = completed;
    }

    public boolean isLeftDone() {
        return leftDone;
    }

    public boolean isRightDone() {
        return rightDone;
    }

    /**
     * Il carico del test di forza su una serie che non ne aveva (26/11, Luca: la proposta A): il previsto diventa quello del
     * test, e anche il fatto se l'atleta non ne aveva scritto uno.
     */
    void loadFromTest(BigDecimal kg) {
        if (plannedWeightKg != null || kg == null) {
            return;
        }
        plannedWeightKg = kg;
        if (weightKg == null) {
            weightKg = kg;
        }
    }

    /**
     * Shifts this set's planned load by {@code delta}, carrying the actual with it while the athlete
     * has not yet changed it themselves. Used to apply and to undo the coach's suggested increase:
     * a positive delta at start, a negative one on a decline. A set with no planned weight — a
     * bodyweight movement — is left alone, and the result is floored at zero so an undo cannot go
     * negative.
     */
    void shiftLoad(BigDecimal delta) {
        if (plannedWeightKg == null || delta == null) {
            return;
        }
        boolean actualUntouched = equalWeight(weightKg, plannedWeightKg);
        plannedWeightKg = plannedWeightKg.add(delta).max(BigDecimal.ZERO);
        if (actualUntouched) {
            this.weightKg = plannedWeightKg;
        }
    }

    /**
     * Lo scarico accettato (01/12): una serie da fare, con il carico ancora quello previsto, prende il carico leggero come
     * previsto e come carico. Una serie fatta, o con un carico scritto dall'atleta, resta com'è.
     */
    void lightenTo(BigDecimal load) {
        if (completed || plannedWeightKg == null || load == null || !equalWeight(weightKg, plannedWeightKg)) {
            return;
        }
        this.plannedWeightKg = load;
        this.weightKg = load;
    }

    /**
     * Il carico più leggero del dolore (lotto 2, 06/10), solo su una serie non spuntata il cui peso è ancora quello
     * previsto: arrotondato in giù al mezzo chilo, il disco più piccolo. Una serie senza peso previsto resta com'è.
     */
    void easeTo(BigDecimal keeps) {
        if (completed || plannedWeightKg == null || keeps == null || !equalWeight(weightKg, plannedWeightKg)) {
            return;
        }
        BigDecimal eased = easedLoad(plannedWeightKg, keeps);
        if (eased != null) {
            this.weightKg = eased;
        }
    }

    /**
     * Il carico alleggerito: {@code keeps} del previsto, in giù al mezzo chilo. Null quando non resta niente. Uno solo,
     * per il tasto «Abbassa» e per la frase che lo propone: due conti scritti due volte direbbero due numeri.
     */
    public static BigDecimal easedLoad(BigDecimal planned, BigDecimal keeps) {
        if (planned == null || keeps == null) {
            return null;
        }
        BigDecimal eased = planned.multiply(keeps).multiply(BigDecimal.TWO)
                .setScale(0, java.math.RoundingMode.FLOOR).divide(BigDecimal.TWO, 1, java.math.RoundingMode.UNNECESSARY);
        return eased.signum() > 0 ? eased : null;
    }

    /**
     * Le ripetizioni alleggerite di una serie a corpo libero (06/11, Davide: «-3 rep»): {@code keeps} delle previste, in
     * giù, almeno una. Vuoto quando le previste non sono un numero intero («8-10», «max») o non scendono.
     */
    public static java.util.Optional<Integer> easedReps(String planned, BigDecimal keeps) {
        if (planned == null || keeps == null || !planned.strip().matches("\\d{1,3}")) {
            return java.util.Optional.empty();
        }
        int reps = Integer.parseInt(planned.strip());
        int eased = Math.max(1, BigDecimal.valueOf(reps).multiply(keeps).setScale(0, java.math.RoundingMode.FLOOR)
                .intValue());
        return eased < reps ? java.util.Optional.of(eased) : java.util.Optional.empty();
    }

    /**
     * «Abbassa» su una serie a corpo libero: le ripetizioni da fare passano a quelle alleggerite, se sono ancora quelle
     * previste. Una serie fatta è successa, e un numero scritto a mano è una scelta sua.
     */
    void easeRepsTo(BigDecimal keeps) {
        if (completed || reps == null || !reps.equals(plannedReps)) {
            return;
        }
        easedReps(plannedReps, keeps).ifPresent(eased -> this.reps = String.valueOf(eased));
    }

    /**
     * «Abbassa» su una serie senza chili nella scheda (06/11): il carico alleggerito dall'ultima volta, se la serie da fare
     * non ne ha ancora uno scritto.
     */
    void fillEased(BigDecimal kg) {
        if (!completed && plannedWeightKg == null && weightKg == null && kg != null) {
            this.weightKg = kg;
        }
    }

    /**
     * Svuota il peso di una serie non ancora fatta, perché l'esercizio è stato sostituito: il peso
     * della scheda era per l'esercizio di prima. Una serie già spuntata resta com'è, è successa.
     */
    void forgetWeight() {
        if (!completed) {
            this.weightKg = null;
        }
    }

    /** Il contrario, tornando all'esercizio della scheda: il peso previsto dove non c'è niente. */
    void restorePlannedWeight() {
        if (!completed && weightKg == null) {
            this.weightKg = plannedWeightKg;
        }
    }

    /**
     * Tornando all'esercizio della scheda: una serie non ancora fatta riprende ripetizioni, carico e recupero previsti,
     * cancellando quelli scritti per l'esercizio di oggi (08/10). Una serie spuntata è successa e resta com'è.
     */
    void restorePlannedFigures() {
        if (!completed) {
            this.reps = plannedReps;
            this.weightKg = plannedWeightKg;
            this.restSeconds = plannedRestSeconds;
        }
    }

    /** Whether what actually happened differs from what the template said it would be. */
    public boolean isDeviated() {
        return !app.myono.dto.PlannedRange.holds(plannedReps, reps)
                || !equalWeight(weightKg, plannedWeightKg)
                || !app.myono.dto.PlannedRange.holds(plannedRestSeconds, plannedRestUpToSeconds, restSeconds);
    }

    /**
     * {@link BigDecimal#equals} treats 10.0 and 10.00 as different, which is exactly the kind of
     * difference a database round-trip introduces and an athlete never asked for.
     */
    private static boolean equalWeight(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) {
            return a == b;
        }
        return a.compareTo(b) == 0;
    }

    public UUID getId() {
        return id;
    }

    public short getPosition() {
        return position;
    }

    public String getPlannedReps() {
        return plannedReps;
    }

    public BigDecimal getPlannedWeightKg() {
        return plannedWeightKg;
    }

    public Short getPlannedRestSeconds() {
        return plannedRestSeconds;
    }

    public Short getPlannedRestUpToSeconds() {
        return plannedRestUpToSeconds;
    }

    /** The planned rest's longer end, copied from the schedule with the rest, before the row is written. */
    void planUpTo(Short upTo) {
        this.plannedRestUpToSeconds = plannedRestSeconds == null || upTo == null || upTo <= plannedRestSeconds
                ? null : upTo;
    }

    public String getReps() {
        return reps;
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public Short getRestSeconds() {
        return restSeconds;
    }

    public boolean isAddedDuringSession() {
        return addedDuringSession;
    }

    public boolean isCompleted() {
        return completed;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
