package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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

import app.hybrx.dto.ActivitySummary;
import app.hybrx.dto.RaceRun;
import app.hybrx.dto.ResultView;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.EventKind;
import app.hybrx.model.SportType;
import app.hybrx.repository.AthleteEventRepository;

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
    private final AthleteEventService service =
            new AthleteEventService(repository, clock, mock(DashboardService.class), results, raceRuns);

    {
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
    }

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

    @Test
    @DisplayName("una gara già corsa porta il risultato scritto e la corsa dell'orologio, con tutte le cifre")
    void aRaceRunCarriesItsResultAndItsRun() {
        AthleteEvent half = race(TODAY.minusDays(6), "Mezza di Genova");
        marked(half);
        when(results.byEvent(eq(ATHLETE), anyList())).thenReturn(Map.of(half.getId(),
                new ResultView("1:42:07", new BigDecimal("21.1"), (short) 158, null, "Gambe dure dal 15")));
        ActivitySummary run = theWatchsHalf(TODAY.minusDays(6));
        when(raceRuns.forRaces(eq(ATHLETE), anyList())).thenReturn(Map.of(half.getId(), new RaceRun(List.of(run), run)));

        String line = service.forThePrompt(ATHLETE).get(0);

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

        List<String> lines = service.forThePrompt(ATHLETE);

        assertThat(lines.get(1)).endsWith(". No result written, and no workout of that day linked to it");
        assertThat(lines.get(2)).as("una gara che arriva non ha un esito").doesNotContain("RESULT").doesNotContain("No result");
        assertThat(lines.get(0)).as("un intervento non ha un risultato").doesNotContain("No result");
    }

    @Test
    @DisplayName("senza gare già corse nessuna query in più; una gara di oggi conta solo con il risultato scritto")
    void todayCountsOnlyWithItsResult() {
        marked(race(TODAY.plusDays(30), "Maratona di Firenze"));
        service.forThePrompt(ATHLETE);
        verify(results, never()).byEvent(any(), anyList());
        verify(raceRuns, never()).forRaces(any(), anyList());

        AthleteEvent today = race(TODAY, "Mezza di Genova");
        marked(today);
        when(results.byEvent(eq(ATHLETE), anyList())).thenReturn(Map.of());
        when(raceRuns.forRaces(eq(ATHLETE), anyList())).thenReturn(Map.of());
        assertThat(service.forThePrompt(ATHLETE).get(0)).as("prima del risultato, la corsa vicina può essere il riscaldamento")
                .doesNotContain("WORKOUT").doesNotContain("No result");

        when(results.byEvent(eq(ATHLETE), anyList())).thenReturn(Map.of(today.getId(),
                new ResultView("1:42:07", null, null, null, null)));
        ActivitySummary run = theWatchsHalf(TODAY);
        when(raceRuns.forRaces(eq(ATHLETE), anyList())).thenReturn(Map.of(today.getId(), new RaceRun(List.of(run), run)));
        assertThat(service.forThePrompt(ATHLETE).get(0)).contains("THE RESULT THEY WROTE: time 1:42:07")
                .contains("THE WORKOUT THEIR WATCH RECORDED FOR IT");
    }

    @Test
    @DisplayName("la regola del blocco nomina le stesse due parti della riga")
    void theRuleNamesWhatTheLineSays() {
        StringBuilder text = new StringBuilder();
        MarkedDates.appendTo(text, List.of("- RACE"));
        assertThat(text.toString()).contains("THE RESULT THEY WROTE").contains("THE WORKOUT THEIR WATCH RECORDED FOR IT");
        assertThat(AthleteEventService.outcome(new ResultView("1:42:07", null, null, null, null), null, ROME, TODAY))
                .contains("THE RESULT THEY WROTE");
    }
}
