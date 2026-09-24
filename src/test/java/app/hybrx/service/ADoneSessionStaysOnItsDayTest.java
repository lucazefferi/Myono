package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.PlannedSession;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.PlannedSessionRepository;

/**
 * Una seduta fatta resta sul giorno in cui è stata fatta (scan, giro 3, S-168).
 *
 * <p>L'agenda offriva «Sposta» anche su una seduta chiusa da una corsa, e il server la spostava: la
 * corsa di martedì chiudeva la seduta di martedì, la seduta finiva a giovedì, e la carta «prossimo
 * allenamento» contava due giorni di corsa dove la percentuale della settimana ne contava uno.
 */
class ADoneSessionStaysOnItsDayTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 22);

    @Test
    @DisplayName("spostare una seduta fatta è rifiutato, e il giorno non cambia")
    void aDoneSessionDoesNotMove() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, TODAY, null, null, null, null, null);
        run.fulfilledBy(UUID.randomUUID());
        when(sessions.findByIdAndUserId(run.getId(), ATHLETE)).thenReturn(Optional.of(run));
        PlannedSessionService planned = new PlannedSessionService(sessions,
                mock(ActivityRepository.class), mock(TrainingPlanService.class), clock,
                mock(DashboardService.class), mock(MemoryService.class));

        assertThat(planned.moveTo(ATHLETE, run.getId(), TODAY.plusDays(2))).isEqualTo("planned.error.done");
        assertThat(run.getPlannedOn()).isEqualTo(TODAY);
        // Il salvataggio della settimana manda tutte le sedute: una fatta rimasta dov'era non è un errore.
        assertThat(planned.moveTo(ATHLETE, run.getId(), TODAY)).isNull();
    }

    @Test
    @DisplayName("e l'agenda non la offre: niente tendina, niente «Sposta», niente trascinamento")
    void theAgendaDoesNotOfferIt() throws IOException {
        String page = Files.readString(Path.of("src/main/resources/templates/training/planned.html"));
        assertThat(page).contains("th:unless=\"${booked.isDone()}\"");
        String script = Files.readString(Path.of("src/main/resources/static/js/app.js"));
        assertThat(script).contains("item.classList.contains('agenda-item-done')");
    }
}
