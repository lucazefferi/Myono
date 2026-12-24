package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;

import app.myono.dto.ActivitySummary;
import app.myono.dto.HeartRateZone;
import app.myono.dto.RunningForm;
import app.myono.model.SportType;
import app.myono.model.TelemetryMetric;
import app.myono.repository.TelemetryQueryRepository.Sample;

/**
 * Il coach legge un allenamento da dentro (15/10). Luca, con l'analisi di un altro assistente sulla stessa corsa -
 * il primo chilometro a 6:34 e l'ultimo a 5:24, il 61% in zona 4, 280 millisecondi a terra: <i>«Voglio capire perché
 * non siamo in grado di restituire un'esperienza come questa! Il coach deve andare nel dettaglio e analizzare i dati
 * di corsa importati o caricati»</i>. Il coach aveva le medie e i lap; del tempo di contatto gli si diceva che nessuna
 * fonte lo portava.
 */
class TheCoachReadsAWorkoutFromTheInsideTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID RUN = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    /** La corsa del 15/10, in piccolo: 24 minuti in progressione, il cuore che sale, il piede che si stacca prima. */
    private static WorkoutStretches.Inside progression(boolean fromScreenshot) {
        Map<TelemetryMetric, List<Sample>> series = new LinkedHashMap<>();
        List<Sample> speed = new ArrayList<>();
        List<Sample> heart = new ArrayList<>();
        List<Sample> contact = new ArrayList<>();
        List<Sample> cadence = new ArrayList<>();
        for (int t = 0; t <= 1440; t += 5) {
            double share = t / 1440.0;
            speed.add(new Sample(t, 2.55 + 0.53 * share));
            heart.add(new Sample(t, 135 + 25 * share));
            contact.add(new Sample(t, 285 - 50 * share));
            cadence.add(new Sample(t, 80 + 5 * share));
        }
        series.put(TelemetryMetric.HEART_RATE, heart);
        series.put(TelemetryMetric.SPEED, speed);
        series.put(TelemetryMetric.CADENCE, cadence);
        series.put(TelemetryMetric.GROUND_CONTACT, contact);
        return new WorkoutStretches.Inside(SportType.RUNNING.id(), 1471,
                List.of(new HeartRateZone(1, 95, 5), new HeartRateZone(2, 115, 10), new HeartRateZone(3, 132, 24),
                        new HeartRateZone(4, 147, 61), new HeartRateZone(5, 168, 0)),
                new RunningForm(new BigDecimal("84.0"), new BigDecimal("8.10"), 280), fromScreenshot, series);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object value) {
        return (List<Map<String, Object>>) value;
    }

    private static int seconds(Object pace) {
        String[] parts = ((String) pace).split(":");
        return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
    }

    @Test
    @DisplayName("le zone del cuore con i minuti, e le tre misure della corsa in centimetri e millisecondi")
    void theZonesAndTheForm() {
        Map<String, Object> shape = WorkoutStretches.toolShape(progression(false));

        assertThat(list(shape.get("heartRateZones")).get(3))
                .containsEntry("zone", 4).containsEntry("fromBpm", 147).containsEntry("percent", 61L)
                .containsEntry("minutes", 15.0);
        assertThat(shape.get("runningFormAverages")).isEqualTo(Map.of("groundContactMs", 280,
                "verticalOscillationCm", 8.4, "verticalRatioPercent", 8.1));
    }

    @Test
    @DisplayName("la corsa a tratti: il passo che scende, il piede che si stacca prima, la cadenza in passi")
    void theRunInStretches() {
        Map<String, Object> shape = WorkoutStretches.toolShape(progression(false));

        List<Map<String, Object>> stretches = list(shape.get("stretches"));
        assertThat(stretches).as("ventiquattro minuti, un tratto ogni cinque").hasSize(5);
        Map<String, Object> first = stretches.get(0);
        Map<String, Object> last = stretches.get(stretches.size() - 1);
        assertThat(first).containsEntry("fromMinute", 0);
        assertThat(last).containsEntry("toMinute", 24);
        assertThat(seconds(first.get("pacePerKm"))).as("la progressione: dal 6:2x al 5:3x")
                .isGreaterThan(seconds(last.get("pacePerKm")) + 40);
        assertThat((Long) first.get("groundContactMs")).isGreaterThan((Long) last.get("groundContactMs"));
        assertThat((Long) first.get("cadenceStepsPerMinute")).as("per gamba nel file, in passi per chi corre")
                .isBetween(158L, 164L);
        assertThat(shape).containsKeys("firstHalf", "secondHalf", "aerobicDecouplingPercent", "howToRead")
                .doesNotContainKey("approximate");
    }

    @Test
    @DisplayName("ricostruita da uno screenshot, la lettura dice che i valori sono vicini e non esatti")
    void aScreenshotIsApproximate() {
        assertThat(WorkoutStretches.toolShape(progression(true))).containsKey("approximate");
        assertThat(WorkoutStretches.toolShape(new WorkoutStretches.Inside(SportType.RUNNING.id(), 600, List.of(),
                RunningForm.NONE, true, Map.of()))).as("e senza niente da leggere, niente").isEmpty();
    }

    // ---------- la chat ----------

    private static ToolContext context() {
        return new ToolContext(Map.of(CoachTools.USER_ID_KEY, ATHLETE));
    }

    private static CoachTools tools(ActivityQueryService activities) {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        when(clock.today(ATHLETE)).thenReturn(LocalDate.of(2026, 10, 15));
        return new CoachTools(activities, null, null, null, clock);
    }

    private static ActivityQueryService aRun() {
        ActivityQueryService activities = mock(ActivityQueryService.class);
        ActivitySummary run = new ActivitySummary(RUN, Instant.parse("2026-10-15T16:15:00Z"),
                SportType.TRAIL.id(), null, 1471, 4020.0, 366.0, 147, 166, 40.0, 82, null, 300,
                "SCREENSHOT", null, null, null, null);
        when(activities.newest(eq(ATHLETE), any())).thenReturn(List.of(run));
        when(activities.runningForms(eq(ATHLETE), any())).thenReturn(Map.of(RUN,
                new RunningForm(new BigDecimal("84.0"), new BigDecimal("8.10"), 280)));
        when(activities.inside(RUN, ATHLETE)).thenReturn(progression(true));
        return activities;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> first(Map<String, Object> result) {
        return ((List<Map<String, Object>>) result.get("workouts")).get(0);
    }

    @Test
    @DisplayName("lo strumento del giorno dà la corsa intera: le cifre, le zone, i tratti, le due metà")
    void theToolReadsTheDayFromTheInside() {
        Map<String, Object> workout = first(tools(aRun()).getWorkoutAnalysis("2026-10-15", context()));

        assertThat(workout).containsEntry("distanceKm", 4.0)
                .containsKeys("runningForm", "heartRateZones", "stretches", "firstHalf", "secondHalf");
        assertThat(tools(aRun()).getWorkoutAnalysis("giovedì", context())).containsKey("error");
    }

    /**
     * <b>Anche la palestra si legge da dentro, fino a sei mesi</b> (07/11, Luca: «Il coach deve leggere anche contenuto
     * allenamento del passato» e «allarga un giorno letto da dentro a 6 mesi»): ogni esercizio con le serie fatte, chili per
     * ripetizioni, e il recupero; una serie non spuntata no. Prima di sei mesi fa la palestra non si legge.
     */
    @Test
    @DisplayName("lo strumento del giorno legge anche la palestra: «Squat: 80×5, 80×5 · rest 120s», fino a sei mesi")
    void theDayReadsTheGymToo() {
        app.myono.model.WorkoutSession gym = new app.myono.model.WorkoutSession(UUID.randomUUID(), ATHLETE, null,
                "Test di forza");
        app.myono.model.WorkoutExerciseLog squat = gym.addExercise(UUID.randomUUID(), null, "Squat");
        squat.addSet(UUID.randomUUID(), "5", new BigDecimal("80"), (short) 120).toggle();
        squat.addSet(UUID.randomUUID(), "5", new BigDecimal("80"), (short) 120).toggle();
        squat.addSet(UUID.randomUUID(), "5", new BigDecimal("85"), (short) 120);
        app.myono.model.WorkoutExerciseLog oneArm = gym.addExercise(UUID.randomUUID(), null, "Push down al cavo");
        oneArm.variant("braccio singolo");
        oneArm.addSet(UUID.randomUUID(), "10", new BigDecimal("20"), (short) 60).toggle();
        app.myono.repository.WorkoutSessionRepository sessions = mock(app.myono.repository.WorkoutSessionRepository.class);
        when(sessions.findByUserIdAndFinishedAtIsNotNullAndStartedAtBetweenOrderByStartedAtAsc(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(gym));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        when(clock.today(ATHLETE)).thenReturn(LocalDate.of(2026, 10, 15));
        CoachTools tools = new CoachTools(aRun(), null, null, sessions, clock);

        Map<String, Object> day = tools.getWorkoutAnalysis("2026-10-15", context());
        assertThat(day.get("gymSessions")).isEqualTo(List.of(Map.of("schedule", "Test di forza",
                "exercises", List.of("Squat: 80×5, 80×5 · rest 120s",
                        "Push down al cavo · braccio singolo: 20×10 · rest 60s"))));
        assertThat(tools.getWorkoutAnalysis("2026-04-01", context())).as("più di sei mesi fa").doesNotContainKey("gymSessions");
    }

    /** Il confronto che spiega una corsa è fra corse: 280 millisecondi al passo lento, 230 a quello veloce. */
    @Test
    @DisplayName("ogni corsa recente porta il suo tempo di contatto, l'oscillazione e il rapporto")
    void everyRecentRunCarriesItsForm() {
        Map<String, Object> workout = first(tools(aRun()).getRecentWorkouts(5, context()));

        assertThat(workout.get("runningForm")).isEqualTo(Map.of("groundContactMs", 280,
                "verticalOscillationCm", 8.4, "verticalRatioPercent", 8.1));
    }

    @Test
    @DisplayName("lo strumento non dice più al modello che il tempo di contatto non esiste")
    void theToolNoLongerDeniesTheForm() throws NoSuchMethodException {
        String recent = AiCoachToolCatalog.class
                .getMethod("getRecentWorkouts", int.class, ToolContext.class).getAnnotation(Tool.class).description();

        assertThat(recent).doesNotContain("NOT available").contains("runningForm").contains("getWorkoutAnalysis");
    }
}
