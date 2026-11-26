package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.model.AthleteResult;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.TrainingPlanSet;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.AthleteResultRepository;
import app.myono.repository.TestLoadAnswerRepository;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * <b>Il test di forza ricalibra solo i carichi, alla prossima esecuzione</b> (Luca, 03/11: *«Per palestra ricalibra solo i
 * carichi nelle schede alla successiva esecuzione sempre chiedendo conferma o meno, non tocca esercizi né rep né test»*). Dalla
 * serie migliore di squat, panca e stacco del test il massimale stimato (Brzycki); nella seduta di una scheda che ha quelle
 * alzate, il carico per le sue ripetute con due ripetizioni in riserva, al mezzo disco per difetto, proposto quando cambia
 * di almeno un mezzo disco. «Applica» sposta il carico della seduta e della scheda; le serie e le ripetute restano. La
 * risposta vale per quella scheda e quel test, una volta sola.
 */
@Service
public class StrengthTestLoads {

    /** Le tre alzate del test. */
    public enum Lift { SQUAT, BENCH, DEADLIFT }

    /** Le ripetizioni lasciate in riserva: una scheda non si fa a cedimento. */
    static final int RESERVE = 2;
    /** Il passo dei carichi: il mezzo disco per lato, 2,5 kg sul bilanciere. */
    static final BigDecimal PLATE = new BigDecimal("2.5");
    /** Per quanti giorni un test di forza vale. */
    static final int FRESH_DAYS = 60;

    /**
     * Una riga della proposta: l'esercizio della seduta o della scheda, le ripetute, il carico di prima e quello nuovo. Il carico
     * di prima è null dove la scheda non ne aveva (26/11, proposta A): lì il test lo scrive.
     */
    public record Row(UUID exerciseLogId, String name, String reps, BigDecimal before, BigDecimal after) {

        public String beforeLabel() {
            return before == null ? null : kg(before);
        }

        public String afterLabel() {
            return kg(after);
        }

        private static String kg(BigDecimal value) {
            return value.stripTrailingZeros().toPlainString().replace('.', ',') + " kg";
        }
    }

    /** La proposta per una seduta, o per una scheda ({@code sessionId} null: la pagina della scheda, 26/11). */
    public record Proposal(UUID sessionId, UUID resultId, UUID planId, String planName, List<Row> rows) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Proposal {
            rows = rows == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(rows));
        }
    }

    private final WorkoutSessionRepository sessions;
    private final AthleteResultRepository results;
    private final TrainingPlanRepository plans;
    private final TestLoadAnswerRepository answers;

    public StrengthTestLoads(WorkoutSessionRepository sessions, AthleteResultRepository results,
            TrainingPlanRepository plans, TestLoadAnswerRepository answers) {
        this.sessions = sessions;
        this.results = results;
        this.plans = plans;
        this.answers = answers;
    }

    /** Il massimale stimato dalla serie migliore, con Brzycki: kg × 36 / (37 − ripetizioni). */
    static BigDecimal oneRepMax(BigDecimal kg, short reps) {
        return kg.multiply(BigDecimal.valueOf(36)).divide(BigDecimal.valueOf(37 - reps), 3, RoundingMode.HALF_UP);
    }

    /** Il carico per {@code reps} ripetute con {@link #RESERVE} in riserva, al mezzo disco per difetto. */
    static BigDecimal loadFor(BigDecimal max, int reps) {
        BigDecimal raw = max.multiply(BigDecimal.valueOf(37 - (reps + RESERVE)))
                .divide(BigDecimal.valueOf(36), 3, RoundingMode.HALF_UP);
        return raw.divide(PLATE, 0, RoundingMode.FLOOR).multiply(PLATE);
    }

    /**
     * Quale alzata del test è un esercizio, dal nome: lo squat (non lo split squat), la panca piana, lo stacco da terra (non il
     * rumeno). Gli altri esercizi non cambiano: il test non dice niente di loro.
     */
    static Lift liftOf(String name) {
        String it = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (it.contains("squat") && !it.contains("split") && !it.contains("bulgar") && !it.contains("goblet")) {
            return Lift.SQUAT;
        }
        if ((it.contains("panca piana") || it.contains("bench press")) && !it.contains("inclin")) {
            return Lift.BENCH;
        }
        if ((it.contains("stacco da terra") || it.equals("stacco") || it.contains("deadlift")) && !it.contains("rumen")
                && !it.contains("romanian")) {
            return Lift.DEADLIFT;
        }
        return null;
    }

    private static final Pattern FIRST_NUMBER = Pattern.compile("^\\s*(\\d{1,2})");

    /** Le ripetute di una serie: «6», «8-10» vale 8; null se non c'è un numero. */
    static Integer repsOf(String reps) {
        Matcher found = FIRST_NUMBER.matcher(reps == null ? "" : reps);
        return found.find() ? Integer.valueOf(found.group(1)) : null;
    }

    /**
     * La proposta per la seduta in corso di una scheda, o vuoto: senza un test di forza fresco, già risposta, o sulla scheda
     * del test stesso ({@link StrengthTestCard}).
     */
    @Transactional(readOnly = true)
    public Optional<Proposal> forSession(UUID userId, UUID sessionId, LocalDate today) {
        Optional<WorkoutSession> found = sessions.findByIdAndUserId(sessionId, userId)
                .filter(one -> !one.isFinished() && one.getPlanId() != null);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        WorkoutSession session = found.get();
        // La scheda del test di forza misura i massimali, non li riceve (06/11): proporle carichi dal test è un giro a vuoto.
        if (plans.findByIdAndUserId(session.getPlanId(), userId).map(TrainingPlan::isStrengthTest).orElse(false)) {
            return Optional.empty();
        }
        Optional<AthleteResult> test = freshTest(userId, today);
        if (test.isEmpty() || answers.answered(userId, test.get().getId(), session.getPlanId())) {
            return Optional.empty();
        }
        List<Line> lines = new ArrayList<>();
        for (WorkoutExerciseLog exercise : session.getExercises()) {
            if (!exercise.isLeftOut() && exercise.getReplacedFrom() == null && !exercise.getSets().isEmpty()) {
                WorkoutSetLog first = exercise.getSets().get(0);
                lines.add(new Line(exercise.getId(), exercise.getExerciseName(), exercise.getSets().size(),
                        first.getPlannedReps(), first.getPlannedWeightKg()));
            }
        }
        List<Row> rows = rowsOf(lines, test.get());
        return rows.isEmpty() ? Optional.empty()
                : Optional.of(new Proposal(sessionId, test.get().getId(), session.getPlanId(), session.getPlanName(), rows));
    }

    /** Il massimale stimato di un'alzata da un test, o null se il test non la dice (anche per la condizione, 07/11). */
    static BigDecimal maxOf(AthleteResult test, Lift lift) {
        return switch (lift) {
            case SQUAT -> test.getSquatKg() == null || test.getSquatReps() == null ? null
                    : oneRepMax(test.getSquatKg(), test.getSquatReps());
            case BENCH -> test.getBenchKg() == null || test.getBenchReps() == null ? null
                    : oneRepMax(test.getBenchKg(), test.getBenchReps());
            case DEADLIFT -> test.getDeadliftKg() == null || test.getDeadliftReps() == null ? null
                    : oneRepMax(test.getDeadliftKg(), test.getDeadliftReps());
        };
    }

    /**
     * «Applica»: ogni esercizio della proposta sposta il carico di ogni sua serie della differenza, nella seduta e nella scheda;
     * le serie e le ripetute restano. La risposta si ricorda per quella scheda.
     */
    @Transactional
    public boolean apply(UUID userId, UUID sessionId, LocalDate today) {
        Optional<Proposal> found = forSession(userId, sessionId, today);
        if (found.isEmpty()) {
            return false;
        }
        Proposal proposal = found.get();
        WorkoutSession session = sessions.findByIdAndUserId(sessionId, userId).orElseThrow();
        TrainingPlan plan = plans.findByIdAndUserId(proposal.planId(), userId).orElse(null);
        for (Row row : proposal.rows()) {
            for (WorkoutExerciseLog exercise : session.getExercises()) {
                if (!exercise.getId().equals(row.exerciseLogId())) {
                    continue;
                }
                if (row.before() == null) {
                    exercise.loadFromTest(row.after());
                } else {
                    exercise.shiftForTest(row.after().subtract(row.before()));
                }
                if (plan != null && exercise.getPlanExerciseId() != null) {
                    for (TrainingPlanExercise written : plan.getExercises()) {
                        if (written.getId().equals(exercise.getPlanExerciseId())) {
                            moveTheCard(written, row);
                        }
                    }
                }
            }
        }
        sessions.save(session);
        if (plan != null) {
            plans.save(plan);
        }
        answers.answer(userId, proposal.resultId(), proposal.planId(), true);
        return true;
    }

    /** Una voce da cui nasce una riga: l'esercizio, quante serie, le ripetute e il carico della prima. */
    private record Line(UUID id, String name, int sets, String reps, BigDecimal before) {
    }

    /**
     * Le righe della proposta: per ogni alzata del test, il carico per le ripetute della prima serie. Dove la scheda ha già un
     * carico si propone quando cambia di almeno un mezzo disco; **dove non ne ha uno, si propone sempre** (26/11, Luca: la
     * proposta A - fino ad allora un esercizio senza carico si saltava, e il test non serviva proprio alle schede nuove).
     */
    private static List<Row> rowsOf(List<Line> lines, AthleteResult test) {
        List<Row> rows = new ArrayList<>();
        for (Line line : lines) {
            Lift lift = liftOf(line.name());
            BigDecimal max = lift == null ? null : maxOf(test, lift);
            Integer reps = max == null ? null : repsOf(line.reps());
            if (reps == null || reps + RESERVE >= 37) {
                continue;
            }
            BigDecimal after = loadFor(max, reps);
            if (line.before() == null || after.subtract(line.before()).abs().compareTo(PLATE) >= 0) {
                rows.add(new Row(line.id(), line.name(), line.sets() + "×" + line.reps(), line.before(), after));
            }
        }
        return rows;
    }

    /** Il test di forza più recente fra quelli che valgono ancora, con almeno un'alzata. */
    private Optional<AthleteResult> freshTest(UUID userId, LocalDate today) {
        return results.testsSince(userId, today.minusDays(FRESH_DAYS)).stream()
                .filter(one -> one.getSport() == SportType.STRENGTH
                        && (one.getSquatKg() != null || one.getBenchKg() != null || one.getDeadliftKg() != null))
                .findFirst();
    }

    /** Le voci di una scheda come le legge la proposta: la prima serie di ogni esercizio. */
    private static List<Line> linesOf(TrainingPlan plan) {
        List<Line> lines = new ArrayList<>();
        for (TrainingPlanExercise exercise : plan.getExercises()) {
            if (!exercise.getSets().isEmpty()) {
                TrainingPlanSet first = exercise.getSets().get(0);
                lines.add(new Line(exercise.getId(), exercise.getName(), exercise.getSets().size(), first.getReps(),
                        first.getWeightKg()));
            }
        }
        return lines;
    }

    /** Il carico nuovo sulle serie di una voce della scheda: spostato della differenza, o scritto dove non c'era. */
    private static void moveTheCard(TrainingPlanExercise written, Row row) {
        for (TrainingPlanSet set : written.getSets()) {
            BigDecimal weight = row.before() == null ? (set.getWeightKg() == null ? row.after() : set.getWeightKg())
                    : set.getWeightKg() == null ? null
                    : set.getWeightKg().add(row.after().subtract(row.before())).max(BigDecimal.ZERO);
            if (weight != null) {
                set.update(set.getReps(), weight, set.getRestSeconds(), set.getRestUpToSeconds());
            }
        }
    }

    /**
     * La proposta sulla pagina di una scheda (26/11, Luca: la proposta C - prima c'era solo dentro alla seduta): le stesse righe,
     * dalla scheda invece che dalla seduta. Vuoto senza un test fresco, già risposto, o sulla scheda del test.
     */
    @Transactional(readOnly = true)
    public Optional<Proposal> forPlan(UUID userId, UUID planId, LocalDate today) {
        Optional<TrainingPlan> found = plans.findByIdAndUserId(planId, userId).filter(plan -> !plan.isStrengthTest());
        Optional<AthleteResult> test = freshTest(userId, today);
        if (found.isEmpty() || test.isEmpty() || answers.answered(userId, test.get().getId(), planId)) {
            return Optional.empty();
        }
        List<Row> rows = rowsOf(linesOf(found.get()), test.get());
        return rows.isEmpty() ? Optional.empty()
                : Optional.of(new Proposal(null, test.get().getId(), planId, found.get().getName(), rows));
    }

    /** «Applica» dalla pagina della scheda: i carichi nuovi nella scheda, e la risposta per quel test. */
    @Transactional
    public boolean applyToPlan(UUID userId, UUID planId, LocalDate today) {
        Optional<Proposal> found = forPlan(userId, planId, today);
        if (found.isEmpty()) {
            return false;
        }
        TrainingPlan plan = plans.findByIdAndUserId(planId, userId).orElseThrow();
        for (Row row : found.get().rows()) {
            plan.getExercises().stream().filter(written -> written.getId().equals(row.exerciseLogId()))
                    .forEach(written -> moveTheCard(written, row));
        }
        plans.save(plan);
        answers.answer(userId, found.get().resultId(), planId, true);
        return true;
    }

    /** «Lascia com'è» dalla pagina della scheda. */
    @Transactional
    public boolean keepForPlan(UUID userId, UUID planId, LocalDate today) {
        return forPlan(userId, planId, today).map(proposal -> {
            answers.answer(userId, proposal.resultId(), planId, false);
            return true;
        }).orElse(false);
    }

    /** Cosa ha fatto il test, per la Home (26/11, proposta B). */
    public enum Outcome {
        /** Ci sono schede con carichi nuovi da guardare. */
        CHANGES,
        /** Le schede con squat, panca o stacco hanno già i carichi giusti. */
        CONFIRMED,
        /** Nessuna scheda ha squat, panca piana o stacco da terra: il test non ha niente da cambiare. */
        NO_LIFTS
    }

    /** Una scheda con i suoi carichi nuovi, per la carta della Home. */
    public record CardChange(UUID planId, String planName, List<Row> rows) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public CardChange {
            rows = rows == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(rows));
        }
    }

    /** La carta della Home: cosa ha fatto il test, e le schede da guardare. */
    public record Summary(UUID resultId, LocalDate testDay, Outcome outcome, List<CardChange> cards) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Summary {
            cards = cards == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(cards));
        }
    }

    /** Per quanti giorni dopo il test la carta resta in Home. */
    static final int SUMMARY_DAYS = 7;

    /**
     * Cosa ha fatto il test di forza, detto sempre (26/11, Luca: la proposta B - fino ad allora, se non c'era niente da
     * cambiare, non compariva niente, e il test sembrava non servire): per {@value #SUMMARY_DAYS} giorni dopo il test, le schede
     * con i carichi nuovi, che si guardano e si applicano dalla pagina della scheda; o che le schede hanno già i carichi giusti;
     * o che nessuna scheda ha le tre alzate del test. Sparisce quando l'atleta ha risposto per tutte le schede.
     */
    @Transactional(readOnly = true)
    public Optional<Summary> summary(UUID userId, LocalDate today) {
        Optional<AthleteResult> test = freshTest(userId, today)
                .filter(one -> one.getHappenedOn() != null && !one.getHappenedOn().isBefore(today.minusDays(SUMMARY_DAYS)));
        if (test.isEmpty()) {
            return Optional.empty();
        }
        UUID resultId = test.get().getId();
        java.util.Set<UUID> answered = answers.answeredPlans(userId, resultId);
        List<CardChange> changes = new ArrayList<>();
        boolean anyLift = false;
        for (TrainingPlan plan : plans.findByUserIdOrderByPositionAscUpdatedAtDesc(userId)) {
            if (plan.isStrengthTest()) {
                continue;
            }
            List<Line> lines = linesOf(plan);
            anyLift |= lines.stream().anyMatch(line -> liftOf(line.name()) != null);
            if (answered.contains(plan.getId())) {
                continue;
            }
            List<Row> rows = rowsOf(lines, test.get());
            if (!rows.isEmpty()) {
                changes.add(new CardChange(plan.getId(), plan.getName(), rows));
            }
        }
        Outcome outcome = !changes.isEmpty() ? Outcome.CHANGES : !anyLift ? Outcome.NO_LIFTS : Outcome.CONFIRMED;
        if (outcome == Outcome.CONFIRMED && !answered.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Summary(resultId, test.get().getHappenedOn(), outcome, changes));
    }

    /** «Lascia com'è»: niente cambia, e la proposta non torna su questa scheda per questo test. */
    @Transactional
    public boolean keep(UUID userId, UUID sessionId, LocalDate today) {
        return forSession(userId, sessionId, today).map(proposal -> {
            answers.answer(userId, proposal.resultId(), proposal.planId(), false);
            return true;
        }).orElse(false);
    }
}
