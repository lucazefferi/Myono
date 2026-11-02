package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;

import app.hybrx.dto.SchedulePlanComposer;
import app.hybrx.dto.WeekdayChoice;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.SchedulePlanService;

/**
 * I giorni della settimana di un modulo sono nella lingua della richiesta.
 *
 * <p>La prima stesura di «Nuovo piano» leggeva {@code Locale.getDefault()}, la lingua del server: sulla pagina in
 * italiano i giorni in cui non ci si allena uscivano «MON, TUE, WED» (verifica nel browser del 03/10). Dal 01/11 (F2b)
 * «Nuovo piano» quei giorni non li chiede più; la regola resta per la pagina che ha ancora le pastiglie dei giorni, il
 * piano a calendario.
 */
class TheWeekdaysSpeakTheAthletesLanguageTest {

    @Test
    @DisplayName("le pastiglie dei giorni del piano a calendario sono nella lingua dell'atleta")
    void theWeekdaysFollowTheRequest() {
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(UUID.randomUUID(), "a@example.com", "Atleta", Role.USER));
        SchedulePlanService plans = mock(SchedulePlanService.class);
        when(plans.composer(any(), any(), any(), anyBoolean(), any(), any(), anyInt(), any()))
                .thenReturn(new SchedulePlanComposer(List.of(), List.of(), List.of(), List.of(), "a", "b", "a"));
        UUID plan = UUID.randomUUID();
        when(plans.edited(any(), eq(plan))).thenReturn(java.util.Optional.of(new SchedulePlanService.Edited("Base",
                List.of(), false, 8, false, null, java.time.LocalDate.of(2026, 11, 2), 0)));
        SchedulePlanController controller = new SchedulePlanController(plans, users,
                new app.hybrx.util.RateLimiter(), 30);

        ExtendedModelMap model = new ExtendedModelMap();
        controller.edit(plan, null, null, null, new MockHttpSession(), Locale.ITALIAN, model,
                new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap());

        @SuppressWarnings("unchecked")
        List<WeekdayChoice> days = (List<WeekdayChoice>) model.getAttribute("weekdays");
        assertThat(days.get(0).label().toLowerCase(Locale.ROOT)).startsWith("lun");
    }
}
