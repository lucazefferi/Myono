package app.myono.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteEventView;
import app.myono.dto.ResultView;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * <b>La scheda del test di forza</b> (06/11, Davide: <i>«Quando programma un test di forza deve anche creare la scheda
 * eseguibile corrispondente»</i>; e le sue scelte: «2 a salire + 1 da 5», «Stacco da terra», il risultato «dalla serie da 5»).
 * Il protocollo è quello scritto nella nota del test ({@code planWorkout.gym_test}): squat, panca e stacco, due serie leggere a
 * salire e una al carico più alto che si solleva 5 volte pulite, 3′ di recupero. Qui diventa una scheda vera, eseguibile con
 * «Esegui».
 *
 * <p><b>Una per atleta, riusata a ogni test</b>, riconosciuta dal segno di V211 e non dal nome: la scrive la prima seduta del
 * test di un piano ({@code PlanCalendar}) con la strada delle schede scritte da Myono
 * ({@link TrainingPlanService#createBuilderPlans}, che mette i chili dell'ultima volta), e i test dopo la ritrovano. Nessuna
 * chiamata al modello.
 *
 * <p><b>Il risultato dalla serie da 5.</b> Finita la seduta della scheda nel giorno di un test, il foglio «Com'è andata?»
 * arriva con chili e ripetizioni della serie spuntata più pesante di ogni alzata ({@link #liftsOf}); l'atleta conferma, e da
 * lì {@link StrengthTestLoads} propone i carichi nuovi come per un risultato scritto a mano.
 */
@Service
public class StrengthTestCard {

    /** Le tre alzate del test, dal catalogo: squat, panca piana e stacco da terra con il bilanciere. */
    static final List<String> CATALOG = List.of("Barbell_Squat", "Barbell_Bench_Press_-_Medium_Grip", "Barbell_Deadlift");

    /** Le ripetizioni delle tre serie: due leggere a salire, poi la serie del test. */
    static final List<String> SETS = List.of("8", "5", "5");

    /** Il recupero fra le serie, quello della nota del test. */
    static final short REST_SECONDS = 180;

    private static final List<String> NAME_KEYS = List.of("strengthTest.card.squat", "strengthTest.card.bench",
            "strengthTest.card.deadlift");

    private final TrainingPlanRepository plans;
    private final TrainingPlanService cards;
    private final WorkoutSessionRepository sessions;
    private final AthleteClock clock;
    private final MessageSource messages;

    public StrengthTestCard(TrainingPlanRepository plans, TrainingPlanService cards, WorkoutSessionRepository sessions,
            AthleteClock clock, MessageSource messages) {
        this.plans = plans;
        this.cards = cards;
        this.sessions = sessions;
        this.clock = clock;
        this.messages = messages;
    }

    /**
     * La scheda del test dell'atleta: quella che c'è, o una nuova. Vuoto se non si può scrivere (la libreria piena): la seduta
     * del test resta senza scheda, come prima.
     */
    @Transactional
    public Optional<UUID> idFor(UUID userId, Locale locale) {
        if (userId == null) {
            return Optional.empty();
        }
        Optional<TrainingPlan> mine = plans.findFirstByUserIdAndStrengthTestTrue(userId);
        if (mine.isPresent()) {
            return mine.map(TrainingPlan::getId);
        }
        return cards.createBuilderPlans(userId, List.of(draft(messages, locale)))
                .map(TrainingPlanService.CoachPlansWritten::ids).filter(ids -> !ids.isEmpty())
                .flatMap(ids -> plans.findByIdAndUserId(ids.get(0), userId))
                .map(card -> {
                    card.markAsStrengthTest();
                    return plans.save(card).getId();
                });
    }

    /**
     * La scheda del test dell'atleta, se c'è, senza scriverla: per chi la deve tenere fuori. Un test è una volta sola, e una
     * scheda del test fra quelle di un piano lo ripeterebbe ogni settimana come una palestra qualunque (06/11, Davide: <i>«le
     * schede di test non devono essere selezionabili nel piano di allenamento [...] usate una volta non ripetibili»</i>).
     */
    @Transactional(readOnly = true)
    public Optional<UUID> existing(UUID userId) {
        return userId == null ? Optional.empty() : plans.findFirstByUserIdAndStrengthTestTrue(userId).map(TrainingPlan::getId);
    }

    /** La scheda come la scrive Myono: il nome del test, la spiegazione, e le tre alzate con le loro tre serie. */
    static TrainingPlanService.CoachPlanDraft draft(MessageSource messages, Locale locale) {
        String notes = say(messages, "strengthTest.card.notes", locale);
        List<ScannedExercise> lifts = new java.util.ArrayList<>();
        for (int i = 0; i < CATALOG.size(); i++) {
            List<ScannedSet> sets = SETS.stream().map(reps -> new ScannedSet(reps, null, REST_SECONDS)).toList();
            lifts.add(new ScannedExercise(say(messages, NAME_KEYS.get(i), locale), sets, notes, CATALOG.get(i)));
        }
        return new TrainingPlanService.CoachPlanDraft(say(messages, "planTest.title.gym", locale),
                say(messages, "strengthTest.card.summary", locale), lifts);
    }

    /**
     * Il risultato di ogni test di forza finito della lista, dalle sedute di palestra finite quel giorno: per evento, le alzate
     * lette ({@link #liftsOf}). Una query per la lista - le sedute fra il primo e l'ultimo giorno - e nessuna senza un test di
     * forza.
     *
     * <p><b>Da ogni seduta finita del giorno, non solo da quella della scheda del test</b> (07/11, Luca: «Correzione 1 ok»).
     * Fino ad allora contava solo la seduta della scheda segnata come test, che c'è solo nei piani scritti dal 06/11: chi faceva
     * il test con un'altra scheda, con una scheda di un piano di prima o con «Inizia un allenamento» non aveva niente da leggere,
     * e il coach chiedeva di scrivere il risultato. Se nel giorno ci sono più sedute, per ogni alzata vale la serie spuntata più
     * pesante fra tutte.
     */
    @Transactional(readOnly = true)
    public Map<UUID, ResultView.Test> liftsFor(UUID userId, List<AthleteEventView> events) {
        Map<UUID, LocalDate> tests = new java.util.LinkedHashMap<>();
        if (events != null) {
            events.stream().filter(event -> event.kind() == EventKind.TEST && event.sport() == SportType.STRENGTH)
                    .forEach(event -> tests.put(event.id(), event.eventOn()));
        }
        return liftsOn(userId, tests);
    }

    /**
     * Le alzate lette per ogni test di forza, dato per id con il suo giorno: per chi ha i test come righe e non come eventi della
     * pagina (il messaggio del coach, 07/11). Una query per tutti.
     */
    @Transactional(readOnly = true)
    public Map<UUID, ResultView.Test> liftsOn(UUID userId, Map<UUID, LocalDate> tests) {
        if (userId == null || tests == null || tests.isEmpty()) {
            return Map.of();
        }
        ZoneId zone = clock.zoneOf(userId);
        LocalDate first = tests.values().stream().min(LocalDate::compareTo).orElseThrow();
        LocalDate last = tests.values().stream().max(LocalDate::compareTo).orElseThrow();
        List<WorkoutSession> done = sessions.findByUserIdAndFinishedAtIsNotNullAndStartedAtBetweenOrderByStartedAtAsc(
                userId, first.atStartOfDay(zone).toInstant(), last.plusDays(1).atStartOfDay(zone).toInstant());
        Map<UUID, ResultView.Test> lifts = new HashMap<>();
        tests.forEach((id, day) -> {
            List<WorkoutSession> thatDay = done.stream()
                    .filter(one -> day.equals(one.getStartedAt().atZone(zone).toLocalDate())).toList();
            ResultView.Test read = liftsOf(thatDay);
            if (saysAnything(read)) {
                lifts.put(id, read);
            }
        });
        return lifts;
    }

    /**
     * Strength tests whose day has finished gym sessions in the app and none of them is the test: not the test's card, and no
     * squat, bench or deadlift read (12/12: «Parte alta B» closed the test's session, and the coach said the test was done,
     * «con squat e stacco»). One query, and none without a strength test.
     */
    @Transactional(readOnly = true)
    public java.util.Set<UUID> notRunBy(UUID userId, List<AthleteEventView> events) {
        Map<UUID, LocalDate> tests = new java.util.LinkedHashMap<>();
        if (events != null) {
            events.stream().filter(event -> event.kind() == EventKind.TEST && event.sport() == SportType.STRENGTH)
                    .forEach(event -> tests.put(event.id(), event.eventOn()));
        }
        if (userId == null || tests.isEmpty()) {
            return java.util.Set.of();
        }
        ZoneId zone = clock.zoneOf(userId);
        LocalDate first = tests.values().stream().min(LocalDate::compareTo).orElseThrow();
        LocalDate last = tests.values().stream().max(LocalDate::compareTo).orElseThrow();
        List<WorkoutSession> done = sessions.findByUserIdAndFinishedAtIsNotNullAndStartedAtBetweenOrderByStartedAtAsc(
                userId, first.atStartOfDay(zone).toInstant(), last.plusDays(1).atStartOfDay(zone).toInstant());
        UUID card = existing(userId).orElse(null);
        java.util.Set<UUID> notRun = new java.util.HashSet<>();
        tests.forEach((id, day) -> {
            List<WorkoutSession> thatDay = done.stream().filter(one -> one.getSport() == SportType.STRENGTH
                    && day.equals(one.getStartedAt().atZone(zone).toLocalDate())).toList();
            if (!thatDay.isEmpty() && !isTheTest(thatDay, card)) {
                notRun.add(id);
            }
        });
        return java.util.Set.copyOf(notRun);
    }

    /** Whether the gym sessions of a day are the test: one ran the test's card, or a lift of the test was read from them. */
    static boolean isTheTest(List<WorkoutSession> thatDay, UUID card) {
        return thatDay.stream().anyMatch(one -> card != null && card.equals(one.getPlanId()))
                || saysAnything(liftsOf(thatDay));
    }

    /**
     * Le alzate lette in una riga, come le dice il coach: «Squat 80×5, Panca piana 90×5, Stacco da terra 100×5» (07/11). Solo
     * quelle lette; le ripetizioni quando ci sono.
     */
    public String said(ResultView.Test lifts, Locale locale) {
        return said(messages, lifts, locale);
    }

    static String said(MessageSource messages, ResultView.Test lifts, Locale locale) {
        List<String> parts = new java.util.ArrayList<>();
        addLift(messages, parts, "result.test.lift.squat", lifts.squatKg(), lifts.squatReps(), locale);
        addLift(messages, parts, "result.test.lift.bench", lifts.benchKg(), lifts.benchReps(), locale);
        addLift(messages, parts, "result.test.lift.deadlift", lifts.deadliftKg(), lifts.deadliftReps(), locale);
        return String.join(", ", parts);
    }

    private static void addLift(MessageSource messages, List<String> parts, String key, BigDecimal kg, Short reps,
            Locale locale) {
        if (kg == null) {
            return;
        }
        String load = kg.stripTrailingZeros().toPlainString();
        if ("it".equals(locale.getLanguage())) {
            load = load.replace('.', ',');
        }
        parts.add(say(messages, key, locale) + " " + load + (reps == null ? " kg" : "×" + reps));
    }

    /** Le alzate di una seduta sola. */
    static ResultView.Test liftsOf(WorkoutSession session) {
        return liftsOf(List.of(session));
    }

    /**
     * Le alzate delle sedute di un giorno: per squat, panca e stacco la serie spuntata più pesante, con i suoi chili e le sue ripetizioni
     * (le fatte, o le previste se non sono state scritte). Una serie non spuntata o senza chili non è un risultato.
     */
    static ResultView.Test liftsOf(List<WorkoutSession> sessions) {
        Map<StrengthTestLoads.Lift, WorkoutSetLog> best = new java.util.EnumMap<>(StrengthTestLoads.Lift.class);
        for (WorkoutExerciseLog exercise : sessions.stream().flatMap(one -> one.getExercises().stream()).toList()) {
            StrengthTestLoads.Lift lift = exercise.isLeftOut() || exercise.getReplacedFrom() != null ? null
                    : StrengthTestLoads.liftOf(exercise.getExerciseName());
            if (lift == null) {
                continue;
            }
            for (WorkoutSetLog set : exercise.getSets()) {
                if (!set.isCompleted() || set.getWeightKg() == null || repsOf(set) == null) {
                    continue;
                }
                WorkoutSetLog held = best.get(lift);
                if (held == null || set.getWeightKg().compareTo(held.getWeightKg()) > 0) {
                    best.put(lift, set);
                }
            }
        }
        return new ResultView.Test(null, kg(best.get(StrengthTestLoads.Lift.SQUAT)), reps(best.get(StrengthTestLoads.Lift.SQUAT)),
                kg(best.get(StrengthTestLoads.Lift.BENCH)), reps(best.get(StrengthTestLoads.Lift.BENCH)),
                kg(best.get(StrengthTestLoads.Lift.DEADLIFT)), reps(best.get(StrengthTestLoads.Lift.DEADLIFT)));
    }

    private static boolean saysAnything(ResultView.Test lifts) {
        return lifts.squatKg() != null || lifts.benchKg() != null || lifts.deadliftKg() != null;
    }

    private static Integer repsOf(WorkoutSetLog set) {
        Integer done = StrengthTestLoads.repsOf(set.getReps());
        return done != null ? done : StrengthTestLoads.repsOf(set.getPlannedReps());
    }

    private static BigDecimal kg(WorkoutSetLog set) {
        return set == null ? null : set.getWeightKg();
    }

    private static Short reps(WorkoutSetLog set) {
        Integer reps = set == null ? null : repsOf(set);
        return reps == null || reps > 30 ? null : reps.shortValue();
    }

    private static String say(MessageSource messages, String key, Locale locale) {
        return messages.getMessage(key, null, key, locale);
    }
}
