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

    /** Una riga della proposta: l'esercizio della seduta, le ripetute, il carico di prima e quello nuovo. */
    public record Row(UUID exerciseLogId, String name, String reps, BigDecimal before, BigDecimal after) {

        public String beforeLabel() {
            return kg(before);
        }

        public String afterLabel() {
            return kg(after);
        }

        private static String kg(BigDecimal value) {
            return value.stripTrailingZeros().toPlainString().replace('.', ',') + " kg";
        }
    }

    /** La proposta per una seduta. */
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
        Optional<AthleteResult> test = results.testsSince(userId, today.minusDays(FRESH_DAYS)).stream()
                .filter(one -> one.getSport() == SportType.STRENGTH
                        && (one.getSquatKg() != null || one.getBenchKg() != null || one.getDeadliftKg() != null))
                .findFirst();
        if (test.isEmpty() || answers.answered(userId, test.get().getId(), session.getPlanId())) {
            return Optional.empty();
        }
        List<Row> rows = new ArrayList<>();
        for (WorkoutExerciseLog exercise : session.getExercises()) {
            Lift lift = exercise.isLeftOut() || exercise.getReplacedFrom() != null ? null : liftOf(exercise.getExerciseName());
            BigDecimal max = lift == null ? null : maxOf(test.get(), lift);
            if (max == null || exercise.getSets().isEmpty()) {
                continue;
            }
            WorkoutSetLog first = exercise.getSets().get(0);
            Integer reps = repsOf(first.getPlannedReps());
            if (reps == null || first.getPlannedWeightKg() == null || reps + RESERVE >= 37) {
                continue;
            }
            BigDecimal after = loadFor(max, reps);
            if (after.subtract(first.getPlannedWeightKg()).abs().compareTo(PLATE) >= 0) {
                rows.add(new Row(exercise.getId(), exercise.getExerciseName(),
                        exercise.getSets().size() + "×" + first.getPlannedReps(), first.getPlannedWeightKg(), after));
            }
        }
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
            BigDecimal delta = row.after().subtract(row.before());
            for (WorkoutExerciseLog exercise : session.getExercises()) {
                if (!exercise.getId().equals(row.exerciseLogId())) {
                    continue;
                }
                exercise.shiftForTest(delta);
                if (plan != null && exercise.getPlanExerciseId() != null) {
                    for (TrainingPlanExercise written : plan.getExercises()) {
                        if (written.getId().equals(exercise.getPlanExerciseId())) {
                            for (TrainingPlanSet set : written.getSets()) {
                                if (set.getWeightKg() != null) {
                                    set.update(set.getReps(), set.getWeightKg().add(delta).max(BigDecimal.ZERO),
                                            set.getRestSeconds(), set.getRestUpToSeconds());
                                }
                            }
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

    /** «Lascia com'è»: niente cambia, e la proposta non torna su questa scheda per questo test. */
    @Transactional
    public boolean keep(UUID userId, UUID sessionId, LocalDate today) {
        return forSession(userId, sessionId, today).map(proposal -> {
            answers.answer(userId, proposal.resultId(), proposal.planId(), false);
            return true;
        }).orElse(false);
    }
}
