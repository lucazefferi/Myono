package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import app.myono.controller.CurrentAthlete;
import app.myono.controller.LayoutModels;
import app.myono.dto.AthleteProfile;
import app.myono.exception.GlobalMvcExceptionHandler;
import app.myono.exception.NotFoundException;
import app.myono.model.Accent;
import app.myono.model.AthleteType;
import app.myono.model.Lifestyle;
import app.myono.model.Role;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.security.CurrentUser;

/**
 * Una pagina d'errore sa chi la guarda (taglio 9, D1, 27/09).
 *
 * <p><b>Prima.</b> Giulia, scuro e tiffany, apriva un indirizzo che non c'è, o un'attività non sua: la pagina
 * usciva <b>rosa</b> e senza {@code data-theme} (chi aveva il tema chiaro la vedeva scura), il cassetto
 * diceva «MENU» senza la foto e senza «Uso di oggi», il selettore del colore aveva un bottone solo, e il
 * marchio c'era due volte (la barra e il grande sopra la carta). Gli advice che riempiono il layout non
 * girano per un gestore d'eccezione, e il modello della pagina d'errore era vuoto. Ora il gestore lo
 * riempie con gli stessi metodi degli advice ({@code LayoutModel}); sul 500 senza chiedere niente al
 * database: il tema dal cookie, il nome dal principal.
 *
 * <p>Il gestore vero, con gli advice veri e i loro collaboratori finti ({@link LayoutModels}); la pagina
 * resa intera, con il layout ({@link LayoutPages}).
 */
class AnErrorPageWearsTheAthletesLookTest {

    private static final CurrentUser GIULIA =
            new CurrentUser(UUID.randomUUID(), "giulia@example.com", "Giulia Rossi", Role.USER);

    /** Tre modi di sbagliare pagina, e uno di rompere qualcosa. */
    @Controller
    static class Broken {
        @GetMapping("/attivita-non-mia")
        String notMine() {
            throw new NotFoundException("activity of someone else");
        }

        @GetMapping("/pagina-che-non-c-e")
        String nowhere() throws NoResourceFoundException {
            throw new NoResourceFoundException(HttpMethod.GET, "pagina-che-non-c-e", "pagina-che-non-c-e");
        }

        @GetMapping("/si-rompe")
        String breaks() {
            throw new IllegalStateException("qualcosa di nostro");
        }
    }

    private static AthleteProfile giulia() {
        return new AthleteProfile("Giulia Rossi", "giulia@example.com", LocalDate.of(1993, 4, 12),
                new BigDecimal("62"), new BigDecimal("168"), null, SupportedLanguage.ITALIAN,
                Theme.DARK, Accent.NEON, Sex.FEMALE, Lifestyle.ACTIVE, AthleteType.HYBRID,
                null, null, null, "Europe/Rome", false, app.myono.model.LookStyle.BENTO, false);
    }

    private static MvcResult get(app.myono.controller.LayoutModel layout, String path, Cookie... cookies)
            throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new Broken())
                .setControllerAdvice(new GlobalMvcExceptionHandler(layout)).build();
        var request = MockMvcRequestBuilders.get(path);
        if (cookies.length > 0) {
            request = request.cookie(cookies);
        }
        return mvc.perform(request).andReturn();
    }

    private static String rendered(MvcResult result, boolean signedIn) {
        return LayoutPages.render(result.getModelAndView().getViewName(),
                new java.util.HashMap<>(result.getModelAndView().getModel()), signedIn);
    }

    @Test
    @DisplayName("un'attività non sua e un indirizzo che non c'è: il tema, il colore, il nome, i colori")
    void theNotFoundWearsTheLook() throws Exception {
        for (String path : new String[] {"/attivita-non-mia", "/pagina-che-non-c-e"}) {
            MvcResult result = get(LayoutModels.of(giulia(), GIULIA), path);
            assertThat(result.getResponse().getStatus()).isEqualTo(404);
            String page = rendered(result, true);

            assertThat(page).as(path).containsPattern("<html[^>]*data-theme=\"dark\"")
                    .containsPattern("<html[^>]*data-accent=\"neon\"")
                    .as("il nome nel cassetto, e non «MENU»").containsPattern("class=\"menu-title\">Giulia<");
            assertThat(count(page, "name=\"accent\"")).as("tutte le tavolozze nel selettore")
                    .isEqualTo(Accent.values().length);
            String main = LayoutPages.main(page);
            assertThat(main).as("il marchio c'è già nella barra").doesNotContain("class=\"brand\"");
            assertThat(count(page, "<h1[\\s>]")).as("un h1: il titolo della pagina").isEqualTo(1);
        }
    }

    @Test
    @DisplayName("chi non ha fatto l'accesso: nessun cassetto, e il marchio è l'unico")
    void anonymousSeesTheBrand() throws Exception {
        MvcResult result = get(LayoutModels.anonymous(), "/pagina-che-non-c-e");
        String page = rendered(result, false);

        assertThat(page).doesNotContain("menu-panel");
        assertThat(LayoutPages.main(page)).contains("class=\"brand\"");
        assertThat(count(page, "<h1[\\s>]")).isEqualTo(1);
    }

    @Test
    @DisplayName("il 500 non chiede niente al database: il tema dal cookie, il nome dal principal")
    void theServerErrorAsksNothingOfTheDatabase() throws Exception {
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        MvcResult result = get(LayoutModels.of(athlete, GIULIA), "/si-rompe",
                new Cookie("myono_look", "dark.neon"));

        assertThat(result.getResponse().getStatus()).isEqualTo(500);
        verify(athlete, never()).profile();
        String page = rendered(result, true);
        assertThat(page).containsPattern("<html[^>]*data-theme=\"dark\"")
                .containsPattern("<html[^>]*data-accent=\"neon\"")
                .containsPattern("class=\"menu-title\">Giulia<");
    }

    @Test
    @DisplayName("e un 404 che non riesce a leggere il profilo esce lo stesso, con quello che ha")
    void aProfileThatCannotBeReadDoesNotBreakTheNotFound() throws Exception {
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.profile()).thenThrow(new IllegalStateException("il database"));
        MvcResult result = get(LayoutModels.of(athlete, GIULIA), "/pagina-che-non-c-e",
                new Cookie("myono_look", "dark.neon"));

        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        String page = rendered(result, true);
        assertThat(page).containsPattern("<html[^>]*data-theme=\"dark\"").contains("</html>");
    }

    private static int count(String page, String regex) {
        var matcher = Pattern.compile(regex).matcher(page);
        int found = 0;
        while (matcher.find()) {
            found++;
        }
        return found;
    }
}
