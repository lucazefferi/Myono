package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.ResultPrompt;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.EventKind;
import app.hybrx.model.SportType;
import app.hybrx.repository.AthleteResultRepository;
import app.hybrx.view.TemplatePages;

/**
 * <b>Il risultato di un test si chiede dopo l'ora prevista, o appena arriva l'allenamento</b> (Luca, 03/11: *«dopo l'orario
 * previsto o quando entra un allenamento della stessa disciplina deve apparire un form come quello attuale per registrare
 * risultati di una gara»*). E la carta del risultato di un test è gialla, con la foto della sua disciplina (mock B).
 */
class ATestAsksForItsResultTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 3);

    private static final java.util.UUID ATHLETE = java.util.UUID.randomUUID();

    private static AthleteEvent test(LocalTime startsAt) {
        AthleteEvent test = new AthleteEvent(ATHLETE, TODAY, EventKind.TEST, "Test dei 5 km", null,
                SportType.RUNNING);
        test.planTiming(startsAt, (short) 40);
        return test;
    }

    @Test
    @DisplayName("un test senza ora finisce a fine giornata, non a mezzanotte più la durata; una gara resta com'era")
    void withoutATimeItEndsWithTheDay() {
        assertThat(AthleteEvent.endOf(EventKind.TEST, TODAY, null, (short) 40)).isEqualTo(TODAY.plusDays(1).atStartOfDay());
        assertThat(AthleteEvent.endOf(EventKind.TEST, TODAY, LocalTime.of(18, 30), (short) 40))
                .isEqualTo(TODAY.atTime(19, 10));
        assertThat(AthleteEvent.endOf(EventKind.RACE, TODAY, null, (short) 55)).isEqualTo(TODAY.atTime(0, 55));
    }

    @Test
    @DisplayName("un test di oggi non ancora finito si chiede se è arrivato l'allenamento della sua disciplina")
    void theWorkoutArrivedFirst() {
        AthleteEvent test = test(null);
        AthleteResultRepository results = mock(AthleteResultRepository.class);
        when(results.finishedWithoutAResult(any(), any(), any())).thenReturn(List.of(test));
        RaceRuns runs = mock(RaceRuns.class);
        when(runs.testsAlreadyRun(eq(ATHLETE), anyList(), any())).thenReturn(Set.of(test.getId()));
        AthleteNow morning = new AthleteNow(ROME, TODAY, LocalTime.of(10, 0));

        List<ResultPrompt> waiting = new RacesWaitingForAResult(results, runs).waitingFor(ATHLETE, morning);

        assertThat(waiting).extracting(ResultPrompt::eventId).containsExactly(test.getId());
        when(runs.testsAlreadyRun(eq(ATHLETE), anyList(), any())).thenReturn(Set.of());
        assertThat(new RacesWaitingForAResult(results, runs).waitingFor(ATHLETE, morning))
                .as("senza l'allenamento, si aspetta la fine del giorno").isEmpty();
    }

    @Test
    @DisplayName("la carta del risultato di un test: gialla, la foto della corsa, il cronometro, «Risultato»")
    void theCardOfATestResult() {
        ResultPrompt prompt = ResultPrompt.of(test(null), TODAY);
        assertThat(prompt.isTest()).isTrue();
        assertThat(prompt.cardPhoto()).isEqualTo("run");
        Map<String, Object> model = new HashMap<>();
        model.put("racesWaiting", List.of(prompt));
        String card = TemplatePages.view("fragments/week-strip :: resultCards", model);
        assertThat(card).containsPattern("class=\"card next-planned week-plan race-card result-card test-card\"\\s+data-photo=\"run\"")
                .contains(">Risultato<").contains(">Test dei 5 km<")
                .contains("href=\"/programma?risultato=" + prompt.eventId() + "#gare\"");
    }
}
