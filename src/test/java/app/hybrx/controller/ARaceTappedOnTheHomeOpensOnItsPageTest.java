package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
 * Una gara toccata sulla home si corregge sulla sua pagina; tolta dalla home, si torna sulla home.
 *
 * <p><b>Il tocco.</b> Luca, 21/09: <i>«ora apre il form in homepage e non va bene, deve rimandare
 * alla sezione dedicata»</i>. Poi «Modifica» ha imparato a tornare dove si era premuto, e dalla
 * home questo voleva dire di nuovo il modulo sulla home, sotto la riga. Dal 26/09 la riga sta in
 * «Oggi» (mock 01) e si apre su «Gare, eventi e obiettivi», con la riga aperta sul modulo: la home
 * non ha più il modulo di correzione, e non ne riceve uno per un parametro.
 *
 * <p><b>La X.</b> Resta un comando della home: tolta la data si torna sulla home, e all'altezza di
 * «Oggi», non in cima — <i>«quando elimino qualcosa non deve riportarmi in cima alla schermata»</i>.
 */
class ARaceTappedOnTheHomeOpensOnItsPageTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID race = UUID.randomUUID();

    private AthleteEventController controller() {
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "Giulia", Role.USER));
        return new AthleteEventController(mock(AthleteEventService.class),
                mock(AthleteResultService.class), users, mock(CurrentAthlete.class),
                mock(RateLimiter.class), 30);
    }

    @Test
    @DisplayName("toccata sulla home, la gara si apre su «Gare, eventi e obiettivi», con il modulo")
    void fromTheHomeItOpensOnTheProgrammePage() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String where = controller().open(race, "dashboard", redirect);

        assertThat(where).isEqualTo("redirect:/programma#gare");
        assertThat(redirect.getFlashAttributes().get("eventEditing"))
                .as("con la riga aperta sul modulo: un tocco, non due")
                .isEqualTo(race);
    }

    @Test
    @DisplayName("dallo storico e da /programma resta dov'era")
    void theOtherPagesKeepTheirOwnRow() {
        assertThat(controller().open(race, "storico", new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/storico/gare");
        assertThat(controller().open(race, "programma", new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/programma#gare");
    }

    @Test
    @DisplayName("tolta dalla home, si torna su «Oggi» e non in cima")
    void removedFromTheHomeItComesBackToToday() {
        assertThat(controller().remove(race, "dashboard")).isEqualTo("redirect:/dashboard#oggi");
    }
}
