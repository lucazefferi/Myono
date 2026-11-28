package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

import app.myono.dto.ActivitySummary;
import app.myono.model.SportType;

/**
 * Il coach legge ogni allenamento, di qualunque data, con tutto quello che mostrano i grafici.
 *
 * <p>Luca, 04/10, con la risposta della chat a <i>«come era la cadenza quando ho iniziato a
 * correre?»</i>: <i>«non ho accesso ai dati specifici sulla tua cadenza»</i>. Era vero: ogni strumento
 * partiva dal più nuovo e si fermava a dieci, quello del giorno voleva una data che il coach non
 * sapeva, e la ricerca guarda le note, non gli allenamenti. Poi: <i>«deve valere per tutti i dati
 * presenti nei grafici»</i> - frequenza, passo, potenza, cadenza, quota.
 */
class TheCoachReadsEveryWorkoutTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private static CoachTools tools(ActivityQueryService activities) {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        when(clock.today(ATHLETE)).thenReturn(LocalDate.of(2026, 10, 4));
        return new CoachTools(activities, null, null, null, clock);
    }

    private static ToolContext context() {
        return new ToolContext(Map.of(CoachTools.USER_ID_KEY, ATHLETE));
    }

    private static ActivitySummary workout(String sport, String at, Integer cadence, Integer power,
            Integer maxPower, Double climb, Integer maxHr) {
        return new ActivitySummary(UUID.randomUUID(), Instant.parse(at), sport, null, 3_000, 8_000.0, 375.0,
                150, maxHr, null, cadence, power, null, "FIT_UPLOAD", null, null, maxPower, climb);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> workouts(Map<String, Object> answer) {
        return (List<Map<String, Object>>) answer.get("workouts");
    }

    /**
     * «Quando ho iniziato a correre?»: senza inizio si legge dal primo registrato, in avanti, con la
     * cadenza in passi con tutti e due i piedi.
     */
    @Test
    @DisplayName("con oldestFirst legge dal primo allenamento registrato, dal più vecchio, con la cadenza")
    void fromTheFirstWorkoutOnRecord() {
        ActivityQueryService activities = mock(ActivityQueryService.class);
        ActivitySummary first = workout("RUNNING", "2025-11-03T07:00:00Z", 76, null, null, null, null);
        ActivitySummary second = workout("RUNNING", "2025-11-06T07:00:00Z", 78, null, null, null, null);
        when(activities.oldest(eq(ATHLETE), any(), anyInt())).thenReturn(List.of(first, second));

        Map<String, Object> answer = tools(activities).getWorkoutsBetween(null, "", "RUNNING", null, true, context());

        verify(activities).oldest(eq(ATHLETE), argThat(filter -> filter.from() == null && LocalDate.of(2026, 10, 4).equals(filter.to())
                && "RUNNING".equals(filter.sportType()) && ROME.equals(filter.zone())),
                eq(CoachTools.MAX_IN_PERIOD + 1));
        assertThat(answer).containsEntry("from", "the first workout on record").containsEntry("order", "oldest first")
                .containsEntry("more", false);
        assertThat(workouts(answer)).extracting(row -> row.get("date")).containsExactly("2025-11-03", "2025-11-06");
        assertThat(workouts(answer).get(0)).containsEntry("cadenceStepsPerMinute", 152);
    }

    /** Ogni cifra dei grafici, nell'unità dello sport; e niente dove il dispositivo non ha registrato. */
    @Test
    @DisplayName("ogni allenamento porta frequenza massima, cadenza, potenza e dislivello, solo se registrati")
    void everyFigureOfTheCharts() {
        ActivityQueryService activities = mock(ActivityQueryService.class);
        ActivitySummary trail = workout("TRAIL", "2026-05-03T07:00:00Z", 82, 231, 540, 612.4, 172);
        ActivitySummary ride = workout("CYCLING", "2026-05-04T07:00:00Z", 88, 190, null, null, null);
        ActivitySummary bare = workout("RUNNING", "2026-05-05T07:00:00Z", null, null, null, null, null);
        when(activities.newest(eq(ATHLETE), any(), anyInt())).thenReturn(List.of(trail, ride, bare));

        List<Map<String, Object>> rows = workouts(
                tools(activities).getWorkoutsBetween("2026-05-01", "2026-05-31", null, null, null, context()));

        assertThat(rows.get(0))
                .as("il trail è a piedi: 82 per gamba sono 164 passi, come sul suo grafico")
                .containsEntry("cadenceStepsPerMinute", 164)
                .containsEntry("maxHeartRateBpm", 172)
                .containsEntry("avgPowerWatts", 231)
                .containsEntry("maxPowerWatts", 540)
                .containsEntry("elevationGainMetres", 612L)
                .containsKey("strideLengthMetres")
                .doesNotContainKey("avgCadenceRpm");
        assertThat(rows.get(1)).as("la pedivella non si raddoppia").containsEntry("avgCadenceRpm", 88)
                .doesNotContainKey("cadenceStepsPerMinute").doesNotContainKey("maxPowerWatts");
        assertThat(rows.get(2)).doesNotContainKeys("cadenceStepsPerMinute", "avgPowerWatts", "maxPowerWatts",
                "elevationGainMetres", "maxHeartRateBpm");
    }

    /** Gli allenamenti recenti sono la stessa forma: le cifre nuove arrivano anche lì. */
    @Test
    @DisplayName("anche gli allenamenti recenti portano tutte le cifre dei grafici")
    void theRecentOnesToo() {
        ActivityQueryService activities = mock(ActivityQueryService.class);
        when(activities.newest(eq(ATHLETE), any()))
                .thenReturn(List.of(workout("RUNNING", "2026-10-03T07:00:00Z", 81, 250, 610, 85.0, 181)));

        Map<String, Object> row = workouts(tools(activities).getRecentWorkouts(5, context())).get(0);

        assertThat(row).containsEntry("cadenceStepsPerMinute", 162).containsEntry("avgPowerWatts", 250)
                .containsEntry("maxPowerWatts", 610).containsEntry("elevationGainMetres", 85L)
                .containsEntry("maxHeartRateBpm", 181);
    }

    /** Un tetto, e il segno che il periodo ne ha altri: si restringe e si rilegge. */
    @Test
    @DisplayName("al più quindici, e 'more' dice che il periodo ne ha altri")
    void aLongPeriodIsCut() {
        ActivityQueryService activities = mock(ActivityQueryService.class);
        List<ActivitySummary> many = new ArrayList<>();
        // Dal più recente, come le dà il database: il taglio deve lasciare fuori il più vecchio.
        for (int i = CoachTools.MAX_IN_PERIOD; i >= 0; i--) {
            many.add(workout("RUNNING", Instant.parse("2026-04-01T07:00:00Z").plusSeconds(86_400L * i).toString(),
                    80, null, null, null, null));
        }
        when(activities.newest(eq(ATHLETE), any(), anyInt())).thenReturn(many);

        Map<String, Object> answer = tools(activities).getWorkoutsBetween("2026-04-01", null, null, null, null, context());

        assertThat(workouts(answer)).hasSize(CoachTools.MAX_IN_PERIOD);
        assertThat(workouts(answer).get(0)).as("il più recente in testa").containsEntry("date", "2026-04-16");
        assertThat(workouts(answer)).as("e il più vecchio è quello tagliato").extracting(row -> row.get("date"))
                .doesNotContain("2026-04-01");
        assertThat(answer).containsEntry("more", true).containsEntry("sport", "every sport")
                .containsEntry("to", "today");
    }

    /** Le date e lo sport li scrive il modello: si leggono soltanto, e uno sbagliato si ridice. */
    @Test
    @DisplayName("una data che non si capisce, un periodo al contrario o uno sport che non c'è sono errori")
    void whatTheModelWroteIsReadNotGuessed() {
        ActivityQueryService activities = mock(ActivityQueryService.class);
        CoachTools tools = tools(activities);

        assertThat(tools.getWorkoutsBetween("maggio", null, null, null, null, context())).containsKey("error");
        assertThat(tools.getWorkoutsBetween("2026-06-01", "2026-05-01", null, null, null, context())).containsKey("error");
        assertThat(tools.getWorkoutsBetween(null, null, "corsa in montagna", null, null, context())).containsKey("error");
        verify(activities, never()).newest(any(), any(), anyInt());

        when(activities.newest(eq(ATHLETE), any(), anyInt())).thenReturn(List.of());
        tools.getWorkoutsBetween(null, null, "TrailRun", null, null, context());
        verify(activities).newest(eq(ATHLETE), argThat(filter -> SportType.TRAIL.id().equals(filter.sportType())),
                anyInt());
    }

    /**
     * Luca, 04/10: <i>«se lo user specifica un lasso di tempo bene specifico (da a) o (negli ultimi x mesi)
     * (un anno fa) la ricerca si deve adattare»</i>. I totali del periodo li conta il database su tutti gli
     * allenamenti, con le cifre dei grafici nell'unità di chi le legge: la media di otto mesi non la fa il
     * modello su quindici righe.
     */
    @Test
    @DisplayName("i totali del periodo intero, per disciplina, con tutte le cifre dei grafici")
    void thePeriodTotalsCountEverything() {
        ActivityQueryService activities = mock(ActivityQueryService.class);
        when(activities.newest(eq(ATHLETE), any(), anyInt())).thenReturn(List.of());
        when(activities.periodBySport(eq(ATHLETE), any(), any())).thenReturn(List.of(
                new app.myono.repository.ActivityQueryRepository.SportPeriod("RUNNING", 42, 380_000, 335.0, 158,
                        127_300L, 186, 81.4, 301, 612, 2_450.0),
                new app.myono.repository.ActivityQueryRepository.SportPeriod("CYCLING", 3, 150_000, 120.0, null,
                        18_000L, null, 86.0, null, null, null),
                // Un motocross dal vivo col GPS (15/11): 60 km in 1h12, cioe' «1:12 al km» se qualcuno fa la divisione.
                new app.myono.repository.ActivityQueryRepository.SportPeriod("OTHER", 2, 60_000, 72.0, null,
                        4_320L, null, null, null, null, null)));

        Map<String, Object> answer = tools(activities).getWorkoutsBetween("2026-02-01", "2026-09-30", null, null,
                null, context());

        verify(activities).periodBySport(ATHLETE,
                LocalDate.of(2026, 2, 1).atStartOfDay(ROME).toInstant(),
                LocalDate.of(2026, 10, 1).atStartOfDay(ROME).toInstant());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> totals = (List<Map<String, Object>>) answer.get("periodTotals");
        assertThat(totals.get(0))
                .containsEntry("sport", "RUNNING").containsEntry("sessions", 42)
                .containsEntry("movingTime", "35:21:40")
                .containsEntry("avgCadenceStepsPerMinute", 163L)
                .containsEntry("maxHeartRateBpm", 186)
                .containsEntry("avgPowerWatts", 301).containsEntry("maxPowerWatts", 612)
                .containsEntry("elevationGainMetres", 2450L);
        assertThat(totals.get(1)).as("la pedivella non si raddoppia, e niente chiave dove niente è registrato")
                .containsEntry("avgCadenceRpm", 86L).doesNotContainKeys("avgPowerWatts", "maxHeartRateBpm");
        assertThat(totals.get(0)).containsEntry("paceSecPerKm", 335.0);
        assertThat(totals.get(2)).as("uno sport «Altro» ha i km e il tempo, mai un passo: non e' una corsa da record")
                .containsEntry("sport", "OTHER").containsEntry("distanceKm", 60.0).containsEntry("movingTime", "1:12:00")
                .doesNotContainKey("paceSecPerKm");
        assertThat(answer.get("periodTotalsNote").toString()).contains("Never average the listed workouts");
    }

    /** «Negli ultimi tre mesi»: i mesi li conta Java, fino a oggi; fuori da 1-36 è un errore da ridire. */
    @Test
    @DisplayName("gli ultimi N mesi li conta il server, e un numero fuori misura è un errore")
    void theLastMonthsAreCountedByTheServer() {
        ActivityQueryService activities = mock(ActivityQueryService.class);
        when(activities.newest(eq(ATHLETE), any(), anyInt())).thenReturn(List.of());
        CoachTools tools = tools(activities);

        Map<String, Object> answer = tools.getWorkoutsBetween("2020-01-01", null, "RUNNING", 3, null, context());

        verify(activities).newest(eq(ATHLETE), argThat(filter -> LocalDate.of(2026, 7, 4).equals(filter.from())
                && LocalDate.of(2026, 10, 4).equals(filter.to())), anyInt());
        assertThat(answer).containsEntry("from", "2026-07-04").containsEntry("to", "2026-10-04");
        assertThat(tools.getWorkoutsBetween(null, null, null, 0, null, context())).containsKey("error");
        assertThat(tools.getWorkoutsBetween(null, null, null, 37, null, context())).containsKey("error");
    }

    /**
     * Ogni strumento che legge allenamenti scrive i giorni che ha letto, e la chat li mette nella riga sotto la
     * risposta ({@link LookedAt}, 04/10: «ci deve essere scritto sempre in che periodo il bot ha guardato»).
     */
    @Test
    @DisplayName("gli strumenti scrivono i giorni che hanno letto, per la riga sotto la risposta")
    void theToolsWriteDownTheDaysTheyRead() {
        ActivityQueryService activities = mock(ActivityQueryService.class);
        when(activities.newest(eq(ATHLETE), any(), anyInt())).thenReturn(List.of());
        when(activities.newest(eq(ATHLETE), any())).thenReturn(List.of(
                workout("RUNNING", "2026-10-03T17:00:00Z", null, null, null, null, null),
                workout("RUNNING", "2026-09-28T17:00:00Z", null, null, null, null, null)));
        CoachTools tools = tools(activities);
        List<LookedAt.Days> read = new java.util.ArrayList<>();
        ToolContext context = new ToolContext(Map.of(CoachTools.USER_ID_KEY, ATHLETE, CoachTools.READ_KEY, read));

        tools.getWorkoutsBetween(null, null, "RUNNING", 3, null, context);
        tools.getWorkoutsBetween(null, "2025-12-31", null, null, null, context);
        tools.getWorkoutLaps("2026-07-15", context);
        tools.getRecentWorkouts(2, context);
        tools.getWorkoutsBetween("maggio", null, null, null, null, context);

        assertThat(read).containsExactly(
                new LookedAt.Days(LocalDate.of(2026, 7, 4), LocalDate.of(2026, 10, 4)),
                new LookedAt.Days(null, LocalDate.of(2025, 12, 31)),
                new LookedAt.Days(LocalDate.of(2026, 7, 15), LocalDate.of(2026, 7, 15)),
                new LookedAt.Days(LocalDate.of(2026, 9, 28), LocalDate.of(2026, 10, 3)));
        // Senza la lista - la home, la palestra - lo strumento risponde lo stesso.
        assertThat(tools.getWorkoutLaps("2026-07-15", context())).containsKey("workouts");
    }

    /**
     * Di base i più recenti del periodo (28/11, Luca: «ha senso prendere i più vecchi 15 o i più recenti del periodo?»):
     * a «com'è andata negli ultimi tre mesi» con sessanta corse il coach leggeva le quindici di tre mesi fa.
     */
    @Test
    @DisplayName("di base legge i più recenti del periodo; i più vecchi solo con oldestFirst")
    void theNewestOfThePeriodByDefault() {
        ActivityQueryService activities = mock(ActivityQueryService.class);
        ActivitySummary latest = workout("RUNNING", "2026-10-02T07:00:00Z", 80, null, null, null, null);
        when(activities.newest(eq(ATHLETE), any(), anyInt())).thenReturn(List.of(latest));

        Map<String, Object> answer = tools(activities).getWorkoutsBetween(null, null, "RUNNING", 3, null, context());

        verify(activities).newest(eq(ATHLETE), any(), eq(CoachTools.MAX_IN_PERIOD + 1));
        verify(activities, never()).oldest(any(), any(), anyInt());
        assertThat(answer).containsEntry("order", "newest first");
        assertThat(workouts(answer)).extracting(row -> row.get("date")).containsExactly("2026-10-02");
    }
}
