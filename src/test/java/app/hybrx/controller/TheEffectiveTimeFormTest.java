package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.ActivityQueryService;
import app.hybrx.service.ActivityService;
import app.hybrx.service.DashboardService;
import app.hybrx.service.TelemetryQueryService;
import app.hybrx.service.strava.StravaCharts;

/**
 * Il modulo del tempo effettivo: tre caselle, tutte vuote è tornare al tempo del dispositivo, e i
 * limiti delle caselle controllati dal server (quelli del browser sono un suggerimento).
 */
class TheEffectiveTimeFormTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID activity = UUID.randomUUID();
    private final ActivityService activities = mock(ActivityService.class);
    private final DashboardService dashboard = mock(DashboardService.class);

    private ActivityController controller() {
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "A", null));
        return new ActivityController(mock(ActivityQueryService.class), activities, dashboard,
                mock(TelemetryQueryService.class), users, mock(StravaCharts.class));
    }

    @Test
    @DisplayName("hours, minutes and seconds add up; three empty boxes are no time at all")
    void theBoxesAddUp() {
        assertThat(ActivityController.totalOf(0, 28, 59)).isEqualTo(1739);
        assertThat(ActivityController.totalOf(null, 25, null)).isEqualTo(1500);
        assertThat(ActivityController.totalOf(null, null, null)).isNull();
    }

    @Test
    @DisplayName("a box out of its range is refused before the service is asked")
    void aBoxOutOfRangeIsRefused() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = controller().setEffectiveTime(activity, 0, 75, 0, redirect);

        assertThat(view).isEqualTo("redirect:/activities/" + activity);
        assertThat(redirect.getFlashAttributes().get("errorKey")).isEqualTo("activity.time.refused");
        verify(activities, never()).setEffectiveTime(any(), any(), any());
    }

    @Test
    @DisplayName("a saved time says so and refreshes the figures built on it")
    void aSavedTimeRefreshesTheFigures() {
        when(activities.setEffectiveTime(athlete, activity, 1500)).thenReturn(ActivityService.TimeCorrection.SAVED);
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        controller().setEffectiveTime(activity, null, 25, 0, redirect);

        assertThat(redirect.getFlashAttributes().get("successKey")).isEqualTo("activity.time.saved");
        verify(dashboard).invalidate(athlete);
    }
}
