package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.AthleteNow;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.AthleteResultService;
import app.hybrx.service.MacroCycleService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.ProgrammeService;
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
            controller.add(LocalDate.of(2026, 10, 4), "RACE", "Gara " + i, null, null, null, null, null, null, last);
        }

        verify(events, times((int) PER_HOUR)).add(any(), any(), any(), any(), any(), any(), any(), any());
        assertThat(last.getFlashAttributes().get("eventError")).isEqualTo("event.error.tooFast");
    }

    /**
     * <b>Lo stesso secchio anche da {@code POST /programma/apri}.</b> Dal 25/09 quell'indirizzo legge
     * tutti i campi di {@code /events}, e con un rientro, un intervento o «altro» fa la stessa
     * scrittura - una riga in {@code athlete_events} con la sua nota - senza il limite: trentacinque
     * invii di seguito con la sessione di un atleta hanno lasciato trentacinque righe, e subito dopo
     * {@code /events} rispondeva ancora, perche' il secchio non era mai stato toccato. E' la crescita
     * senza tetto di S-097 da una seconda porta. Un secchio solo per le due porte: due secchi
     * sarebbero il doppio del limite.
     */
    @Test
    @DisplayName("dal foglio del programma le date contano nello stesso limite di /events")
    void theProgrammeDoorCountsInTheSameBucket() {
        AthleteEventService events = mock(AthleteEventService.class);
        when(events.markOnce(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(UUID.randomUUID()));
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.now()).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"),
                LocalDate.of(2026, 9, 26), LocalTime.of(9, 0)));
        RateLimiter limiter = new RateLimiter();
        ProgrammeController programme = new ProgrammeController(mock(ProgrammeService.class),
                mock(MacroCycleService.class), athlete, currentUser,
                mock(PlannedSessionService.class), events, mock(AthleteResultService.class),
                mock(MessageSource.class), limiter, PER_HOUR);

        RedirectAttributesModelMap last = new RedirectAttributesModelMap();
        for (int i = 0; i <= PER_HOUR; i++) {
            last = new RedirectAttributesModelMap();
            new EventSheetPost(LocalDate.of(2026, 10, 4)).kind("RETURN").title("Rientro " + i)
                    .note("x".repeat(400)).sendTo(programme, last);
        }

        verify(events, times((int) PER_HOUR)).markOnce(any(), any(), any(), any(), any(), any(),
                any(), any());
        assertThat(last.getFlashAttributes().get("eventError")).isEqualTo("event.error.tooFast");

        AthleteEventController marking = new AthleteEventController(events,
                mock(AthleteResultService.class), currentUser, mock(CurrentAthlete.class), limiter,
                PER_HOUR);
        RedirectAttributesModelMap after = new RedirectAttributesModelMap();
        marking.add(LocalDate.of(2026, 10, 5), "RACE", "Gara", null, null, null, null, null, null, after);
        assertThat(after.getFlashAttributes().get("eventError"))
                .as("e /events trova il secchio gia' pieno")
                .isEqualTo("event.error.tooFast");
        verify(events, never()).add(any(), any(), any(), any(), any(), any(), any(), any());
    }
}
