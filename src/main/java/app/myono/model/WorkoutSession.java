package app.myono.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * One workout as it was actually trained, from "Esegui Scheda" to "Termina Allenamento".
 *
 * <p>Where a {@link TrainingPlan} is what the athlete intends to do, this is what happened: it has
 * a start time, may have an end time, and is never edited into a different shape after the fact —
 * only its logged sets, notes and tick marks change while it stays open.
 *
 * <p>One aggregate, same reasoning as {@code TrainingPlan}: exercises and sets have no repository
 * of their own and are reached only through the session, loaded by {@code (id, userId)}, so the
 * tenant is checked once at the root and everything below it is necessarily the caller's.
 *
 * <p>{@code planId} and {@code planName} point at the template this session was started from, but
 * {@code planId} is {@code ON DELETE SET NULL}: removing or renaming the plan afterwards must not
 * rewrite what this session says was followed that day.
 *
 * <p>Senza scheda ({@code planId} nullo) sono la corsa dal vivo e, dal 14/11, la «Palestra libera»: una seduta di palestra
 * vuota, che a «Termina» può diventare la prima di una scheda scritta da lei. E' l'unico modo in cui {@code planId} e
 * {@code planName} cambiano - da niente a una scheda, una volta, finche' la seduta e' aperta - e non passa da qui: e' un
 * {@code UPDATE} suo ({@code WorkoutSessionRepository.adoptPlan}), e le due colonne restano {@code updatable = false},
 * perche' ogni altro salvataggio della seduta riscrive la riga com'era quando l'ha letta.
 */
@Entity
@Table(name = "workout_sessions")
public class WorkoutSession {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "plan_id", updatable = false)
    private UUID planId;

    @Column(name = "plan_name", nullable = false, length = 120, updatable = false)
    private String planName;

    /**
     * Lo sport della seduta (V154, 09/10): la palestra, o lo sport di una scheda a blocchi. Decide quale tracker si
     * disegna e con quale sport la seduta finita entra nello storico, nella settimana e nella seduta programmata che
     * chiude ({@code InAppWorkoutHistory}). Fino al 09/10 il tracker era solo della palestra, e ogni seduta era STRENGTH.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "sport", nullable = false, length = 10, updatable = false)
    private SportType sport = SportType.STRENGTH;

    /**
     * Partita nella settimana di scarico di un piano, sulla seduta di una scheda dell'atleta (V195, 03/11): i carichi sono
     * stati proposti più leggeri, il tracker lo dice in cima, la scheda non si riscrive con quei carichi e la progressione
     * non impara da lei ({@code WorkoutSessionService}).
     */
    @Column(name = "lighter", nullable = false)
    private boolean lighter;

    /**
     * When the training actually happened.
     *
     * <p>Defaulted to now, because most sessions are tracked while they are being done, and no
     * longer {@code updatable = false}. Reported: a Friday gym session logged on the Sunday was
     * recorded as Sunday's, because the only thing this could ever mean was "when the athlete
     * pressed start". There was no way to say otherwise, so the week, the volume, the readiness
     * figure and every sentence the coach wrote about them were all wrong together.
     *
     * <p>See {@link #moveTo(Instant)} for why moving it moves the finish with it.
     */
    @Column(name = "started_at", nullable = false)
    private Instant startedAt = Instant.now();

    @Column(name = "finished_at")
    private Instant finishedAt;

    /**
     * How long the athlete says it lasted, in minutes, for a workout written up afterwards; null
     * when the clock is right (Davide, 25/09, S-080: «l'atleta scrive la durata totale, e la stima
     * parte da quella»). Written only while the session is open, read when it closes.
     */
    @Column(name = "stated_minutes")
    private Short statedMinutes;

    /**
     * I totali di una seduta registrata dal vivo (V158, 10/10: corsa, trail e bici con il GPS del telefono), nulli su ogni
     * altra. Arrivano dal telefono con «Salva allenamento», controllati dal server ({@code LiveWorkoutService}), e non
     * cambiano piu': la seduta nasce finita. La posizione non c'e', di proposito: al server arrivano solo numeri.
     *
     * <p>{@code movingS} e' il tempo senza le pause, e non nullo e' il segno di una seduta dal vivo; la durata resta fra
     * inizio e fine. {@code distanceM} e' nullo quando il GPS non c'era (solo il tempo); {@code clientKey} e' la chiave del
     * telefono, che fa di un doppio «Salva» una seduta sola.
     */
    @Column(name = "distance_m", updatable = false)
    private Integer distanceM;

    @Column(name = "moving_s", updatable = false)
    private Integer movingS;

    @Column(name = "pauses", updatable = false)
    private Short pauses;

    @Column(name = "client_key", updatable = false)
    private UUID clientKey;

    /**
     * Se {@code distanceM} l'ha scritta l'atleta - i km del tapis roulant, dei rulli, della cyclette - e non l'ha misurata
     * il GPS (V159, lotto 1b, 10/10): la seduta salvata dice «Km scritti a mano», e i record li contano come scritti a mano.
     */
    @Column(name = "distance_typed", updatable = false, nullable = false)
    private boolean distanceTyped;

    @Column(name = "notes", length = 2000)
    private String notes;

    @Column(name = "ai_summary")
    private String aiSummary;

    /**
     * Loaded in batches, which is the difference between a page that opens and one that crawls.
     *
     * <p>An eager collection with no batching is fetched with its own query per parent: the workout
     * history, showing twelve sessions of six exercises, issued 88 queries - one for the sessions,
     * twelve for their exercise lists, and seventy-two for the sets. On a laptop with the database
     * on localhost that is 0.2 s and invisible; on a platform where the application and the database
     * are separate services, every one of those is a network round trip, and the page takes the best
     * part of a second doing nothing but waiting.
     *
     * <p>@BatchSize collapses them into an IN clause per level, so the same page costs three queries
     * instead of 88, and it keeps working as the athlete's history grows. Chosen over a join fetch
     * because it needs no query rewritten and applies to every path that loads this object - the
     * dashboard card as much as the list page.
     */
    @OneToMany(mappedBy = "session", cascade = CascadeType.ALL, orphanRemoval = true,
            fetch = FetchType.EAGER)
    @OrderBy("position ASC")
    @BatchSize(size = 50)
    private List<WorkoutExerciseLog> exercises = new ArrayList<>();

    /**
     * I blocchi di una seduta a blocchi (V154); vuoto per la palestra. Pigri, a differenza degli esercizi: le letture
     * delle sedute di palestra - lo storico, il coach, i record - non li toccano, e non pagano una query per niente.
     */
    @OneToMany(mappedBy = "session", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("position ASC")
    @BatchSize(size = 50)
    private List<WorkoutBlockLog> blocks = new ArrayList<>();

    protected WorkoutSession() {
        // for JPA
    }

    public WorkoutSession(UUID id, UUID userId, UUID planId, String planName) {
        this(id, userId, planId, planName, SportType.STRENGTH);
    }

    /** Una seduta di questo sport: la palestra, o lo sport della scheda a blocchi da cui parte. */
    public WorkoutSession(UUID id, UUID userId, UUID planId, String planName, SportType sport) {
        this.id = id;
        this.userId = userId;
        this.planId = planId;
        this.planName = planName;
        this.sport = sport;
    }

    /**
     * La segna di scarico, con i carichi più leggeri. Fino al 01/12 la segnava «Esegui», prima del primo salvataggio; da allora
     * l'atleta, con «Abbassa» sotto la proposta dello scarico (Luca: «Scarico deve essere una proposta»).
     */
    public void startLighter() {
        this.lighter = true;
    }

    /** Se è partita nella settimana di scarico, con i carichi più leggeri (V195). */
    public boolean isLighter() {
        return lighter;
    }

    /**
     * I numeri di una seduta registrata dal vivo, gia' controllati dal server; {@code distanceM} nullo senza GPS e senza
     * km scritti a mano, {@code distanceTyped} vero quando li ha scritti l'atleta.
     */
    public record Live(Instant startedAt, Instant finishedAt, int movingS, Integer distanceM, int pauses,
            UUID clientKey, boolean distanceTyped) {
    }

    /**
     * Una seduta registrata dal vivo (V158), che nasce finita: «Salva allenamento» arriva dopo STOP, e niente si salva da
     * solo (Luca, 10/10). Senza scheda, e con il nome dello sport ({@code LiveWorkoutService}).
     */
    public static WorkoutSession recordedLive(UUID id, UUID userId, SportType sport, String name, Live live) {
        return recordedLive(id, userId, sport, name, null, live);
    }

    /**
     * Una seduta registrata dal vivo da una scheda: le ripetute dal vivo (lotto 2, 12/10), con il nome e l'id della scheda;
     * i blocchi li copia {@link #copyBlocksFrom}, e i numeri delle serie {@link WorkoutBlockRep#measuredByPhone}.
     */
    public static WorkoutSession recordedLive(UUID id, UUID userId, SportType sport, String name, UUID planId,
            Live live) {
        WorkoutSession session = new WorkoutSession(id, userId, planId, name, sport);
        session.startedAt = live.startedAt();
        session.finishedAt = live.finishedAt();
        session.movingS = live.movingS();
        session.distanceM = live.distanceM();
        session.pauses = (short) live.pauses();
        session.clientKey = live.clientKey();
        session.distanceTyped = live.distanceTyped();
        return session;
    }

    /**
     * Se e' una seduta registrata dal vivo: ha il suo tempo in movimento. Senza blocchi la corsa libera (lotto 1); con i
     * blocchi della scheda, le ripetute dal vivo (lotto 2).
     */
    public boolean isRecordedLive() {
        return movingS != null;
    }

    /** Un blocco in fondo, con il piano copiato dalla scheda; {@code fromPlan} falso per uno aggiunto in seduta. */
    public WorkoutBlockLog addBlock(UUID id, TrainingPlanBlock.Kind kind, Integer distanceM, Integer durationS,
            String target, Integer recoveryS, HyroxStation station, boolean fromPlan) {
        short position = (short) (blocks.stream().mapToInt(WorkoutBlockLog::getPosition).max().orElse(0) + 1);
        WorkoutBlockLog block = new WorkoutBlockLog(id, this, position, kind, distanceM, durationS, target, recoveryS,
                station, !fromPlan);
        blocks.add(block);
        return block;
    }

    /**
     * I blocchi della scheda nella seduta, con il piano copiato e una riga per serie (09/10; le serie da V157): quattro
     * serie sono quattro righe da spuntare, ognuna con il piano della sua serie scritto piccolo sopra la casella. I campi
     * partono vuoti, a differenza delle serie della palestra: il tempo di una ripetuta non c'e' finche' non la si corre.
     * La usano «Esegui» (il tracker) e le ripetute dal vivo, che poi riempiono le righe con quello che il telefono ha
     * misurato: per questo sta qui e non in uno dei due servizi.
     *
     * <p>Il blocco tiene il piano della prima serie che ne ha uno: la misura del blocco (metri o tempo) decide le caselle,
     * e il trend e i giri dell'orologio confrontano le ripetute con la distanza della loro serie. Il suo recupero - i
     * secondi o i metri, e come si fa (V179: di ogni serie) - e' quello della prima serie che ne ha uno: il tracker lo dice
     * una volta, accanto al piano del blocco.
     */
    public void copyBlocksFrom(TrainingPlan plan, java.util.function.Supplier<UUID> ids) {
        plan.getBlocks().forEach(planned -> {
            List<TrainingPlanBlock.SetPlan> sets = planned.getSets().stream().map(TrainingPlanBlockSet::plan).toList();
            TrainingPlanBlock.SetPlan first = sets.stream()
                    .filter(set -> set.distanceM() != null || set.durationS() != null).findFirst()
                    .orElse(sets.isEmpty() ? new TrainingPlanBlock.SetPlan(null, null, null, null) : sets.get(0));
            TrainingPlanBlock.SetPlan rest = sets.stream().filter(TrainingPlanBlock.SetPlan::recovers).findFirst()
                    .orElse(first);
            WorkoutBlockLog block = addBlock(ids.get(), planned.getKind(), first.distanceM(),
                    first.durationS(), first.target(), rest.recoveryS(), planned.getStation(), true);
            block.recoverBy(rest.recoveryM(), rest.recoveryMode());
            block.name(planned.getCatalogId());
            block.tell(planned.getTitle(), planned.getHow());
            for (TrainingPlanBlock.SetPlan set : sets) {
                block.addRep(ids.get(), set);
            }
        });
    }

    /** Il blocco con questo id, o niente quando e' di un'altra seduta. */
    public Optional<WorkoutBlockLog> block(UUID blockId) {
        return blocks.stream().filter(block -> block.getId().equals(blockId)).findFirst();
    }

    /**
     * I metri delle ripetute spuntate di una seduta a blocchi: quelli scritti, o la distanza della sua serie (V157), o
     * quella del blocco per una ripetuta di prima delle serie. Zero per la palestra, e per una seduta solo a tempo.
     */
    public int coveredMeters() {
        int meters = 0;
        for (WorkoutBlockLog block : blocks) {
            for (WorkoutBlockRep rep : block.getReps()) {
                if (!rep.isCompleted()) {
                    continue;
                }
                TrainingPlanBlock.SetPlan plan = rep.getPlan();
                Integer covered = rep.getDistanceM() != null ? rep.getDistanceM()
                        : plan != null ? plan.distanceM() : block.getDistanceM();
                meters += covered == null ? 0 : covered;
            }
        }
        return meters;
    }

    /**
     * Quante righe porta la seduta oltre la sua: gli esercizi e le serie, o i blocchi e le ripetute. Quello che «Esegui»
     * copia dalla scheda, contato prima di salvarlo dal tetto di {@code WorkoutStarts} (14/11).
     */
    public int rowsCopied() {
        int rows = exercises.size() + blocks.size();
        for (WorkoutExerciseLog exercise : exercises) {
            rows += exercise.getSets().size();
        }
        for (WorkoutBlockLog block : blocks) {
            rows += block.getReps().size();
        }
        return rows;
    }

    /** Se e' una seduta a blocchi: lo sport non e' la palestra. */
    public boolean usesBlocks() {
        return sport.usesBlocks();
    }

    /** Appends one exercise being tracked in this session, copied from a template exercise. */
    public WorkoutExerciseLog addExercise(UUID id, UUID planExerciseId, String exerciseName) {
        WorkoutExerciseLog exercise = new WorkoutExerciseLog(id, this, planExerciseId, nextPosition(), exerciseName);
        exercises.add(exercise);
        return exercise;
    }

    /** The exercise logged at this id, or empty when it belongs to a different session. */
    public Optional<WorkoutExerciseLog> exercise(UUID exerciseLogId) {
        return exercises.stream().filter(e -> e.getId().equals(exerciseLogId)).findFirst();
    }

    /**
     * Removes an exercise added during this workout.
     *
     * <p>Only an added one. A planned exercise stays even when it is skipped, because "planned and
     * not done" is information the coach reads and removing it would make a half-finished workout
     * look complete.
     */
    public boolean removeAddedExercise(UUID exerciseLogId) {
        return exercises.removeIf(exercise ->
                exercise.getId().equals(exerciseLogId) && exercise.isAddedDuringSession());
    }

    /** Saves the athlete's own note on the session as a whole. */
    public void updateNotes(String notes) {
        this.notes = notes;
    }

    /** Stores the coach's cached analysis of the whole session. */
    public void recordSummary(String summary) {
        this.aiSummary = summary;
    }

    /** Closes the workout now. Idempotent: pressing "Termina" twice does not move the clock forward. */
    public void finish() {
        Instant now = Instant.now();
        finishAt(now, now);
    }

    /**
     * Closes the workout at {@code end}, or after the duration the athlete stated.
     *
     * <p>With a stated duration the session lasts exactly that from its start. When that would end
     * after {@code now} - written up right after training, without moving the start - the start
     * moves back instead, so it ends now: a workout finished in the future is one the rest of the
     * application would count as still going.
     *
     * @param end when it ended by the clock: now for "Termina", the last ticked set for one closed
     *            by itself
     */
    public void finishAt(Instant end, Instant now) {
        if (finishedAt != null) {
            return;
        }
        if (statedMinutes == null) {
            finishedAt = end;
            return;
        }
        java.time.Duration lasted = java.time.Duration.ofMinutes(statedMinutes);
        if (startedAt.plus(lasted).isAfter(now)) {
            startedAt = now.minus(lasted);
        }
        finishedAt = startedAt.plus(lasted);
    }

    /** The duration the athlete wrote; null clears it. Ignored once the workout is closed. */
    public void setStatedMinutes(Integer minutes) {
        if (finishedAt == null) {
            statedMinutes = minutes == null ? null : minutes.shortValue();
        }
    }

    public Integer getStatedMinutes() {
        return statedMinutes == null ? null : statedMinutes.intValue();
    }

    /** When the last set - or, on a block workout, the last repeat - was ticked, or null when none carries a time. */
    public Instant lastTicked() {
        if (usesBlocks()) {
            return blocks.stream().map(WorkoutBlockLog::lastTicked).filter(java.util.Objects::nonNull)
                    .max(Instant::compareTo).orElse(null);
        }
        return exercises.stream().flatMap(e -> e.getSets().stream())
                .filter(WorkoutSetLog::isCompleted)
                .map(WorkoutSetLog::getCompletedAt)
                .filter(java.util.Objects::nonNull)
                .max(Instant::compareTo)
                .orElse(null);
    }

    public boolean isFinished() {
        return finishedAt != null;
    }

    /**
     * Moves this session to when it really happened, keeping how long it lasted.
     *
     * <p>The finish moves by the same amount as the start, and that is the whole design decision.
     * An athlete correcting the date is saying "this training happened on Friday", not "this
     * training lasted two days" - and duration is derived from the two timestamps, so moving only
     * the start would turn a ninety-minute session into a forty-eight-hour one, in the activity
     * history, in the calories, and in every figure built on them.
     *
     * <p>An unfinished session has no finish to move, which is correct: it is still running, and
     * it will be stamped when it ends.
     */
    public void moveTo(Instant newStart) {
        if (newStart == null) {
            return;
        }
        if (finishedAt != null) {
            finishedAt = finishedAt.plus(java.time.Duration.between(startedAt, newStart));
        }
        startedAt = newStart;
    }

    /** Le serie spuntate, o su una seduta a blocchi le ripetute: «fatto qualcosa» per chi chiude le dimenticate. */
    public long completedSets() {
        if (usesBlocks()) {
            return blocks.stream().flatMap(b -> b.getReps().stream()).filter(WorkoutBlockRep::isCompleted).count();
        }
        return exercises.stream().flatMap(e -> e.getSets().stream())
                .filter(WorkoutSetLog::isCompleted).count();
    }

    public long totalSets() {
        return exercises.stream().mapToLong(e -> e.getSets().size()).sum();
    }

    /** How many exercises had at least one set logged differently from the plan. */
    public long deviatedExerciseCount() {
        return exercises.stream().filter(WorkoutExerciseLog::hasDeviation).count();
    }

    private short nextPosition() {
        return (short) (exercises.stream()
                .mapToInt(WorkoutExerciseLog::getPosition)
                .max().orElse(0) + 1);
    }

    public UUID getId() {
        return id;
    }

    /** Whose workout this is: the gym coach reads the loads of the same schedule with it (03/10). */
    public UUID getUserId() {
        return userId;
    }

    public UUID getPlanId() {
        return planId;
    }

    public String getPlanName() {
        return planName;
    }

    public SportType getSport() {
        return sport;
    }

    public Integer getDistanceM() {
        return distanceM;
    }

    public Integer getMovingS() {
        return movingS;
    }

    /** Se i km di questa corsa li ha scritti l'atleta (V159). */
    public boolean isDistanceTyped() {
        return distanceTyped;
    }

    public Integer getPauses() {
        return pauses == null ? null : pauses.intValue();
    }

    /**
     * I blocchi, in sola lettura: la lista è mappata con {@code orphanRemoval}, e una riga tolta da fuori sarebbe una riga
     * cancellata al commit. La cambiano solo i metodi di questa classe ({@code AChildListIsReadOnlyOutsideItsEntityTest}).
     */
    public List<WorkoutBlockLog> getBlocks() {
        return java.util.Collections.unmodifiableList(blocks);
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public String getNotes() {
        return notes;
    }

    public String getAiSummary() {
        return aiSummary;
    }

    /**
     * Gli esercizi, in sola lettura: la lista è mappata con {@code orphanRemoval}, e una riga tolta da fuori sarebbe una riga
     * cancellata al commit. La cambiano solo i metodi di questa classe ({@code AChildListIsReadOnlyOutsideItsEntityTest}).
     */
    public List<WorkoutExerciseLog> getExercises() {
        return java.util.Collections.unmodifiableList(exercises);
    }
}
