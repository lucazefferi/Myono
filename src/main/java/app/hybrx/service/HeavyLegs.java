package app.hybrx.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.event.UnreadExercisesSeen;
import app.hybrx.model.ExerciseLoad;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.repository.TrainingPlanExerciseRepository;
import app.hybrx.repository.TrainingPlanRepository;

/**
 * Gambe pesanti il giorno prima delle ripetute: quando succede, e che cosa proporre.
 *
 * <p><b>Chiesto così:</b> <i>«la palestra il giorno prima delle ripetute va bene purché sia una
 * scheda che non prevede gambe pesanti; nel caso il coach deve avvisare in home e mostrare un
 * messaggio a inizio scheda quando si esegue una scheda, proporre di eliminare esercizi di gambe
 * pesanti da quella scheda solo per quella seduta e proporre nel caso delle alternative più
 * leggere»</i>.
 *
 * <p>Tre letture di una cosa sola, in un posto solo: la home (c'è da avvisare oggi?), la seduta
 * (quali esercizi, con quale alternativa?) e il pianificatore della settimana (questa scheda il
 * giorno prima di un giorno duro costa o no?). Tre copie della regola sarebbero tre risposte.
 *
 * <p><b>«Duro» è quello del pianificatore</b> ({@link WeekRearranger#weightOf}): ripetute, lungo,
 * corsa compromessa. Anche nello stesso giorno, prima o dopo la palestra: uno squat pesante la mattina
 * delle ripetute della sera è lo stesso problema, un giorno più vicino.
 *
 * <p><b>Uno sconosciuto non è leggero.</b> Un esercizio non ancora letto non fa scattare l'avviso -
 * avvisare su un nome che nessuno ha letto è inventare - ma per il pianificatore la scheda resta
 * «non si sa», che costa come prima di questa lettura. E chi trova qualcosa da leggere lo chiede:
 * è così che le schede scritte prima di V107 si leggono senza un lavoro a parte.
 */
@Service
public class HeavyLegs {

    /** Quanti nomi nel testo dell'avviso in home: oltre, «e altri». */
    static final int NAMES_IN_THE_BANNER = 3;

    /** Un esercizio che carica le gambe, e la sua alternativa quando ce n'è una. */
    public record Exercise(UUID planExerciseId, String name, String lighter) {
    }

    /**
     * Un avviso: la corsa dura, quando, e cosa c'è di pesante nella scheda.
     *
     * @param sameDay la corsa è lo stesso giorno della palestra, non il giorno dopo
     */
    public record Warning(UUID planId, String planName, SessionKind run, boolean sameDay,
            List<Exercise> heavy) {

        /** {@code tomorrow.quality}, {@code today.long_run}: il pezzo variabile della chiave. */
        public String keySuffix() {
            return (sameDay ? "today." : "tomorrow.") + run.messageSuffix();
        }

        /** I nomi per la home, i primi tre: il resto lo mostra la seduta. */
        public String names() {
            return firstNames(heavy.stream().map(Exercise::name).toList());
        }
    }

    /**
     * I primi tre nomi, e «…» quando ce ne sono altri: un avviso della home non elenca una scheda intera. Anche per
     * la riga del dolore ({@link GymPain.PlanUnderPain}).
     */
    static String firstNames(List<String> all) {
        String shown = String.join(", ", all.subList(0, Math.min(NAMES_IN_THE_BANNER, all.size())));
        return all.size() > NAMES_IN_THE_BANNER ? shown + "…" : shown;
    }

    private final TrainingPlanExerciseRepository exercises;
    private final TrainingPlanRepository plans;
    private final PlannedSessionRepository planned;
    /**
     * Per chiedere la lettura di quello che trova non letto: un evento e non {@link ExerciseReader}
     * diretto, perché il lettore dipende dal client del modello e il client, attraverso gli
     * strumenti del coach, dipende da questa classe (vedi {@link UnreadExercisesSeen}).
     */
    private final ApplicationEventPublisher events;

    public HeavyLegs(TrainingPlanExerciseRepository exercises, TrainingPlanRepository plans,
            PlannedSessionRepository planned, ApplicationEventPublisher events) {
        this.exercises = exercises;
        this.plans = plans;
        this.planned = planned;
        this.events = events;
    }

    /**
     * Per ogni scheda: TRUE se carica le gambe, FALSE se no, null se non si sa ancora.
     *
     * <p>Per il pianificatore della settimana. Una scheda senza esercizi è FALSE: non c'è niente da
     * caricare.
     */
    @Transactional(readOnly = true)
    public Map<UUID, Boolean> ofPlans(UUID userId, Collection<UUID> planIds) {
        Map<UUID, Boolean> verdict = new HashMap<>();
        if (planIds == null || planIds.isEmpty()) {
            return verdict;
        }
        planIds.forEach(id -> verdict.put(id, Boolean.FALSE));
        boolean anyToRead = false;
        for (TrainingPlanExercise exercise : exercises.inPlans(userId, planIds)) {
            UUID plan = exercise.getPlanId();
            if (exercise.getMuscleLoad() == ExerciseLoad.HEAVY_LEGS) {
                verdict.put(plan, Boolean.TRUE);
            } else if (unread(exercise)) {
                anyToRead = true;
                verdict.computeIfPresent(plan, (id, was) -> Boolean.TRUE.equals(was) ? was : null);
            }
        }
        if (anyToRead) {
            events.publishEvent(new UnreadExercisesSeen(userId));
        }
        return verdict;
    }

    /** Gli esercizi di questa scheda che caricano le gambe, nell'ordine della scheda. */
    @Transactional(readOnly = true)
    public List<Exercise> heavyIn(UUID userId, UUID planId) {
        List<TrainingPlanExercise> all = exercises.inPlans(userId, List.of(planId));
        if (all.stream().anyMatch(HeavyLegs::unread)) {
            events.publishEvent(new UnreadExercisesSeen(userId));
        }
        return all.stream()
                .filter(exercise -> exercise.getMuscleLoad() == ExerciseLoad.HEAVY_LEGS)
                .map(exercise -> new Exercise(exercise.getId(), exercise.getName(),
                        exercise.getLighterAlternative()))
                .toList();
    }

    /**
     * L'avviso della home: oggi c'è una scheda in calendario con gambe pesanti, e oggi o domani una
     * corsa dura ancora da fare.
     */
    @Transactional(readOnly = true)
    public Optional<Warning> forToday(UUID userId, LocalDate today) {
        List<PlannedSession> days = planned.between(userId, today, today.plusDays(1));
        return days.stream()
                .filter(s -> s.getPlannedOn().equals(today) && s.getSport() == SportType.STRENGTH
                        && s.getPlanId() != null && s.getStatus() == PlannedStatus.PLANNED)
                .map(gym -> warningFor(userId, gym.getPlanId(), today, days))
                .flatMap(Optional::stream)
                .findFirst();
    }

    /** L'avviso a inizio seduta: la scheda che si sta eseguendo oggi, qualunque cosa dica il calendario. */
    @Transactional(readOnly = true)
    public Optional<Warning> forSession(UUID userId, UUID planId, LocalDate today) {
        if (planId == null) {
            return Optional.empty();
        }
        return warningFor(userId, planId, today, planned.between(userId, today, today.plusDays(1)));
    }

    private Optional<Warning> warningFor(UUID userId, UUID planId, LocalDate today,
            List<PlannedSession> days) {
        // La più vicina: stesso giorno prima di domani, perché è quella che arriva per prima.
        Optional<PlannedSession> hard = days.stream()
                .filter(s -> s.getSport() == SportType.RUNNING && s.getStatus() == PlannedStatus.PLANNED)
                .filter(s -> hardKind(s) != null)
                .min(Comparator.comparing(PlannedSession::getPlannedOn));
        if (hard.isEmpty()) {
            return Optional.empty();
        }
        List<Exercise> heavy = heavyIn(userId, planId);
        if (heavy.isEmpty()) {
            return Optional.empty();
        }
        String name = plans.findByIdAndUserId(planId, userId).map(p -> p.getName()).orElse("");
        return Optional.of(new Warning(planId, name, hardKind(hard.get()),
                hard.get().getPlannedOn().equals(today), heavy));
    }

    /** Il tipo della corsa, se è dura; null se non lo è. */
    private static SessionKind hardKind(PlannedSession run) {
        SessionKind kind = WeekRearranger.kindOf(run.getSessionKind(), run.getSport(), run.getNote(),
                run.getDistanceKm(), null);
        return kind != null && WeekRearranger.weightOf(kind, run.getSport()) == WeekRearranger.Weight.HARD
                ? kind : null;
    }

    /** Da leggere, e non un segnaposto: una carta appena creata non è ancora un esercizio. */
    static boolean unread(TrainingPlanExercise exercise) {
        return exercise.needsReading()
                && !TrainingPlanService.NEW_EXERCISE_NAME.equals(exercise.getName());
    }
}
