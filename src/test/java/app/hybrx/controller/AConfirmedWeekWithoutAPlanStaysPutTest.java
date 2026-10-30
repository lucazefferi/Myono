package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.AvailableWeek;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.WeekAvailabilityService;

/**
 * «Conferma e riformula la settimana» senza un piano (F1, 30/10, DA-FARE §49): la settimana si conferma e si torna
 * all'agenda di quella settimana. Fino a qui si apriva la chat con la richiesta scritta al coach, che riorganizzava con un
 * calcolo suo: lo stesso bottone faceva una cosa con un piano e un'altra senza.
 */
class AConfirmedWeekWithoutAPlanStaysPutTest {

    /** Domenica 1 novembre: la settimana da impostare è quella del 2. */
    private static final LocalDate SUNDAY = LocalDate.of(2026, 11, 1);

    @Test
    @DisplayName("confermata, si torna all'agenda della settimana confermata, e non alla chat")
    void itGoesBackToTheAgenda() {
        UUID athleteId = UUID.randomUUID();
        WeekAvailabilityService weeks = mock(WeekAvailabilityService.class);
        when(weeks.confirm(eq(athleteId), eq(SUNDAY), any())).thenReturn(Optional.of(mock(AvailableWeek.class)));
        CurrentUserProvider users = mock(CurrentUserProvider.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        when(users.get().id()).thenReturn(athleteId);
        CurrentAthlete athlete = mock(CurrentAthlete.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        when(athlete.now().today()).thenReturn(SUNDAY);
        LifestyleController controller = new LifestyleController(weeks, mock(app.hybrx.service.AthleteEventService.class),
                users, athlete, mock(app.hybrx.service.AdaptedWeekService.class));
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String next = controller.confirm("2026-11-02", redirect);

        assertThat(next).isEqualTo("redirect:/planned?settimana=1");
        assertThat(redirect.getFlashAttributes().get("successKey")).isEqualTo("availability.confirmed");
        assertThat(redirect.getFlashAttributes()).doesNotContainKey("chatDraft");
    }
}
