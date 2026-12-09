package app.myono.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import app.myono.dto.DashboardSummary;
import app.myono.dto.HistoryRow;
import app.myono.dto.LoadTrendView;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.RecordRow;
import app.myono.dto.TrainingPlanView;
import app.myono.model.DailyCheckIn;
import app.myono.model.RecordArea;
import app.myono.model.SorenessArea;

/**
 * Il ritratto completo dell'atleta, per chi scrive un piano o una scheda.
 *
 * <p>Regola di Luca, 03/10: <i>«quando costruisce un piano o una scheda deve tenere conto di tutte le
 * info, abitudini e dati strutturati»</i>. Le superfici che scrivono qualcosa che resta per settimane -
 * la settimana proposta dal coach (fino al 09/10, L7) e i due scrittori delle schede di allora (dal 28/11 uno
 * solo, {@link GymDesigner}) - assemblavano il loro contesto con metodi privati: la scheda non aveva
 * storico né carichi, la settimana non aveva record, peso, recupero, check-up, infortuni guariti. È la trappola scritta nel
 * {@code CLAUDE.md} dei servizi: <i>a prompt block written as a private method reaches one surface</i>.
 *
 * <p>Qui c'è tutto, una volta, con un tetto per pezzo e **i numeri calcolati da Java**: le abitudini
 * e le note ({@link AthleteNotes}), gli infortuni aperti e quelli guariti da poco, le date segnate, le
 * ultime settimane di allenamento, otto settimane di volume con il rapporto acuto/cronico e la
 * prontezza, la tendenza del peso, il recupero misurato, il check-up aggregato su quattro settimane, i
 * record, i carichi per esercizio delle schede in corso. Sono 3.500-4.500 token, di proposito oltre il
 * tetto dei blocchi fissi (<code>docs/lavoro/CONTESTO-E-ABITUDINI.md</code> §4): una scheda si scrive
 * una volta ogni settimane e resta per dodici, e lì un dato in meno costa più di mille token in più.
 * Resta fuori quello che non serve a pianificare: i lap, le serie al secondo, la chat, il cibo di oggi.
 *
 * <p>{@code EveryPlanWriterSeesTheWholePortraitTest} chiede che chi scrive una scheda lo chiami, e
 * {@code AthletePortraitTest} che ogni pezzo compaia, o dica che non c'è: il modello non deve inventare.
 */
@Component
public class AthletePortrait {

    /** Settimane di sedute elencate, per data (lotto A), con il tetto sotto. */
    static final int TRAINING_DAYS = 14;
    static final int MOST_TRAINING_ROWS = 40;
    /** Settimane di volume: quelle del grafico della home. */
    static final int VOLUME_WEEKS = 8;
    /** Il check-up si aggrega su quattro settimane, come la notte. */
    static final int CHECK_IN_DAYS = 28;
    /** Record per area, e aree: venti righe al più. */
    static final int MOST_RECORDS_PER_AREA = 5;
    /** Esercizi delle schede in corso di cui si scrivono i carichi. */
    static final int MOST_EXERCISES = 24;
    /** Schede lette per i carichi: le più recenti. */
    static final int MOST_PLANS = 3;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

    private final UserService users;
    private final CoachPrompt prompt;
    private final AthleteNotes notes;
    private final OpenInjuries injuries;
    private final HistoryAndRecordsService history;
    private final AthleteEventService events;
    private final TrainingHistoryService training;
    private final DashboardService dashboard;
    private final WeightLogService weights;
    private final HealthSleepService sleep;

    /** Resting heart rate and HRV of each day (09/12); null in the tests that build the service by hand. */
    private HealthHeartService heartReadings;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setHeartReadings(HealthHeartService heartReadings) {
        this.heartReadings = heartReadings;
    }

    private java.util.List<app.myono.dto.HealthHeartView> heartForThePrompt(java.util.UUID userId) {
        return heartReadings == null ? java.util.List.of() : heartReadings.forThePrompt(userId);
    }
    private final HealthStepsService steps;
    private final DailyCheckInService checkIns;
    private final TrainingPlanService plans;
    /**
     * Per nome: {@code WorkoutSessionService} porta il coach della palestra, che porta il client del
     * modello, che porta gli strumenti, che portano chi scrive i piani, che porta questo ritratto. Un
     * cerchio, e l'applicazione non parte ({@code TheBeansHaveNoCycleTest}).
     */
    private final ObjectProvider<WorkoutSessionService> workouts;
    private final DaysOff daysOff;
    /** Sei mesi mese per mese, ogni disciplina, infortuni e record del periodo (03/10). */
    private final SixMonths sixMonths;
    private final LabFacts labs;
    /** Gli ultimi test, il riferimento dei carichi e dei passi (07/11). */
    private final TestFacts tests;

    public AthletePortrait(UserService users, CoachPrompt prompt, AthleteNotes notes, OpenInjuries injuries,
            HistoryAndRecordsService history, AthleteEventService events, TrainingHistoryService training,
            DashboardService dashboard, WeightLogService weights, HealthSleepService sleep,
            HealthStepsService steps, DailyCheckInService checkIns, TrainingPlanService plans,
            ObjectProvider<WorkoutSessionService> workouts, DaysOff daysOff,
            SixMonths sixMonths, LabFacts labs, TestFacts tests) {
        this.tests = tests;
        this.users = users;
        this.prompt = prompt;
        this.notes = notes;
        this.injuries = injuries;
        this.history = history;
        this.events = events;
        this.training = training;
        this.dashboard = dashboard;
        this.weights = weights;
        this.sleep = sleep;
        this.steps = steps;
        this.checkIns = checkIns;
        this.plans = plans;
        this.workouts = workouts;
        this.daysOff = daysOff;
        this.sixMonths = sixMonths;
        this.labs = labs;
    }

    /**
     * Il ritratto, nell'ordine in cui conviene al fornitore: prima quello che cambia di rado (le
     * abitudini, il profilo), poi il resto.
     *
     * @param today il giorno dell'atleta, letto una volta da chi chiama ({@code AthleteNow})
     * @param zone  il suo fuso
     */
    public void appendTo(StringBuilder text, UUID userId, LocalDate today, ZoneId zone) {
        text.append("\nTHE ATHLETE, IN FULL. Every figure below was computed by the server from their"
                + " own record; where a piece says there is nothing, there is nothing - do not guess it.\n");

        // 1. Who they are, and what they are training for.
        var profile = users.getProfile(userId);
        text.append(prompt.athleteContext(profile, users.getDisciplines(userId), null, null));
        // Le date segnate lette una volta, per due blocchi: gli obiettivi di gara dicono la gara che li serve (02/11).
        MarkedDates.Window marked = events.forThePrompt(userId, today, zone);
        GoalsAndRaces.appendTo(text, users.getDetailedGoals(userId), users.getGoalsForm(userId).getTargetWeightKg(),
                marked);
        // The days they do not train (13/11: no hours any more): a card or a week written over a rest day is a card
        // nobody follows (Luca, 03/10).
        daysOff.appendTo(text, userId, today);

        // 2. What the coach has learned, and what they said.
        notes.appendTo(text, userId, today, zone);

        // 3. Injuries: open, and healed recently (a knee that healed in August still shapes October).
        injuries.appendTo(text, userId, today);

        // 4. The dates they marked: a plan has to know that the race is in six weeks.
        appendMarkedDates(text, marked);

        // 5. What they actually did lately.
        appendRecentTraining(text, userId, today, zone);

        // 6. Eight weeks of volume, the load ratio and the readiness, from the home's own figures.
        appendVolumeAndLoad(text, userId);
        // Sei mesi mese per mese, ogni disciplina, infortuni del periodo e record stabiliti (03/10):
        // lo stesso blocco della chat, contato una volta ogni sei ore. Fuori dal blocco del volume,
        // che tace quando non c'e' ancora niente: i sei mesi dicono «nothing recorded» mese per mese.
        text.append(sixMonths.render(userId));

        // 7. Weight, measured recovery, check-up over four weeks.
        WeightTrendPrompt.appendTo(text, weights.trendFor(userId));
        RecoveryFacts.appendTo(text, sleep.forThePrompt(userId), steps.forThePrompt(userId), heartForThePrompt(userId),
                today);
        appendCheckUps(text, userId);
        // Le analisi, quando l'atleta le manda al coach (25/10): una ferritina bassa cambia il carico di un piano.
        labs.appendTo(text, userId, today);
        // Gli ultimi test (07/11): una scheda o un piano si scrivono sui massimali e sui passi dei test.
        tests.appendTo(text, userId, today);

        // 8. Records.
        appendRecords(text, userId, zone);

        // 9. The gym: loads per exercise, for the card being written.
        appendGymLoads(text, userId);
    }

    /**
     * Le date segnate, in breve: chi scrive una scheda non ha bisogno delle regole della chat. Le righe portano già il
     * loro trattino, e l'ultima dice la prossima gara ({@link MarkedDates#nextRace}).
     */
    private void appendMarkedDates(StringBuilder text, MarkedDates.Window marked) {
        text.append("\nDATES THEY MARKED (races, tests, returns):\n");
        if (marked == null || marked.lines().isEmpty()) {
            text.append("- none\n");
        } else {
            marked.lines().forEach(line -> text.append(line).append('\n'));
        }
    }

    private void appendRecentTraining(StringBuilder text, UUID userId, LocalDate today, ZoneId zone) {
        List<HistoryRow> recent = training.since(userId, today.minusDays(TRAINING_DAYS - 1L), zone,
                MOST_TRAINING_ROWS);
        text.append("\nWHAT THEY ACTUALLY TRAINED IN THE LAST ").append(TRAINING_DAYS)
                .append(" DAYS, every source:\n");
        if (recent.isEmpty()) {
            text.append("- nothing recorded\n");
            return;
        }
        for (HistoryRow row : recent) {
            text.append("- ").append(row.when().atZone(zone).toLocalDate()).append(": ")
                    .append(row.isGym() ? "gym" : row.sport() == null ? "training" : row.sport().toLowerCase(Locale.ROOT));
            if (row.label() != null && !row.label().isBlank()) {
                text.append(" \"").append(row.label()).append('"');
            }
            if (row.distanceKm() != null) {
                text.append(", ").append(String.format(Locale.ROOT, "%.1f", row.distanceKm())).append(" km");
            }
            if (row.durationMin() != null) {
                text.append(", ").append(row.durationMin()).append(" min");
            }
            text.append('\n');
        }
    }

    private void appendVolumeAndLoad(StringBuilder text, UUID userId) {
        DashboardSummary summary = dashboard.summaryFor(userId);
        if (summary == null || !summary.hasData()) {
            text.append("\nWEEKLY VOLUME: no training recorded yet.\n");
            return;
        }
        text.append("\nWEEKLY RUNNING VOLUME, oldest first (the home's chart):\n");
        List<DashboardSummary.WeeklyVolumePoint> weeks = summary.weeklyVolumes();
        for (DashboardSummary.WeeklyVolumePoint week : weeks.subList(Math.max(0, weeks.size() - VOLUME_WEEKS), weeks.size())) {
            text.append("- ").append(week.weekLabel()).append(": ")
                    .append(String.format(Locale.ROOT, "%.1f", week.distanceKm())).append(" km, ")
                    .append(week.sessions()).append(" sessions\n");
        }
        Double ratio = summary.effectiveRatio();
        if (ratio != null) {
            text.append("LOAD RATIO (acute:chronic, computed by the server): ")
                    .append(String.format(Locale.ROOT, "%.2f", ratio)).append('\n');
        }
        Integer readiness = summary.readiness();
        if (readiness != null) {
            text.append("READINESS (0-100, computed by the server): ").append(readiness).append('\n')
                    .append(Condition.forThePrompt(summary.condition()));
        }
    }

    private void appendCheckUps(StringBuilder text, UUID userId) {
        List<DailyCheckIn> days = checkIns.lastDays(userId, CHECK_IN_DAYS);
        text.append("\nCHECK-UPS OVER THE LAST ").append(CHECK_IN_DAYS / 7).append(" WEEKS: ");
        if (days.isEmpty()) {
            text.append("none filled in.\n");
            return;
        }
        double sleep = 0;
        double fatigue = 0;
        Map<SorenessArea, Integer> sore = new EnumMap<>(SorenessArea.class);
        for (DailyCheckIn day : days) {
            sleep += day.getSleepQuality();
            fatigue += day.getFatigueLevel();
            for (SorenessArea area : SorenessArea.fromMask(day.getSorenessAreasMask())) {
                sore.merge(area, 1, Integer::sum);
            }
        }
        text.append(days.size()).append(" filled in; average sleep ")
                .append(String.format(Locale.ROOT, "%.1f", sleep / days.size())).append("/5, average fatigue ")
                .append(String.format(Locale.ROOT, "%.1f", fatigue / days.size())).append("/5");
        List<String> recurring = new ArrayList<>();
        int total = days.size();
        sore.forEach((area, count) -> {
            if (count * 3 >= total) {
                recurring.add(area.name().toLowerCase(Locale.ROOT) + " on " + count + " of " + total + " days");
            }
        });
        if (!recurring.isEmpty()) {
            text.append("; soreness reported in the ").append(String.join(", ", recurring));
        }
        text.append(".\n");
    }

    private void appendRecords(StringBuilder text, UUID userId, ZoneId zone) {
        Map<RecordArea, List<RecordRow>> records = history.records(userId, zone);
        text.append("\nRECORDS:\n");
        boolean any = false;
        for (Map.Entry<RecordArea, List<RecordRow>> area : records.entrySet()) {
            for (RecordRow row : area.getValue().stream().limit(MOST_RECORDS_PER_AREA).toList()) {
                any = true;
                text.append("- ").append(area.getKey().id()).append(", ").append(row.label()).append(": ")
                        .append(row.value());
                if (row.when() != null) {
                    text.append(" (").append(row.when()).append(')');
                }
                text.append('\n');
            }
        }
        if (!any) {
            text.append("- none yet\n");
        }
    }

    private void appendGymLoads(StringBuilder text, UUID userId) {
        List<TrainingPlanView> cards = plans.gym(userId);
        text.append("\nTHEIR GYM SCHEDULES AND WHAT THEY LIFT ON EACH EXERCISE (heaviest set in the last"
                + " sessions, and the most recent one):\n");
        if (cards.isEmpty()) {
            text.append("- no schedule yet\n");
            return;
        }
        int written = 0;
        for (TrainingPlanView card : cards.stream().limit(MOST_PLANS).toList()) {
            Map<UUID, LoadTrendView> trends = workouts.getObject().loadTrendsOfPlan(userId, card);
            text.append("- ").append(card.name()).append(":\n");
            for (PlanExerciseView exercise : card.exercises()) {
                if (written >= MOST_EXERCISES) {
                    text.append("  - (more exercises not listed)\n");
                    return;
                }
                written++;
                text.append("  - ").append(exercise.name());
                LoadTrendView trend = trends.get(exercise.id());
                if (trend == null || trend.sessions().isEmpty()) {
                    text.append(": never logged with a load\n");
                    continue;
                }
                LoadTrendView.Session last = trend.sessions().get(trend.sessions().size() - 1);
                BigDecimal heaviest = trend.sessions().stream().map(LoadTrendView.Session::kg)
                        .filter(kg -> kg != null).max(BigDecimal::compareTo).orElse(null);
                if (heaviest != null) {
                    text.append(": heaviest ").append(heaviest.stripTrailingZeros().toPlainString()).append(" kg");
                }
                if (last.kg() != null) {
                    text.append(", last ").append(last.kg().stripTrailingZeros().toPlainString()).append(" kg");
                    if (last.reps() != null) {
                        text.append(" x ").append(last.reps());
                    }
                    text.append(" on ").append(DAY.format(last.when()));
                }
                text.append('\n');
            }
        }
    }
}
