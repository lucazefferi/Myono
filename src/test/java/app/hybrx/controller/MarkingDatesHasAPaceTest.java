package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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

import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.AthleteResultService;
import app.hybrx.util.RateLimiter;

/**
 * Segnare date sul calendario ha un ritmo per atleta.
 *
 * <p><b>Scan S-097.</b> Ogni data scrive una riga e manda la sua nota al modello per l'embedding,
 * fuori da ogni domanda già contata: {@code POST /events} non aveva nessun limite, e uno script con la
 * sessione chiamava il fornitore in ciclo e faceva crescere {@code athlete_events} senza tetto. Il
 * limite sta prima del salvataggio, perché è il salvataggio a scrivere e a chiamare.
 */
class MarkingDatesHasAPaceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final long PER_HOUR = 3;

    @Test
    @DisplayName("oltre il limite dell'ora la data non si salva, e l'atleta legge perché")
    void pastTheHourlyPaceNothingIsSaved() {
        AthleteEventService events = mock(AthleteEventService.class);
        when(events.add(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(Optional.empty());
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        AthleteEventController controller = new AthleteEventController(events, mock(AthleteResultService.class),
                currentUser, mock(CurrentAthlete.class), new RateLimiter(), PER_HOUR);

        RedirectAttributesModelMap last = new RedirectAttributesModelMap();
        for (int i = 0; i <= PER_HOUR; i++) {
            last = new RedirectAttributesModelMap();
            controller.add(LocalDate.of(2026, 10, 4), "RACE", "Gara " + i, null, null, null, null, null, last);
        }

        verify(events, times((int) PER_HOUR)).add(any(), any(), any(), any(), any(), any(), any(), any());
        assertThat(last.getFlashAttributes().get("eventError")).isEqualTo("event.error.tooFast");
    }
}
