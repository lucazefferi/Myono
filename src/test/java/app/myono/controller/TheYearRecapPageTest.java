package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.myono.dto.AthleteNow;
import app.myono.dto.YearRecap;
import app.myono.model.Role;
import app.myono.security.AdminAccounts;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.YearRecapService;

/** «Il tuo 2026» (27/12): the page opens in its season and to who has a year to tell, and is the Home for anybody else. */
class TheYearRecapPageTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private final YearRecapService recaps = mock(YearRecapService.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final CurrentAthlete athlete = mock(CurrentAthlete.class);
    private final AdminAccounts admins = mock(AdminAccounts.class);
    private final YearRecapController controller = new YearRecapController(recaps, currentUser, athlete, admins);
    private final ExtendedModelMap model = new ExtendedModelMap();

    @BeforeEach
    void signedIn() {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@example.com", "Luca", Role.USER));
        when(admins.isAdmin(ATHLETE)).thenReturn(true);
    }

    @Test
    @DisplayName("per ora solo gli admin: a chi non lo è l'indirizzo porta alla Home, senza leggere niente")
    void onlyTheAdmins() {
        itIs("2026-12-28T10:00:00Z");
        when(admins.isAdmin(ATHLETE)).thenReturn(false);

        assertThat(controller.year(model)).isEqualTo("redirect:/dashboard");
        verifyNoInteractions(recaps);
    }

    private AthleteNow itIs(String instant) {
        AthleteNow now = AthleteNow.at(ROME, Instant.parse(instant));
        when(athlete.now()).thenReturn(now);
        return now;
    }

    @Test
    @DisplayName("fuori stagione l'indirizzo porta alla Home, senza leggere niente")
    void outsideTheSeason() {
        itIs("2027-01-16T10:00:00Z");

        assertThat(controller.year(model)).isEqualTo("redirect:/dashboard");
        verifyNoInteractions(recaps);
    }

    @Test
    @DisplayName("con pochi allenamenti porta alla Home, senza costruire il riepilogo")
    void tooFewWorkouts() {
        itIs("2026-12-28T10:00:00Z");
        when(recaps.enough(ATHLETE, 2026, ROME)).thenReturn(false);

        assertThat(controller.year(model)).isEqualTo("redirect:/dashboard");
        verify(recaps, never()).of(any(), any());
        assertThat(model.containsAttribute("recap")).isFalse();
    }

    @Test
    @DisplayName("a gennaio apre a schermo intero le storie dell'anno prima")
    void theStories() {
        AthleteNow now = itIs("2027-01-15T22:00:00Z");
        YearRecap recap = new YearRecap(2026, null, LocalDate.of(2026, 1, 1), 365, List.of(new YearRecap.Month(1, 12, 14)), List.of(), List.of(), null,
                new YearRecap.Gym(14, 0, 0, null, 50, null), new YearRecap.Records(0, List.of()),
                new YearRecap.Totals(1, 0, 1, 40, 1), null, null);
        when(recaps.enough(ATHLETE, 2026, ROME)).thenReturn(true);
        when(recaps.of(ATHLETE, now)).thenReturn(recap);

        assertThat(controller.year(model)).isEqualTo("recap/year");
        assertThat(model.get("recap")).isSameAs(recap);
        assertThat(model.get("stories")).isEqualTo(List.of("intro", "days", "gym", "end"));
        assertThat(model.get("fullScreen")).isEqualTo(true);
    }
}
