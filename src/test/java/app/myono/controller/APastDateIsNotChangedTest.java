package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.repository.AthleteEventRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteClock;
import app.myono.service.AthleteEventService;
import app.myono.service.AthleteResultService;
import app.myono.service.DashboardService;
import app.myono.service.RaceRuns;
import app.myono.util.RateLimiter;

/**
 * Una data passata non si corregge, e una data non si sposta nel passato (04/11, Luca: <i>«Si deve poter modificare solo
 * cose di oggi e future non cose passate (tranne i risultati delle gare e degli allenamenti e test)»</i>). Fino ad allora
 * il foglio di una gara corsa aveva il giorno, il nome e lo sport: una gara di un mese fa si spostava a ieri, o si
 * rinominava, e il risultato scritto restava attaccato a una gara che non era più quella. Il confine è il server
 * ({@link AthleteEventService#change}); il risultato di una gara passata si scrive ancora, dallo stesso modulo.
 */
class APastDateIsNotChangedTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 4);

    private final AthleteEventRepository rows = mock(AthleteEventRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final AthleteEventService service = new AthleteEventService(rows, clock, mock(DashboardService.class),
            mock(AthleteResultService.class), mock(RaceRuns.class));

    private AthleteEvent race(String title, LocalDate on) {
        AthleteEvent race = new AthleteEvent(ATHLETE, on, EventKind.RACE, title, null, SportType.RUNNING);
        when(rows.findByIdAndUserId(race.getId(), ATHLETE)).thenReturn(Optional.of(race));
        return race;
    }

    @Test
    @DisplayName("una gara passata non si corregge, una futura non va nel passato; oggi e il futuro sì")
    void onlyTodayAndTheFutureChange() {
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        AthleteEvent run = race("Mezza di Verona", TODAY.minusDays(10));
        AthleteEvent next = race("Maratona di Firenze", TODAY.plusDays(25));
        AthleteEvent today = race("Corsa del parco", TODAY);

        assertThat(service.change(ATHLETE, run.getId(), TODAY.plusDays(3), EventKind.RACE, "Mezza di Vicenza", null,
                SportType.RUNNING, null, null)).isEqualTo(AthleteEventService.Change.PAST);
        assertThat(run.getEventOn()).isEqualTo(TODAY.minusDays(10));
        assertThat(run.getTitle()).isEqualTo("Mezza di Verona");
        assertThat(service.change(ATHLETE, run.getId(), null, EventKind.RACE, "  ", null, null, null, null))
                .as("anche un modulo incompleto: la frase che conta è quella del passato")
                .isEqualTo(AthleteEventService.Change.PAST);

        assertThat(service.change(ATHLETE, next.getId(), TODAY.minusDays(1), EventKind.RACE, "Maratona di Firenze", null,
                SportType.RUNNING, null, null)).isEqualTo(AthleteEventService.Change.PAST);
        assertThat(next.getEventOn()).isEqualTo(TODAY.plusDays(25));

        assertThat(service.change(ATHLETE, next.getId(), TODAY.plusDays(30), EventKind.RACE, "Maratona di Firenze", null,
                SportType.RUNNING, null, null)).isEqualTo(AthleteEventService.Change.CHANGED);
        assertThat(service.change(ATHLETE, today.getId(), TODAY, EventKind.RACE, "Corsa del parco 10 km", null,
                SportType.RUNNING, null, null)).isEqualTo(AthleteEventService.Change.CHANGED);
    }

    @Test
    @DisplayName("dal foglio di una gara passata: il risultato si scrive e si torna indietro; la correzione sola si rifiuta")
    void theResultOfAPastRaceIsStillWritten() {
        AthleteEventService events = mock(AthleteEventService.class);
        AthleteResultService results = mock(AthleteResultService.class);
        UUID run = UUID.randomUUID();
        when(events.change(eq(ATHLETE), eq(run), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(AthleteEventService.Change.PAST);
        when(results.record(eq(ATHLETE), eq(run), any(), any())).thenReturn(AthleteResultService.Outcome.WRITTEN);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        AthleteEventController controller = new AthleteEventController(events, results, mock(RaceRuns.class),
                currentUser, mock(CurrentAthlete.class), new RateLimiter(), 30);

        RedirectAttributesModelMap onlyTheResult = new RedirectAttributesModelMap();
        String back = controller.edit(run, null, null, null, null, null, null, null, null, null, null, null, "storico", "0", "1",
                "1", "47", "10", "21,1", null, null, null, null, null, null, null, null, null, null, null, null,
                onlyTheResult);
        assertThat(back).isEqualTo("redirect:/storico/gare#elenco");
        assertThat(onlyTheResult.getFlashAttributes()).doesNotContainKey("raceError");
        verify(results).record(eq(ATHLETE), eq(run), any(), any());

        RedirectAttributesModelMap theDate = new RedirectAttributesModelMap();
        controller.edit(run, TODAY.plusDays(2), "RACE", "Mezza", null, "RUNNING", null, null, null, null, null, null, "programma", null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                theDate);
        assertThat(theDate.getFlashAttributes().get("raceError")).isEqualTo("event.error.past");
        verify(results, times(1)).record(eq(ATHLETE), eq(run), any(), any());
    }
}
