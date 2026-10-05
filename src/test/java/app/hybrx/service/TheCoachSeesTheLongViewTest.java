package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.ObjectProvider;

import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.CycleWeek;
import app.hybrx.dto.DailyCheckInView;
import app.hybrx.dto.RecordRow;
import app.hybrx.dto.ResultView;
import app.hybrx.model.AthleteInjury;
import app.hybrx.model.CyclePhase;
import app.hybrx.model.EventKind;
import app.hybrx.model.MacroCycle;
import app.hybrx.model.ProgrammeAdjustment;
import app.hybrx.model.ProgrammeFeedback;
import app.hybrx.model.RaceGoal;
import app.hybrx.model.RecordArea;
import app.hybrx.model.SportType;
import app.hybrx.model.WeightEntry;
import app.hybrx.repository.ProgrammeFeedbackRepository;

/**
 * Il coach vede anche la storia lunga, quando la domanda la chiede: i record e le gare passate, i
 * check-up delle settimane, gli infortuni chiusi, le pesate, il blocco di preparazione con quello che
 * l'atleta ne ha detto (contesto del coach, passo 3, 25/09: <i>«il coach deve poter vedere tutto
 * dello user»</i>).
 *
 * <p>Prima non c'era modo: «sono più in forma di quando ho corso la mezza a marzo?» non aveva una
 * risposta con i numeri, perché i risultati delle gare e i record non arrivavano al modello per
 * nessuna strada. Ogni strumento qui chiede ai servizi l'atleta del contesto e nessun altro, e ha un
 * tetto: si paga solo quando la domanda lo chiede, ma allora si paga tutto quello che restituisce.
 */
class TheCoachSeesTheLongViewTest {

    private final UUID athlete = UUID.randomUUID();
    private final ToolContext context = new ToolContext(Map.of(CoachTools.USER_ID_KEY, athlete));
    private final LocalDate today = LocalDate.of(2026, 9, 25);

    private final HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
    private final AthleteEventService events = mock(AthleteEventService.class);
    private final AthleteResultService results = mock(AthleteResultService.class);
    private final DailyCheckInService checkIns = mock(DailyCheckInService.class);
    private final WeightLogService weights = mock(WeightLogService.class);
    private final MacroCycleService cycles = mock(MacroCycleService.class);
    private final ProgrammeFeedbackRepository feedback = mock(ProgrammeFeedbackRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final RaceRuns raceRuns = mock(RaceRuns.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<DailyCheckInService> checkInsByName = mock(ObjectProvider.class);
    private final TrainingPlanService plans = mock(TrainingPlanService.class);
    private final WorkoutSessionService workouts = mock(WorkoutSessionService.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<WorkoutSessionService> workoutsByName = mock(ObjectProvider.class);
    private final AthleteLanguage language = mock(AthleteLanguage.class);
    private final CoachLongView view =
            new CoachLongView(history, events, results, checkInsByName, weights, cycles, feedback, clock,
                    plans, workoutsByName, raceRuns, new ExerciseLookup(
                            new ExerciseCatalog(new com.fasterxml.jackson.databind.ObjectMapper()), messages(), language));

    private static org.springframework.context.support.ReloadableResourceBundleMessageSource messages() {
        var source = new org.springframework.context.support.ReloadableResourceBundleMessageSource();
        source.setBasename("file:" + java.nio.file.Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    {
        when(checkInsByName.getObject()).thenReturn(checkIns);
        when(workoutsByName.getObject()).thenReturn(workouts);
        when(language.of(any())).thenReturn(app.hybrx.model.SupportedLanguage.ITALIAN);
        when(clock.zoneOf(athlete)).thenReturn(ZoneId.of("Europe/Rome"));
        when(clock.today(athlete)).thenReturn(today);
    }

    @Test
    @DisplayName("i record per area, con un tetto, e le gare passate con il loro tempo")
    @SuppressWarnings("unchecked")
    void recordsAndRaces() {
        List<RecordRow> runs = IntStream.range(0, 30)
                .mapToObj(i -> new RecordRow(null, "Corsa " + i, "21:4" + (i % 10), today.minusDays(i),
                        "DETECTED", null, BigDecimal.valueOf(i), app.hybrx.model.RecordMeasure.TIME))
                .toList();
        when(history.records(eq(athlete), any())).thenReturn(Map.of(RecordArea.RUN, runs));
        UUID half = UUID.randomUUID();
        when(events.pastRaces(athlete, 0, CoachLongView.MOST_RACES)).thenReturn(List.of(
                new AthleteEventView(half, LocalDate.of(2026, 3, 15), EventKind.RACE, "Mezza di Verona",
                        null, SportType.RUNNING, -194, null, null, null, false)));
        when(events.pastRaceCount(athlete)).thenReturn(4L);
        when(results.byEvent(eq(athlete), anyList())).thenReturn(Map.of(half,
                new ResultView("1:42:10", new BigDecimal("21.1"), (short) 168, null, null)));
        // La corsa dell'orologio della gara (04/10: «il coach non usa il collegamento gara–corsa: sistema»).
        app.hybrx.dto.ActivitySummary run = new app.hybrx.dto.ActivitySummary(UUID.randomUUID(),
                java.time.Instant.parse("2026-03-15T08:31:00Z"), "RUNNING", null, 6_130, 21_100.0, 290.0, 168, 181,
                null, 86, 280, null, "STRAVA", null, null, 410, 120.0);
        when(raceRuns.forRaces(eq(athlete), anyList())).thenReturn(Map.of(half,
                new app.hybrx.dto.RaceRun(List.of(run), run)));

        Map<String, Object> found = view.getRecordsAndRaces(null, context);

        Map<String, List<?>> records = (Map<String, List<?>>) found.get("records");
        assertThat(records.get("run")).hasSize(CoachLongView.MOST_RECORDS_PER_AREA);
        List<Map<String, Object>> races = (List<Map<String, Object>>) found.get("pastRaces");
        assertThat(races).singleElement().satisfies(race -> {
            assertThat(race).containsEntry("title", "Mezza di Verona").containsEntry("date", "2026-03-15");
            assertThat((Map<String, Object>) race.get("result")).containsEntry("time", "1:42:10");
            assertThat((Map<String, Object>) race.get("workoutRecordedForIt")).as("la corsa della gara, con le cifre dei grafici")
                    .containsEntry("date", "2026-03-15").containsEntry("cadenceStepsPerMinute", 172)
                    .containsEntry("maxPowerWatts", 410).containsEntry("elevationGainMetres", 120L);
        });
        assertThat(found).containsEntry("pastRacesInTotal", 4L);
    }

    @Test
    @DisplayName("i check-up delle settimane, giorno per giorno, con le parole dell'atleta accorciate")
    @SuppressWarnings("unchecked")
    void checkInHistory() {
        when(checkIns.days(athlete, 30)).thenReturn(List.of(new DailyCheckInView(today, 2, 4, 3, 4, 2,
                null, "x".repeat(1_000), null)));

        Map<String, Object> found = view.getCheckInHistory(30, context);

        assertThat((List<Map<String, Object>>) found.get("days")).singleElement().satisfies(day -> {
            assertThat(day).containsEntry("date", "2026-09-25").containsEntry("sleep", 2);
            assertThat((String) day.get("feedback")).hasSize(CoachLongView.MOST_NOTE_CHARS);
        });
    }

    @Test
    @DisplayName("gli infortuni, anche quelli chiusi, con il giorno in cui sono guariti")
    @SuppressWarnings("unchecked")
    void injuryHistory() {
        AthleteInjury calf = new AthleteInjury(athlete, "Polpaccio sinistro", LocalDate.of(2026, 3, 2), "in salita");
        calf.resolvedOn(LocalDate.of(2026, 4, 10));
        when(history.injuries(athlete, 0)).thenReturn(List.of(calf));
        when(history.injuryCount(athlete)).thenReturn(1L);

        Map<String, Object> found = view.getInjuryHistory(context);

        assertThat((List<Map<String, Object>>) found.get("injuries")).singleElement()
                .satisfies(injury -> assertThat(injury).containsEntry("name", "Polpaccio sinistro")
                        .containsEntry("resolvedOn", "2026-04-10"));
    }

    @Test
    @DisplayName("le pesate, una per una, e l'obiettivo")
    @SuppressWarnings("unchecked")
    void weightHistory() {
        when(weights.readingsOnChart(athlete)).thenReturn(List.of(
                new WeightEntry(athlete, LocalDate.of(2026, 9, 1), new BigDecimal("78.4")),
                new WeightEntry(athlete, LocalDate.of(2026, 9, 20), new BigDecimal("77.1"))));

        Map<String, Object> found = view.getWeightHistory(context);

        assertThat((List<Map<String, Object>>) found.get("readings")).hasSize(2)
                .first().satisfies(reading -> assertThat(reading).containsEntry("kg", new BigDecimal("78.4")));
    }

    @Test
    @DisplayName("il blocco di preparazione, la settimana di oggi, e quello che l'atleta ne ha detto")
    @SuppressWarnings("unchecked")
    void preparationBlock() {
        MacroCycle cycle = new MacroCycle(athlete, RaceGoal.MARATHON, LocalDate.of(2026, 9, 7),
                LocalDate.of(2026, 11, 29));
        when(cycles.current(athlete)).thenReturn(Optional.of(cycle));
        CycleWeek third = new CycleWeek(3, 12, CyclePhase.BUILD, false, LocalDate.of(2026, 9, 21),
                LocalDate.of(2026, 9, 27));
        when(cycles.blockFor(athlete)).thenReturn(List.of(third));
        when(feedback.findForTheCoach(athlete, cycle.getId())).thenReturn(List.of(
                new ProgrammeFeedback(cycle.getId(), (short) 2, ProgrammeAdjustment.LESS_VOLUME, "gambe vuote")));

        Map<String, Object> found = view.getPreparationBlock(context);

        assertThat(found).containsEntry("active", true).containsEntry("raceOn", "2026-11-29")
                .containsEntry("currentWeek", 3);
        assertThat((List<Map<String, Object>>) found.get("athleteFeedback")).singleElement()
                .satisfies(said -> assertThat(said).containsEntry("week", 2).containsEntry("note", "gambe vuote"));
    }

    @Test
    @DisplayName("senza un blocco aperto lo dice, invece di un elenco vuoto da interpretare")
    void noBlock() {
        when(cycles.current(athlete)).thenReturn(Optional.empty());

        assertThat(view.getPreparationBlock(context)).containsEntry("active", false);
    }

    /**
     * Lo storico di un esercizio chiesto in inglese trova quello della scheda scritto in italiano; un nome che non c'è
     * risponde con il simile e la frase del server, e senza nemmeno un simile con i nomi per il modello (04/10).
     */
    @Test
    @DisplayName("lo storico: «bench press» trova la «Panca piana», «panca» la sola «panca personal» come simile")
    @SuppressWarnings("unchecked")
    void theHistoryOfAnExerciseInBothLanguages() {
        UUID card = UUID.randomUUID();
        UUID bench = UUID.randomUUID();
        when(plans.all(athlete)).thenReturn(List.of(new app.hybrx.dto.TrainingPlanView(card, "Spinta", null,
                List.of(new app.hybrx.dto.PlanExerciseView(bench, "Panca piana", null, List.of(), null)), 0)));
        when(workouts.loadTrendOfPlanExercise(athlete, card, bench)).thenReturn(Optional.of(
                new app.hybrx.dto.LoadTrendView("Panca piana", List.of(new app.hybrx.dto.LoadTrendView.Session(
                        java.time.LocalDateTime.of(2026, 9, 20, 18, 0), new BigDecimal("80"), "8", false)))));

        Map<String, Object> exact = view.getExerciseHistory("bench press", context);
        assertThat(exact).containsEntry("match", "exact").containsEntry("exercise", "Panca piana")
                .containsEntry("heaviestKgInTheLastSessions", "80").doesNotContainKey("sayFirst");

        when(plans.all(athlete)).thenReturn(List.of(new app.hybrx.dto.TrainingPlanView(card, "Spinta", null,
                List.of(new app.hybrx.dto.PlanExerciseView(bench, "Panca personal", null, List.of(), null)), 0)));
        Map<String, Object> similar = view.getExerciseHistory("panca", context);
        assertThat(similar).containsEntry("match", "similar").containsEntry("exercise", "Panca personal")
                .containsEntry("sayFirst", "Non ho un esercizio che si chiama «panca»; il più simile è «Panca personal».");

        Map<String, Object> none = view.getExerciseHistory("distensioni", context);
        assertThat(none).containsEntry("match", "none");
        assertThat((List<String>) none.get("athleteExercises")).containsExactly("Panca personal");
    }

    @Test
    @DisplayName("il record di un esercizio: «panca piana» trova «Bench press», senza le gare")
    @SuppressWarnings("unchecked")
    void theRecordOfOneExercise() {
        when(history.records(eq(athlete), any())).thenReturn(Map.of(RecordArea.GYM, List.of(
                new RecordRow(null, "Bench press", "90 kg", today, "DETECTED", null, new BigDecimal("90"),
                        app.hybrx.model.RecordMeasure.LOAD),
                new RecordRow(null, "Squat", "120 kg", today, "DETECTED", null, new BigDecimal("120"),
                        app.hybrx.model.RecordMeasure.LOAD))));

        Map<String, Object> found = view.getRecordsAndRaces("panca piana", context);

        assertThat(found).containsEntry("match", "exact").doesNotContainKey("pastRaces");
        assertThat((List<Map<String, Object>>) found.get("gymRecords")).singleElement()
                .satisfies(row -> assertThat(row).containsValue("Bench press"));
    }
}
