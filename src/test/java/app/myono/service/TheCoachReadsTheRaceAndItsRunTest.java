package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivitySummary;
import app.myono.dto.RaceRun;
import app.myono.dto.ResultView;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.AthleteEventRepository;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * Il coach sa com'è andata una gara già corsa: il risultato scritto e la corsa che l'orologio ha registrato per
 * lei, nella riga della data segnata che leggono la chat, le carte della home e chi scrive i piani.
 *
 * <p>Luca, 04/10: <i>«Il coach non usa il collegamento gara–corsa: di una gara legge solo il risultato scritto,
 * non le cifre della corsa. -> sistema»</i>. Era peggio di così: la riga della data segnata diceva che la mezza
 * c'era stata e basta, il risultato lo aveva solo lo strumento delle gare, e la corsa collegata nessuno.
 */
class TheCoachReadsTheRaceAndItsRunTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 4);

    private final AthleteEventRepository repository = mock(AthleteEventRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final AthleteResultService results = mock(AthleteResultService.class);
    private final RaceRuns raceRuns = mock(RaceRuns.class);
    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final CoachNudgeRepository asked = mock(CoachNudgeRepository.class);
    private final AthleteEventService service =
            new AthleteEventService(repository, clock, mock(DashboardService.class), results, raceRuns, sessions, asked);

    private void marked(AthleteEvent... events) {
        when(repository.findByUserIdAndEventOnBetweenOrderByEventOnAsc(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(events));
    }

    private static AthleteEvent race(LocalDate on, String title) {
        return new AthleteEvent(ATHLETE, on, EventKind.RACE, title, null, SportType.RUNNING);
    }

    /** La mezza dell'orologio: 21,1 km in 1:42, con frequenza, cadenza (per gamba, 86), potenza e dislivello. */
    private static ActivitySummary theWatchsHalf(LocalDate on) {
        return new ActivitySummary(UUID.randomUUID(), on.atTime(9, 31).atZone(ROME).toInstant(), "RUNNING", null,
                6_120, 21_100.0, 290.0, 158, 176, null, 86, 280, null, "STRAVA", null, null, 410, 120.0);
    }

    /**
     * Un test annullato con la sua seduta il coach lo sa (10/11, Luca: «Test annullato coach sa e chiede perché in chat nel
     * caso»): la riga della data lo dice, così non ne chiede il risultato e, se non sa il motivo, lo chiede una volta.
     */
    @Test
    @DisplayName("un test annullato con la sua seduta lo dice al coach; uno con la seduta da fare no")
    void aTestCalledOffSaysSo() {
        AthleteEvent test = new AthleteEvent(ATHLETE, TODAY, EventKind.TEST, "Test dei 5 km", null, SportType.RUNNING);
        AthleteEvent next = new AthleteEvent(ATHLETE, TODAY.plusDays(3), EventKind.TEST, "Test di forza", null,
                SportType.STRENGTH);
        marked(test, next);
        when(results.byEvent(eq(ATHLETE), anyList())).thenReturn(Map.of());
        when(raceRuns.forRaces(eq(ATHLETE), anyList())).thenReturn(Map.of());
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, TODAY, null, null, null, null, "Test · 5 km");
        run.skip();
        PlannedSession gym = new PlannedSession(ATHLETE);
        gym.describe(SportType.STRENGTH, TODAY.plusDays(3), null, null, null, null, "Test di forza");
        when(sessions.between(ATHLETE, TODAY, TODAY.plusDays(3))).thenReturn(List.of(run, gym));

        List<String> lines = service.forThePrompt(ATHLETE, TODAY, ROME).lines();

        assertThat(lines.get(0)).contains("\"Test dei 5 km\"").contains(MarkedDates.CALLED_OFF);
        assertThat(lines.get(1)).as("la seduta del test di forza è ancora da fare").doesNotContain("CALLED OFF");
    }

    /**
     * Annullata dal coach in chat, la seduta del test non porta il «come mai?» il giorno dopo: il motivo è nella chat (10/11).
     * La domanda si segna fatta per il test della stessa disciplina, e per uno di un'altra no.
     */
    @Test
    @DisplayName("un test annullato in chat non si chiede: la domanda si segna fatta, solo per il test della disciplina")
    void aTestCalledOffInChatIsNotAskedAbout() {
        AthleteEvent run = new AthleteEvent(ATHLETE, TODAY, EventKind.TEST, "Test dei 5 km", null, SportType.RUNNING);
        AthleteEvent swim = new AthleteEvent(ATHLETE, TODAY, EventKind.TEST, "Test dei 400", null, SportType.SWIMMING);
        when(repository.findByUserIdAndEventOnBetweenOrderByEventOnAsc(ATHLETE, TODAY, TODAY))
                .thenReturn(List.of(run, swim, race(TODAY, "Mezza")));

        service.calledOffInChat(ATHLETE, SportType.RUNNING, TODAY);

        verify(asked).claim(ATHLETE, CoachNudges.Kind.TEST_MISSED.name(), run.getId().toString());
        verify(asked, never()).claim(eq(ATHLETE), any(), eq(swim.getId().toString()));
        verify(asked, times(1)).claim(any(), any(), any());
    }

    @Test
    @DisplayName("una gara già corsa porta il risultato scritto e la corsa dell'orologio, con tutte le cifre")
    void aRaceRunCarriesItsResultAndItsRun() {
        AthleteEvent half = race(TODAY.minusDays(6), "Mezza di Genova");
        marked(half);
        when(results.byEvent(eq(ATHLETE), anyList())).thenReturn(Map.of(half.getId(),
                new ResultView("1:42:07", new BigDecimal("21.1"), (short) 158, null, "Gambe dure dal 15")));
        ActivitySummary run = theWatchsHalf(TODAY.minusDays(6));
        when(raceRuns.forRaces(eq(ATHLETE), anyList())).thenReturn(Map.of(half.getId(), new RaceRun(List.of(run), run)));

        String line = service.forThePrompt(ATHLETE, TODAY, ROME).lines().get(0);

        assertThat(line).contains("\"Mezza di Genova\"").contains("ALREADY HAPPENED, 6 day(s) ago")
                .contains("THE RESULT THEY WROTE: time 1:42:07, 21.1 km, avg HR 158 bpm")
                .contains("Their words on it: \"Gambe dure dal 15\"")
                .contains("THE WORKOUT THEIR WATCH RECORDED FOR IT: [")
                .as("ogni cifra dei grafici, la cadenza in passi con tutti e due i piedi")
                .contains("21.1 km").contains("avg HR 158 bpm (max 176)").contains("cadence 172 spm")
                .contains("power 280 W avg (max 410)").contains("climb 120 m");
    }

    @Test
    @DisplayName("una gara già corsa senza risultato né corsa lo dice; una che arriva non chiede niente")
    void withoutEitherItSaysSo() {
        AthleteEvent past = race(TODAY.minusDays(20), "10k Manesseno");
        AthleteEvent next = race(TODAY.plusDays(30), "Maratona di Firenze");
        AthleteEvent operation = new AthleteEvent(ATHLETE, TODAY.minusDays(40), EventKind.SURGERY, "Menisco", null, null);
        marked(operation, past, next);
        when(results.byEvent(eq(ATHLETE), anyList())).thenReturn(Map.of());
        when(raceRuns.forRaces(eq(ATHLETE), anyList())).thenReturn(Map.of(past.getId(), new RaceRun(List.of(), null)));

        List<String> lines = service.forThePrompt(ATHLETE, TODAY, ROME).lines();

        assertThat(lines.get(1)).contains(". No result written, and no workout of that day linked to it");
        assertThat(lines.get(2)).as("una gara che arriva non ha un esito").doesNotContain("RESULT").doesNotContain("No result");
        assertThat(lines.get(0)).as("un intervento non ha un risultato").doesNotContain("No result");
    }

    @Test
    @DisplayName("senza gare già corse nessuna query in più; una gara di oggi conta solo con il risultato scritto")
    void todayCountsOnlyWithItsResult() {
        marked(race(TODAY.plusDays(30), "Maratona di Firenze"));
        service.forThePrompt(ATHLETE, TODAY, ROME).lines();
        verify(results, never()).byEvent(any(), anyList());
        verify(raceRuns, never()).forRaces(any(), anyList());

        AthleteEvent today = race(TODAY, "Mezza di Genova");
        marked(today);
        when(results.byEvent(eq(ATHLETE), anyList())).thenReturn(Map.of());
        when(raceRuns.forRaces(eq(ATHLETE), anyList())).thenReturn(Map.of());
        assertThat(service.forThePrompt(ATHLETE, TODAY, ROME).lines().get(0)).as("prima del risultato, la corsa vicina può essere il riscaldamento")
                .doesNotContain("WORKOUT").doesNotContain("No result");

        when(results.byEvent(eq(ATHLETE), anyList())).thenReturn(Map.of(today.getId(),
                new ResultView("1:42:07", null, null, null, null)));
        ActivitySummary run = theWatchsHalf(TODAY);
        when(raceRuns.forRaces(eq(ATHLETE), anyList())).thenReturn(Map.of(today.getId(), new RaceRun(List.of(run), run)));
        assertThat(service.forThePrompt(ATHLETE, TODAY, ROME).lines().get(0)).contains("THE RESULT THEY WROTE: time 1:42:07")
                .contains("THE WORKOUT THEIR WATCH RECORDED FOR IT");
    }

    @Test
    @DisplayName("la regola del blocco nomina le stesse due parti della riga")
    void theRuleNamesWhatTheLineSays() {
        StringBuilder text = new StringBuilder();
        MarkedDates.appendTo(text, new MarkedDates.Window(List.of("- RACE"), List.of(), TODAY));
        assertThat(text.toString()).contains("THE RESULT THEY WROTE").contains("THE WORKOUT THEIR WATCH RECORDED FOR IT");
        assertThat(AthleteEventService.outcome(new ResultView("1:42:07", null, null, null, null), null, ROME, TODAY))
                .contains("THE RESULT THEY WROTE");
    }

    /**
     * La gara di ieri chiude il suo obiettivo, e l'ultima riga dice che davanti non c'è niente.
     *
     * <p>Luca, 02/11, il giorno dopo la sua 10 km in 47:41: <i>«si riferisce a un obiettivo che io avevo per una gara che
     * ho fatto ieri e non oggi. Quindi non ha senso che ne parli oggi come se fosse un obiettivo futuro.»</i> La riga
     * diceva già ALREADY HAPPENED e il tempo; mancavano la frase che chiude l'obiettivo e quella sulla gara dopo.
     */
    @Test
    @DisplayName("una gara corsa ieri, con il risultato: l'obiettivo è chiuso, e davanti non c'è nessuna gara")
    void aRaceRunYesterdaySettlesItsTarget() {
        AthleteEvent tenK = new AthleteEvent(ATHLETE, TODAY.minusDays(1), EventKind.RACE, "10k Manesseno", "sotto i 48",
                SportType.RUNNING);
        marked(tenK);
        when(results.byEvent(eq(ATHLETE), anyList())).thenReturn(Map.of(tenK.getId(),
                new ResultView("47:41", new BigDecimal("10"), null, null, null)));
        when(raceRuns.forRaces(eq(ATHLETE), anyList())).thenReturn(Map.of(tenK.getId(), new RaceRun(List.of(), null)));

        List<String> lines = service.forThePrompt(ATHLETE, TODAY, ROME).lines();

        assertThat(lines.get(0)).contains("ALREADY HAPPENED, 1 day(s) ago").contains("THE RESULT THEY WROTE: time 47:41")
                .as("l'obiettivo scritto per quel giorno è chiuso dal risultato, in coda alla riga")
                .endsWith(MarkedDates.SETTLED);
        assertThat(lines).as("e l'ultima riga dice che non c'è una gara davanti")
                .last().isEqualTo("- NEXT RACE AHEAD: none marked in the next 180 days.");
    }

    @Test
    @DisplayName("con una gara davanti l'ultima riga la nomina, e solo la gara corsa porta il DONE")
    void theNextRaceIsNamed() {
        AthleteEvent tenK = race(TODAY.minusDays(1), "10k Manesseno");
        AthleteEvent marathon = race(TODAY.plusDays(30), "Maratona di Firenze");
        marked(tenK, marathon);
        when(results.byEvent(eq(ATHLETE), anyList())).thenReturn(Map.of());
        when(raceRuns.forRaces(eq(ATHLETE), anyList())).thenReturn(Map.of(tenK.getId(), new RaceRun(List.of(), null)));

        List<String> lines = service.forThePrompt(ATHLETE, TODAY, ROME).lines();

        assertThat(lines.get(0)).as("passata anche senza risultato: l'obiettivo era per quel giorno").contains("— DONE:");
        assertThat(lines.get(1)).doesNotContain("DONE");
        assertThat(lines).last()
                .isEqualTo("- NEXT RACE AHEAD: RACE (RUNNING) \"Maratona di Firenze\" on 2026-11-03, in 30 day(s)");
    }

    @Test
    @DisplayName("una gara di oggi senza risultato è ancora davanti; il giorno è quello di chi chiama, non dell'orologio")
    void todaysRaceIsStillAhead() {
        marked(race(TODAY, "Mezza di Genova"));
        when(results.byEvent(eq(ATHLETE), anyList())).thenReturn(Map.of());
        when(raceRuns.forRaces(eq(ATHLETE), anyList())).thenReturn(Map.of());

        List<String> lines = service.forThePrompt(ATHLETE, TODAY, ROME).lines();

        assertThat(lines.get(0)).doesNotContain("DONE");
        assertThat(lines).last().isEqualTo("- NEXT RACE AHEAD: RACE (RUNNING) \"Mezza di Genova\" on 2026-10-04, TODAY");
        verify(clock, never()).today(any(UUID.class));
        verify(clock, never()).zoneOf(any(UUID.class));
        verify(clock, never()).now(any(UUID.class));
    }

    @Test
    @DisplayName("niente segnato: nessuna riga, nemmeno quella della prossima gara")
    void nothingMarkedWritesNothing() {
        marked();
        assertThat(service.forThePrompt(ATHLETE, TODAY, ROME).lines()).isEmpty();
    }

    @Test
    @DisplayName("la regola del blocco spiega il DONE e la prossima gara")
    void theRuleExplainsDoneAndNext() {
        StringBuilder text = new StringBuilder();
        MarkedDates.appendTo(text, new MarkedDates.Window(List.of("- RACE"), List.of(), TODAY));
        assertThat(text.toString()).contains("A LINE MARKED DONE IS BEHIND THEM").contains("NEXT RACE AHEAD");
    }
}
