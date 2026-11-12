package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.myono.dto.AthleteNow;
import app.myono.dto.WeekAtAGlance;
import app.myono.dto.WeekdayChoice;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.PlanBookService;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;

/**
 * I giorni del modulo «Nuovo piano» sono nella lingua della richiesta. Tolti il 01/11 (F2b) e rimessi il 03/11 (Luca: «rimetti
 * selezione di giorni in cui non puoi allenarti che non vengano messi nel piano»), con la loro prova.
 *
 * <p>La prima stesura leggeva {@code Locale.getDefault()}, la lingua del server: sulla pagina in italiano i
 * giorni in cui non ci si allena uscivano «MON, TUE, WED» (verifica nel browser del 03/10).
 */
class TheNewPlanSpeaksTheAthletesLanguageTest {

    @Test
    @DisplayName("i giorni no del modulo sono quelli della lingua dell'atleta")
    void theWeekdaysFollowTheRequest() {
        UUID athlete = UUID.randomUUID();
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "Atleta", Role.USER));
        CurrentAthlete now = mock(CurrentAthlete.class);
        when(now.now()).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(2026, 10, 3), LocalTime.NOON));
        AthleteEventService events = mock(AthleteEventService.class);
        when(events.view(any(), any(), any())).thenReturn(java.util.Optional.empty());
        when(events.between(any(), any(), any())).thenReturn(List.of());
        PlannedSessionService planned = mock(PlannedSessionService.class);
        when(planned.thisWeek(athlete)).thenReturn(new WeekAtAGlance(List.of()));
        PlanBookController controller = new PlanBookController(mock(PlanBookService.class),
                mock(ProgrammeService.class), events, planned, users, now, new app.myono.util.RateLimiter(), 30,
                mock(app.myono.service.OnboardingService.class), mock(app.myono.service.GymBuilder.class), mock(app.myono.service.WeekAvailabilityService.class));

        ExtendedModelMap model = new ExtendedModelMap();
        controller.create(null, null, null, Locale.ITALIAN, model);

        @SuppressWarnings("unchecked")
        List<WeekdayChoice> days = (List<WeekdayChoice>) model.getAttribute("weekdays");
        assertThat(days.get(0).label().toLowerCase(Locale.ROOT)).startsWith("lun");
    }
}
