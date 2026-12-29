package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.AthleteResultService;
import app.myono.util.RateLimiter;

/**
 * Luca, 13/11: <i>«cliccando in test dal calendario mensile se torno indietro mi deve riportare al calendario non a quella
 * schermata delle gare»</i>. Il test toccato nel calendario del mese si apre nel suo foglio su «Gare, eventi e obiettivi»;
 * la X, il salvataggio e «Elimina» riportavano alle gare. Ora il collegamento dice il mese ({@code from=calendario:N}), e si
 * torna al calendario, su quel mese; un rifiuto riapre il foglio, che il ritorno se lo ricorda.
 */
class ATestOpenedFromTheCalendarGoesBackToItTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID test = UUID.randomUUID();

    private AthleteEventController controller() {
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "Giulia", Role.USER));
        return new AthleteEventController(mock(AthleteEventService.class), mock(AthleteResultService.class),
                mock(app.myono.service.RaceRuns.class), users, mock(CurrentAthlete.class), mock(RateLimiter.class), 30);
    }

    @Test
    @DisplayName("dal calendario il foglio si apre sulle gare e si ricorda il mese da cui si è partiti")
    void itOpensRememberingTheMonth() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        assertThat(controller().open(test, "calendario:2", redirect)).isEqualTo("redirect:/programma#gare");
        assertThat(redirect.getFlashAttributes().get("eventEditing")).isEqualTo(test);
        assertThat(redirect.getFlashAttributes().get("eventReturn")).isEqualTo("calendario:2");
        assertThat(redirect.getFlashAttributes().get("eventReturnTo")).isEqualTo("/planned?mese=2#mese");

    }

    @Test
    @DisplayName("eliminato, si torna al calendario sul suo mese; un mese illeggibile è quello di oggi, uno lontano il più lontano")
    void itComesBackToTheCalendar() {
        assertThat(controller().remove(test, "calendario:2", null)).isEqualTo("redirect:/planned?mese=2#mese");
        assertThat(controller().remove(test, "calendario:0", null)).isEqualTo("redirect:/planned#mese");
        assertThat(controller().remove(test, "calendario:x", null)).isEqualTo("redirect:/planned#mese");
        assertThat(controller().remove(test, "calendario:999", null))
                .isEqualTo("redirect:/planned?mese=" + PlannedSessionController.FURTHEST_MONTH + "#mese");
        assertThat(controller().remove(test, "programma", null)).as("dalle gare, alle gare").isEqualTo("redirect:/programma#gare");
    }

    @Test
    @DisplayName("una correzione respinta riapre il foglio sulle gare, con il ritorno al calendario")
    void aRefusalKeepsTheWayBack() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String where = controller().edit(test, null, null, null, null, null, null, "abc", null, null, null, null, "calendario:1", null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, redirect);

        assertThat(where).isEqualTo("redirect:/programma#gare");
        assertThat(redirect.getFlashAttributes().get("eventEditing")).isEqualTo(test);
        assertThat(redirect.getFlashAttributes().get("eventReturn")).isEqualTo("calendario:1");
    }

    @Test
    @DisplayName("il calendario del mese manda il suo mese, e la X del foglio torna dove dice il ritorno")
    void thePagesCarryIt() throws IOException {
        String month = Files.readString(Path.of("src/main/resources/templates/training/planned.html"), StandardCharsets.UTF_8);
        assertThat(month).contains("from=${monthBase == null ? 'calendario:' + monthOffset : null}");
        String sheet = Files.readString(Path.of("src/main/resources/templates/fragments/athlete-events.html"),
                StandardCharsets.UTF_8);
        assertThat(sheet).contains("${eventReturnTo != null} ? @{${eventReturnTo}}").contains("data-sheet-leaves");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).contains("chiude.hasAttribute('data-sheet-leaves')");
    }
}
