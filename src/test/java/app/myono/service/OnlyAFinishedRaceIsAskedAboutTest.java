package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.repository.AthleteResultRepository;

/**
 * Si chiede il risultato solo quando la gara è finita, e per tre giorni.
 *
 * <p>Due regole, e ognuna ha un modo di rompersi che non si vede in un diff.
 *
 * <ul>
 *   <li><b>Prende il momento, non la data.</b> È la trappola che questo progetto ha già pagato una
 *       volta — la tabella della settimana diceva «ancora da fare» alle 22:09 di domenica — e qui
 *       sarebbe peggio: una maratona che parte alle 9 «è oggi» dalla mezzanotte, quindi con la sola
 *       data l'applicazione chiederebbe come è andata a chi è ancora in griglia di partenza.</li>
 *   <li><b>La finestra si chiude.</b> Un avviso che resta per sempre diventa arredamento, e la home
 *       ha perso una riga. Il giorno lo filtra il database, e questa prova verifica che gli venga
 *       chiesta proprio la finestra di tre giorni.</li>
 * </ul>
 */
class OnlyAFinishedRaceIsAskedAboutTest {

    private static final UUID ATLETA = UUID.randomUUID();
    private static final LocalDate DOMENICA = LocalDate.of(2026, 10, 11);
    private static final ZoneId ROMA = ZoneId.of("Europe/Rome");

    @Test
    @DisplayName("il giorno della gara si chiede solo quando è arrivata la sua corsa; il giorno dopo si chiede comunque")
    void theDayOfTheRaceWaitsForItsRun() {
        AthleteEvent maratona = race();
        RaceRuns runs = mock(RaceRuns.class);
        RacesWaitingForAResult waiting = serviceReturning(runs, maratona);
        AthleteNow evening = new AthleteNow(ROMA, DOMENICA, LocalTime.of(21, 0));

        assertThat(waiting.waitingFor(ATLETA, evening))
                .as("nessuna corsa arrivata: potrebbe non essere ancora partita, e l'ora non si chiede più").isEmpty();
        when(runs.runToday(eq(ATLETA), any())).thenReturn(java.util.Set.of(maratona.getId()));
        assertThat(waiting.waitingFor(ATLETA, evening)).as("la corsa è arrivata")
                .extracting(app.myono.dto.ResultPrompt::eventId).containsExactly(maratona.getId());
        when(runs.runToday(eq(ATLETA), any())).thenReturn(java.util.Set.of());
        assertThat(waiting.waitingFor(ATLETA, new AthleteNow(ROMA, DOMENICA.plusDays(1), LocalTime.of(7, 0))))
                .as("il giorno dopo, anche senza una corsa").hasSize(1);
    }

    @Test
    @DisplayName("e la finestra chiesta al database è di tre giorni, non di sempre")
    void theWindowClosesAfterThreeDays() {
        AthleteResultRepository results = mock(AthleteResultRepository.class);
        when(results.finishedWithoutAResult(any(), any(), any())).thenReturn(List.of());

        new RacesWaitingForAResult(results, org.mockito.Mockito.mock(RaceRuns.class),
                org.mockito.Mockito.mock(app.myono.repository.PlannedSessionRepository.class))
                .waitingFor(ATLETA, new AthleteNow(ROMA, DOMENICA, LocalTime.of(21, 0)));

        verify(results).finishedWithoutAResult(
                eq(ATLETA), eq(DOMENICA.minusDays(RacesWaitingForAResult.DAYS_TO_ASK)),
                eq(DOMENICA));
        assertThat(RacesWaitingForAResult.DAYS_TO_ASK)
                .as("una finestra che non si chiude è un avviso che nessuno legge più")
                .isBetween(1, 7);
    }

    private static RacesWaitingForAResult serviceReturning(RaceRuns runs, AthleteEvent... events) {
        AthleteResultRepository results = mock(AthleteResultRepository.class);
        when(results.finishedWithoutAResult(any(), any(), any())).thenReturn(List.of(events));
        return new RacesWaitingForAResult(results, runs, mock(app.myono.repository.PlannedSessionRepository.class));
    }

    private static AthleteEvent race() {
        return new AthleteEvent(ATLETA, DOMENICA, EventKind.RACE,
                "Maratona di Venezia", null, SportType.RUNNING);
    }
}
