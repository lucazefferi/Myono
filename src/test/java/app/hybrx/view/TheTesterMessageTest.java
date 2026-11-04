package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.controller.TesterWelcomeController;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteClock;
import app.hybrx.service.UserService;

/**
 * Il messaggio del test, dopo l'onboarding (04/11, Luca: «si legge tutto, metti una spunta alla fine con scritto ho letto e
 * accetto le condizioni. A quel punto poi si apre l'app»): la pagina senza barre con la spunta in fondo, la spunta che il
 * server chiede davvero, e nessun segnaposto quando un valore del test non c'è.
 */
class TheTesterMessageTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final UserService users = mock(UserService.class);

    private TesterWelcomeController controller(String contact, String endsOn) {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        return new TesterWelcomeController(users, current, clock, contact, "", "", endsOn, "Luca e Davide");
    }

    private String page(TesterWelcomeController controller) {
        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
        assertThat(controller.page(model)).isEqualTo("user/tester-welcome");
        Map<String, Object> all = new HashMap<>(model);
        all.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        return TemplatePages.main("user/tester-welcome", all);
    }

    @Test
    @DisplayName("la prima volta: tutto il testo, a schermo intero, e in fondo la spunta e «Entra in Hybrx»")
    void theFirstTime() {
        when(users.testerTermsAcceptedAt(ATHLETE)).thenReturn(java.util.Optional.empty());
        TesterWelcomeController controller = controller("WhatsApp", "");
        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
        controller.page(model);
        assertThat(model.getAttribute("fullScreen")).as("niente barre").isEqualTo(true);

        String page = page(controller);
        assertThat(page).contains("Benvenuto nel test").contains("Ogni giorno, 2 minuti").contains("«Applica» o «Lascia com")
                .contains("Scrivici su WhatsApp.").contains("Luca e Davide");
        assertThat(page.indexOf("Ho letto e accetto le condizioni")).as("la spunta in fondo, dopo tutto il testo")
                .isGreaterThan(page.indexOf("Buon allenamento!"));
        assertThat(page).containsPattern("<input type=\"checkbox\" id=\"tester-accept\" name=\"accetto\" value=\"si\" required")
                .contains(">Entra in Hybrx<");
        assertThat(page).as("una riga senza il suo valore non si scrive").doesNotContain("[").doesNotContain("Il test dura fino al")
                .doesNotContain("Instagram taggando");
    }

    @Test
    @DisplayName("riletto dal menu: la data dell'accettazione e il ritorno, senza la spunta")
    void readAgain() {
        when(users.testerTermsAcceptedAt(ATHLETE))
                .thenReturn(java.util.Optional.of(java.time.Instant.parse("2026-11-04T10:00:00Z")));
        String page = page(controller("", "30 novembre"));
        assertThat(page).contains("Hai accettato il 4 novembre 2026.").contains(">Torna a Hybrx<")
                .contains("Il test dura fino al 30 novembre").doesNotContain("id=\"tester-accept\"").doesNotContain("Scrivici su");
    }

    @Test
    @DisplayName("senza la spunta non si entra: si torna sulla pagina con la frase; con la spunta si apre l'app")
    void theTickIsChecked() {
        TesterWelcomeController controller = controller("", "");
        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        assertThat(controller.accept(null, refused)).isEqualTo("redirect:/il-test#accetto");
        assertThat(refused.getFlashAttributes().get("testerError")).isEqualTo("tester.accept.missing");
        assertThat(controller.accept("on", new RedirectAttributesModelMap())).startsWith("redirect:/il-test");
        verify(users, never()).acceptTesterTerms(eq(ATHLETE), any());

        assertThat(controller.accept("si", new RedirectAttributesModelMap())).isEqualTo("redirect:/dashboard");
        verify(users).acceptTesterTerms(eq(ATHLETE), any());
    }
}
