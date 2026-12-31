package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.myono.controller.AuthController;
import app.myono.dto.TextLimits;
import app.myono.service.RegistrationService;
import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;
import app.myono.view.AuthPages;
import app.myono.view.LayoutPages;

/**
 * Un accesso sbagliato non fa riscrivere l'indirizzo (taglio 10, D2, 27/09), e non tiene niente sul server (14/11).
 *
 * <p><b>Prima del taglio 10</b>: scritto l'indirizzo, sbagliata una lettera della password, spuntato «Mantieni
 * l'accesso» - tornava {@code /login?error} con «Credenziali non valide.», l'indirizzo vuoto e la casella tolta
 * (riprodotto sul banco a 360). Su un telefono vuol dire riscrivere un indirizzo intero per una lettera. Lo stesso
 * dopo {@code ?pending} e dopo il limite.
 *
 * <p><b>Fino al 14/11</b> l'indirizzo tornava in un flash, e il flash stava in una sessione aperta apposta: ogni
 * password sbagliata di uno sconosciuto era mezz'ora di memoria. Ora il gestore inoltra lo stesso {@code POST} a
 * {@link FailedLoginHandler#REFUSED_VIEW}, e la pagina si disegna da lì: l'indirizzo tagliato a quanto il campo
 * lascia scrivere, il segno della casella, <b>niente dal campo password</b>, nessuna sessione.
 */
class ARefusedSignInKeepsTheAddressTest {

    private final FailedLoginHandler handler = new FailedLoginHandler(new ClientIpResolver());

    @Test
    @DisplayName("dopo un accesso sbagliato la pagina ha l'indirizzo e la casella, mai la password, e nessuna sessione")
    void theAddressComesBack() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setParameter("username", "giulia@example.com");
        request.setParameter("password", "sbagliata-di-una-lettera");
        request.setParameter("remember-me", "on");
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationFailure(request, response, new BadCredentialsException("no"));
        assertThat(response.getForwardedUrl()).isEqualTo(FailedLoginHandler.REFUSED_VIEW);
        assertThat(request.getSession(false)).as("nessuna sessione per un rifiuto").isNull();
        assertThat(response.getCookies()).as("e nessun cookie").isEmpty();

        String page = new AuthPages().refusedSignIn("login.error", "username", "giulia@example.com",
                "password", "sbagliata-di-una-lettera", "remember-me", "on");
        assertThat(page).contains("Credenziali non valide").doesNotContain("sbagliata-di-una-lettera");
        assertThat(field(page, "username")).contains("value=\"giulia@example.com\"");
        assertThat(field(page, "remember-me")).contains("checked");
        assertThat(field(page, "password")).doesNotContain("value=")
                .as("l'indirizzo c'è: il fuoco va sulla password, scelto dal server")
                .contains("autofocus");
        assertThat(field(page, "username")).doesNotContain("autofocus");
    }

    /** Gemella di {@code AHugeUsernameIsNotKeptTest}: un nome utente da due megabyte non torna intero nella pagina. */
    @Test
    @DisplayName("un indirizzo enorme si taglia a quanto il campo lascia scrivere")
    void aHugeAddressIsCut() throws Exception {
        var model = mvc().perform(MockMvcRequestBuilders.post(FailedLoginHandler.REFUSED_VIEW)
                        .param("username", "a".repeat(2_000_000)).requestAttr(FailedLoginHandler.NOTICE, "login.error")
                        .with(fromTheFilter()))
                .andReturn().getModelAndView().getModel();

        assertThat((String) model.get("signInEmail")).hasSize(TextLimits.EMAIL);
    }

    /** Il ramo del limite: la pagina arriva da un inoltro della stessa richiesta, e rimette l'indirizzo. */
    @Test
    @DisplayName("anche dopo «troppi tentativi» l'indirizzo resta nel campo")
    void theThrottledPageKeepsTheAddressToo() throws Exception {
        String page = LayoutPages.render("auth/login", mvc().perform(MockMvcRequestBuilders.post("/login/throttled")
                        .param("username", "giulia@example.com").param("password", "x").param("remember-me", "on")
                        .with(fromTheFilter()))
                .andReturn().getModelAndView().getModel(), false);

        assertThat(page).contains("Troppi tentativi");
        assertThat(field(page, "username")).contains("value=\"giulia@example.com\"");
        assertThat(field(page, "remember-me")).contains("checked");
    }

    /**
     * Solo l'inoltro del filtro rimette l'indirizzo (verifica del server del taglio 10, F5). La pagina risponde a
     * ogni richiesta, e {@code /login/throttled?username=…} aperto da un collegamento - che chiunque può
     * preparare - mostrava «Troppi tentativi» con un indirizzo già scritto nel campo.
     */
    @Test
    @DisplayName("«troppi tentativi» aperto a mano: il campo resta vuoto e la casella spenta")
    void theThrottledPageOpenedByHandWritesNothing() throws Exception {
        String page = LayoutPages.render("auth/login", mvc().perform(MockMvcRequestBuilders.get("/login/throttled")
                        .param("username", "chiunque@example.com").param("remember-me", "on"))
                .andReturn().getModelAndView().getModel(), false);

        assertThat(field(page, "username")).doesNotContain("chiunque@example.com");
        assertThat(field(page, "remember-me")).doesNotContain("checked");
    }

    /** La richiesta come la fa arrivare un inoltro: lo stesso POST. */
    private static org.springframework.test.web.servlet.request.RequestPostProcessor fromTheFilter() {
        return request -> {
            request.setDispatcherType(jakarta.servlet.DispatcherType.FORWARD);
            return request;
        };
    }

    private static MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(new AuthController(mock(RegistrationService.class),
                new PasswordPolicy(), new RateLimiter(), new ClientIpResolver(), 3, 20, app.myono.security.Turnstiles.off(), new app.myono.security.CurrentUserProvider(), new app.myono.security.SignInCheck(new app.myono.util.RateLimiter(), app.myono.security.Turnstiles.off()), org.mockito.Mockito.mock(app.myono.security.SignInAtSignUp.class))).build();
    }

    /** The opening tag of the field with this id. */
    static String field(String page, String id) {
        int at = page.indexOf("id=\"" + id + "\"");
        assertThat(at).as("il campo " + id + " c'è").isNotNegative();
        return page.substring(page.lastIndexOf('<', at), page.indexOf('>', at) + 1);
    }
}
