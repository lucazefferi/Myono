package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.repository.AthleteEventRepository;
import app.myono.service.AthleteClock;
import app.myono.service.AthleteEventService;
import app.myono.service.DashboardService;

/**
 * Il calendario del mese mostra le gare del mese che mostra, anche fra dieci mesi.
 *
 * <p><b>Scan S-064.</b> Leggeva le date segnate con la finestra della home (sessanta giorni indietro,
 * centottanta avanti), e il mese si sfoglia di un anno per parte: una gara fra otto mesi non c'era,
 * e niente lo diceva. È la trappola scritta in {@code CLAUDE.md}: una query della home non risponde
 * alla domanda di un altro schermo.
 */
class TheMonthShowsEveryMarkedDateTest {

    @Test
    @DisplayName("una gara fra dieci mesi si legge chiedendo l'intervallo del mese")
    void aFarRaceIsRead() {
        UUID athlete = UUID.randomUUID();
        LocalDate today = LocalDate.of(2026, 9, 23);
        LocalDate farRace = LocalDate.of(2027, 7, 18);
        AthleteEventRepository repository = mock(AthleteEventRepository.class);
        when(repository.findByUserIdAndEventOnBetweenOrderByEventOnAsc(any(), any(), any()))
                .thenAnswer(call -> {
                    LocalDate from = call.getArgument(1);
                    LocalDate to = call.getArgument(2);
                    return !farRace.isBefore(from) && !farRace.isAfter(to)
                            ? List.of(new AthleteEvent(athlete, farRace, EventKind.RACE, "Ironman", null, null))
                            : List.of();
                });
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(athlete)).thenReturn(today);
        AthleteEventService events = new AthleteEventService(repository, clock,
                mock(DashboardService.class), mock(app.myono.service.AthleteResultService.class),
                mock(app.myono.service.RaceRuns.class));

        assertThat(events.forTheDashboard(athlete)).as("la finestra della home non la vede").isEmpty();
        assertThat(events.between(athlete, LocalDate.of(2027, 6, 28), LocalDate.of(2027, 8, 8)))
                .singleElement().satisfies(race -> assertThat(race.title()).isEqualTo("Ironman"));
    }

    /** E la pagina chiede l'intervallo che mostra: un fatto del sorgente, nel metodo della pagina. */
    @Test
    @DisplayName("la pagina delle sedute legge le date segnate dell'intervallo mostrato")
    void theAgendaAsksForWhatItShows() throws IOException {
        String source = Files.readString(Path.of(
                "src/main/java/app/myono/controller/PlannedSessionController.java"));
        int start = source.indexOf("public String agenda(");
        String agenda = source.substring(start, source.indexOf("\n    }\n", start));

        assertThat(agenda).contains("events.between(").doesNotContain("events.forTheDashboard(");
    }
}
