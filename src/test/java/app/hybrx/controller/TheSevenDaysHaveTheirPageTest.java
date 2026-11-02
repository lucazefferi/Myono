package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.hybrx.dto.DashboardSummary;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.DashboardService;

/**
 * «I tuoi ultimi sette giorni» ha una pagina sua dal 02/11 (Luca: «toglilo dalla home e metti solo una voce in storico
 * allenamento che apre il grafico»): lo stesso riassunto della home, e il giorno di oggi per la colonna accesa.
 */
class TheSevenDaysHaveTheirPageTest {

    @Test
    @DisplayName("la pagina dei sette giorni legge il riassunto della home e il giorno dell'atleta")
    void thePageReadsTheSummary() {
        UUID athlete = UUID.randomUUID();
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "Atleta", Role.USER));
        DashboardService dashboard = mock(DashboardService.class);
        DashboardSummary summary = new DashboardSummary(0, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none());
        when(dashboard.summaryFor(athlete)).thenReturn(summary);
        CurrentAthlete now = mock(CurrentAthlete.class);
        LocalDate today = LocalDate.of(2026, 11, 2);
        when(now.now()).thenReturn(new app.hybrx.dto.AthleteNow(java.time.ZoneId.of("Europe/Rome"), today,
                java.time.LocalTime.NOON));

        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(new SevenDaysController(dashboard, users, now).sevenDays(model)).isEqualTo("session/seven-days");
        assertThat(model.getAttribute("summary")).isSameAs(summary);
        assertThat(model.getAttribute("today")).isEqualTo(today);
    }
}
