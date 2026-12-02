package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.ai.chat.model.ToolContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivityLap;
import app.myono.dto.ActivityLaps;
import app.myono.dto.ActivitySummary;
import app.myono.model.SportType;

/**
 * Il coach legge i lap, già fatti a parole.
 *
 * <p>Luca, 25/09, dopo i lap sulla pagina e dal telefono: <i>«E il coach deve leggerli»</i>. Una corsa
 * di ripetute letta solo come 10 km a 5:05 è una corsa lenta; letta a lap è quattro chilometri a 4:30
 * con il recupero in mezzo. I conti li fa Java, come per il passo: il tempo, i chilometri e il passo di
 * ogni lap, e quale è stato il più veloce e il più lento - un modello a cui si dà una colonna di tempi
 * divide, e sbaglia.
 */
class TheCoachReadsTheLapsTest {

    /** La tabella di Garmin del 25/09: sei chilometri e un moncone da dieci metri in fondo. */
    private static final ActivityLaps GARMIN = new ActivityLaps(List.of(
            new ActivityLap(1, 317.7, 1000.0), new ActivityLap(2, 309.8, 1000.0),
            new ActivityLap(3, 266.8, 1000.0), new ActivityLap(4, 273.2, 1000.0),
            new ActivityLap(5, 279.4, 1000.0), new ActivityLap(6, 290.1, 1000.0),
            new ActivityLap(7, 1.5, 10.0)));

    @Test
    @DisplayName("ogni lap con il suo tempo, i chilometri e il passo, già calcolati")
    void everyLapIsWrittenOut() {
        String lines = LapsForTheCoach.promptLines(GARMIN);

        assertThat(lines)
                .contains("7 laps")
                .contains("1: 5:17.7, 1.00 km, 5:18 /km")
                .contains("3: 4:26.8, 1.00 km, 4:27 /km")
                .contains("7: 0:01.5, 0.01 km")
                .contains("NEVER divide");
    }

    /**
     * Il più veloce e il più lento li dice Java, e fra i lap interi: il moncone da dieci metri in
     * fondo va a 2:30 al chilometro, e un coach che lo chiama «il lap più veloce» ha letto male.
     */
    @Test
    @DisplayName("il più veloce e il più lento fra i lap interi, senza il moncone finale")
    void fastestAndSlowestLeaveTheStubOut() {
        String lines = LapsForTheCoach.promptLines(GARMIN);

        assertThat(lines)
                .contains("Fastest full lap: 3 (4:27 /km)")
                .contains("slowest full lap: 1 (5:18 /km)");
    }

    @Test
    @DisplayName("un lap solo è l'allenamento intero, e non si scrive; nessun lap nemmeno")
    void oneLapIsNoLaps() {
        assertThat(LapsForTheCoach.promptLines(new ActivityLaps(List.of(new ActivityLap(1, 1800, 6000.0)))))
                .isEmpty();
        assertThat(LapsForTheCoach.promptLines(new ActivityLaps(List.of()))).isEmpty();
        assertThat(LapsForTheCoach.promptLines(null)).isEmpty();
        assertThat(LapsForTheCoach.toolShape(new ActivityLaps(List.of()))).isEmpty();
    }

    /**
     * Un tetto: un'ultramaratona in lap automatici sono cinquanta righe, e il coach paga ogni token.
     * I primi trenta, e quanti ne mancano; il più veloce e il più lento contano tutti.
     */
    @Test
    @DisplayName("al più trenta lap scritti, e quanti ne restano fuori")
    void aLongListIsCut() {
        List<ActivityLap> many = new ArrayList<>();
        for (int i = 1; i <= 45; i++) {
            many.add(new ActivityLap(i, i == 40 ? 240 : 330, 1000.0));
        }
        String lines = LapsForTheCoach.promptLines(new ActivityLaps(many));

        assertThat(lines).contains("30: ").doesNotContain("31: ")
                .contains("15 more laps not listed")
                .contains("Fastest full lap: 40 (4:00 /km)");
    }

    @Test
    @DisplayName("per lo strumento della chat, la stessa lettura in campi")
    void theToolGetsTheSameReading() {
        Map<String, Object> shape = LapsForTheCoach.toolShape(GARMIN);

        assertThat(shape).containsEntry("count", 7)
                .containsEntry("fastestFullLap", 3)
                .containsEntry("fastestPacePerKm", "4:27")
                .containsEntry("slowestFullLap", 1)
                .containsEntry("slowestPacePerKm", "5:18");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> laps = (List<Map<String, Object>>) shape.get("laps");
        assertThat(laps.get(0)).containsEntry("lap", 1).containsEntry("time", "5:17.7")
                .containsEntry("km", "1.00").containsEntry("pacePerKm", "5:18");
        assertThat(laps.get(6)).doesNotContainKey("pacePerKm").as("il moncone non ha un passo da citare");
    }

    // ---------- la chat ----------

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID RUN = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private static CoachTools tools(ActivityQueryService activities) {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        when(clock.today(ATHLETE)).thenReturn(LocalDate.of(2026, 9, 25));
        return new CoachTools(activities, null, null, null, clock);
    }

    private static ToolContext context() {
        return new ToolContext(Map.of(CoachTools.USER_ID_KEY, ATHLETE));
    }

    private static ActivityQueryService aRunWithLaps() {
        ActivityQueryService activities = mock(ActivityQueryService.class);
        ActivitySummary run = new ActivitySummary(RUN, Instant.parse("2026-09-25T07:35:00Z"),
                SportType.RUNNING.id(), null, 1739, 6010.0, 289.3, 158, 171, 62.0, 89, 400, 540,
                "WATCH", null, null, null, null);
        when(activities.newest(eq(ATHLETE), any())).thenReturn(List.of(run));
        when(activities.lapsOf(eq(ATHLETE), any())).thenReturn(Map.of(RUN, GARMIN));
        return activities;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> lapsOf(Map<String, Object> workout) {
        assertThat(workout.get("laps")).isInstanceOf(Map.class);
        return (Map<String, Object>) workout.get("laps");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> first(Map<String, Object> result) {
        return ((List<Map<String, Object>>) result.get("workouts")).get(0);
    }

    @Test
    @DisplayName("l'allenamento di oggi arriva alla chat con i suoi lap")
    void todaysWorkoutCarriesItsLaps() {
        Map<String, Object> workout = first(tools(aRunWithLaps()).getTodayWorkout(context()));

        assertThat(lapsOf(workout)).containsEntry("count", 7).containsEntry("fastestFullLap", 3);
    }

    /**
     * Gli ultimi dieci con tutti i lap sarebbero centinaia di righe a ogni domanda sull'allenamento
     * recente: dicono quanti ne hanno, e lo strumento del giorno li legge quando la domanda li chiede.
     */
    @Test
    @DisplayName("gli allenamenti recenti dicono quanti lap hanno, non li elencano")
    void recentWorkoutsSayHowManyLaps() {
        Map<String, Object> workout = first(tools(aRunWithLaps()).getRecentWorkouts(5, context()));

        assertThat(workout).containsEntry("lapCount", 7).doesNotContainKey("laps");
    }

    @Test
    @DisplayName("i lap di un giorno: gli allenamenti di quel giorno, nel fuso dell'atleta")
    void theLapsOfADay() {
        ActivityQueryService activities = aRunWithLaps();

        Map<String, Object> workout = first(tools(activities).getWorkoutLaps("2026-09-23", context()));

        assertThat(lapsOf(workout)).containsEntry("count", 7);
        org.mockito.Mockito.verify(activities).newest(eq(ATHLETE), argThat(filter ->
                LocalDate.of(2026, 9, 23).equals(filter.from()) && LocalDate.of(2026, 9, 23).equals(filter.to())
                        && ROME.equals(filter.zone())));
        assertThat(tools(activities).getWorkoutLaps("martedì", context())).containsKey("error");
    }

    // ---------- la carta dell'ultima seduta ----------

    private static DashboardCommentService home(ActivityQueryService activities) {
        return new DashboardCommentService(
                mock(app.myono.repository.DashboardCommentRepository.class), mock(OneShotCoach.class),
                mock(DashboardService.class, org.mockito.Mockito.RETURNS_DEEP_STUBS),
                mock(NutritionService.class), mock(DailyEnergyService.class),
                mock(TrainingPlanService.class), mock(WorkoutSessionService.class),
                mock(app.myono.repository.UserGoalRepository.class), mock(MemoryService.class),
                mock(AthleteClock.class), mock(UserService.class), mock(TrainingHistoryService.class),
                mock(NextWorkoutService.class), mock(PlannedSessionService.class),
                mock(WeightLogService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(AthleteEventService.class), new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)),
                new CoachTopicPolicy(), activities, new DaysOff(new app.myono.service.WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))));
    }

    /**
     * Davide, 22/11: la corsa arrivata da Salute con la sola distanza e il tempo, e un commento in Home «estremamente generico e
     * inutile». La carta dice al modello che la seduta ha solo quello, e lui la legge con quello (READ_THE_DETAIL); una corsa
     * con battito e giri no, e quella si smonta.
     */
    @Test
    @DisplayName("una corsa con la sola distanza e il tempo lo dice alla carta; una con battito e giri no")
    void aRunWithOnlyTheBasicsSaysSo() {
        ActivityQueryService activities = mock(ActivityQueryService.class);
        ActivitySummary bare = new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-11-21T14:44:00Z"),
                SportType.RUNNING.id(), null, 2293, 7010.0, 327.0, null, null, null, null, null, 574,
                "HEALTHKIT", null, null, null, null);
        when(activities.lapsOf(eq(ATHLETE), any())).thenReturn(Map.of());

        StringBuilder text = new StringBuilder();
        home(activities).appendSessions(text, ATHLETE, List.of(bare), 1, ROME, LocalDate.of(2026, 11, 21));
        assertThat(bare.onlyTheBasics()).isTrue();
        assertThat(text.toString()).contains(DashboardCommentService.ONLY_THE_BASICS);

        ActivityQueryService withLaps = aRunWithLaps();
        ActivitySummary measured = withLaps.newest(ATHLETE, null).get(0);
        StringBuilder rich = new StringBuilder();
        home(withLaps).appendSessions(rich, ATHLETE, List.of(measured), 1, ROME, LocalDate.of(2026, 9, 25));
        assertThat(measured.onlyTheBasics()).isFalse();
        assertThat(rich.toString()).doesNotContain(DashboardCommentService.ONLY_THE_BASICS);
    }

    /**
     * Il segno solo sulle sedute di cui si sono cercati i giri (22/11): le altre, piu' vecchie, il riquadro le elenca per
     * contesto senza i giri, e il segno diceva «niente giri» anche di una seduta che li aveva. E' la regola della riga che
     * chiede gli screenshot sotto la carta, che guarda la seduta piu' recente.
     */
    @Test
    @DisplayName("il segno «solo distanza, tempo e passo» va solo sulle sedute di cui si sono cercati i giri")
    void theMarkIsOnlyWhereTheLapsWereLookedFor() {
        ActivityQueryService activities = mock(ActivityQueryService.class);
        ActivitySummary newest = new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-11-21T14:44:00Z"),
                SportType.RUNNING.id(), null, 2293, 7010.0, 327.0, null, null, null, null, null, 574,
                "HEALTHKIT", null, null, null, null);
        ActivitySummary older = new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-11-19T14:44:00Z"),
                SportType.RUNNING.id(), null, 1800, 5000.0, 360.0, null, null, null, null, null, 400,
                "HEALTHKIT", null, null, null, null);
        when(activities.lapsOf(eq(ATHLETE), any())).thenReturn(Map.of());

        StringBuilder text = new StringBuilder();
        home(activities).appendSessions(text, ATHLETE, List.of(newest, older), 1, ROME, LocalDate.of(2026, 11, 21));

        assertThat(text.toString().split(java.util.regex.Pattern.quote(DashboardCommentService.ONLY_THE_BASICS), -1))
                .as("una volta, sotto la seduta di cui si sono cercati i giri")
                .hasSize(2);
    }

    @Test
    @DisplayName("la carta dell'ultima seduta legge i lap della seduta, sotto al suo riepilogo")
    void theLastSessionCardReadsTheLaps() {
        ActivityQueryService activities = aRunWithLaps();
        ActivitySummary run = activities.newest(ATHLETE, null).get(0);

        StringBuilder text = new StringBuilder();
        home(activities).appendSessions(text, ATHLETE, List.of(run), 1, ROME, LocalDate.of(2026, 9, 25));

        String block = text.toString();
        assertThat(block).contains("- Average pace: 4:49 min/km")
                .contains("7 laps").contains("3: 4:26.8, 1.00 km, 4:27 /km")
                .contains("Fastest full lap: 3 (4:27 /km)");
        assertThat(block.indexOf("7 laps")).as("sotto alla seduta").isGreaterThan(block.indexOf("Average pace"));
    }

    /**
     * I lap delle sedute di oggi, o della più recente: quelle dei giorni prima sono il contesto, e i
     * loro lap sarebbero righe pagate a ogni rigenerazione della carta per una seduta di cui non parla.
     */
    @Test
    @DisplayName("le sedute dei giorni prima restano senza lap")
    void theEarlierSessionsStayWithoutLaps() {
        StringBuilder text = new StringBuilder();
        ActivityQueryService activities = aRunWithLaps();
        home(activities).appendSessions(text, ATHLETE, List.of(activities.newest(ATHLETE, null).get(0)), 0,
                ROME, LocalDate.of(2026, 9, 25));

        // La riga dei lap per intero: «laps» da solo si trova dentro a «Elapsed time».
        assertThat(text.toString()).contains("- Average pace").doesNotContain("- Laps, as the watch");
    }

    /**
     * E la carta le chiama così: l'allenamento da valutare con i suoi lap, le sedute dello stesso sport prima di lui senza
     * (dal 02/12, «Valuta questo allenamento»: era tutta la giornata di oggi). Letto sul sorgente, perché il ramo intero
     * vuole mezza home finta; il contesto eseguito lo prova {@code TheWorkoutIsAssessedOnItsOwnTest}.
     */
    @Test
    @DisplayName("la carta chiede i lap dell'allenamento che valuta, non di quelli prima")
    void theCardAsksForTheRightLaps() throws java.io.IOException {
        String source = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/java/app/myono/service/DashboardCommentService.java"));
        String branch = source.substring(source.indexOf("void appendTheWorkoutAlone("),
                source.indexOf("static String trendAgainst("));

        assertThat(branch).contains("appendSessions(text, userId, List.of(workout), 1, zone, today)")
                .contains("alike.forEach(earlier -> appendSession(text, earlier, zone, today))");
    }
}
