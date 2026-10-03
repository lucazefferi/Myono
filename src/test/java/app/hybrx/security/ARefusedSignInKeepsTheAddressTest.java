package app.hybrx.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.FlashMap;

import app.hybrx.config.BoundedFlashMaps;
import app.hybrx.controller.AuthController;
import app.hybrx.dto.TextLimits;
import app.hybrx.service.RegistrationService;
import app.hybrx.util.ClientIpResolver;
import app.hybrx.util.RateLimiter;
import app.hybrx.view.LayoutPages;

/**
 * Un accesso sbagliato non fa riscrivere l'indirizzo (taglio 10, D2, 27/09).
 *
 * <p><b>Prima</b>: scritto l'indirizzo, sbagliata una lettera della password, spuntato «Mantieni l'accesso» -
 * tornava {@code /login?error} con «Credenziali non valide.», l'indirizzo vuoto e la casella tolta (riprodotto
 * sul banco a 360). Su un telefono vuol dire riscrivere un indirizzo intero per una lettera. Lo stesso dopo
 * {@code ?pending} e dopo il limite.
 *
 * <p>Il gestore ora lascia un flash per la pagina di accesso - l'indirizzo tagliato a quanto il campo lascia
 * scrivere, il segno della casella, <b>niente dal campo password</b> - attraverso il gestore limitato del
 * DispatcherServlet ({@link BoundedFlashMaps}, al più cinque per sessione: S-201), con la pagina di arrivo
 * dichiarata (critica del server, E3).
 */
class ARefusedSignInKeepsTheAddressTest {

    private final BoundedFlashMaps flashMaps = new BoundedFlashMaps();
    private final FailedLoginHandler handler = new FailedLoginHandler(new ClientIpResolver(),
            mock(UserDetailsService.class), mock(PasswordEncoder.class), flashMaps);

    @Test
    @DisplayName("dopo un accesso sbagliato la pagina ha l'indirizzo e la casella, e mai la password")
    void theAddressComesBack() throws Exception {
        MockHttpSession session = new MockHttpSession();
        refuse(session, "giulia@example.com", "sbagliata-di-una-lettera", true);

        Map<String, Object> kept = keptFor(session);
        assertThat(kept).containsEntry("signInEmail", "giulia@example.com")
                .containsEntry("signInRemember", true);
        assertThat(kept.values()).as("niente che venga dal campo password")
                .noneMatch(value -> String.valueOf(value).contains("sbagliata"));

        String page = loginPage(kept);
        assertThat(field(page, "username")).contains("value=\"giulia@example.com\"");
        assertThat(field(page, "remember-me")).contains("checked");
        assertThat(field(page, "password")).doesNotContain("value=")
                .as("l'indirizzo c'è: il fuoco va sulla password, scelto dal server")
                .contains("autofocus");
        assertThat(field(page, "username")).doesNotContain("autofocus");
    }

    /** Gemella di {@code AHugeUsernameIsNotKeptTest}: un nome utente da due megabyte non entra nella sessione. */
    @Test
    @DisplayName("un indirizzo enorme si taglia a quanto il campo lascia scrivere")
    void aHugeAddressIsCut() throws Exception {
        MockHttpSession session = new MockHttpSession();
        refuse(session, "a".repeat(2_000_000), "x", false);

        assertThat((String) keptFor(session).get("signInEmail")).hasSize(TextLimits.EMAIL);
    }

    /** Il flash dichiara la pagina a cui va: senza, lo prende la prima richiesta della sessione (E3). */
    @Test
    @DisplayName("il flash è della pagina di accesso, e passa dal gestore con il tetto")
    void theFlashNamesItsPage() throws Exception {
        MockHttpSession session = new MockHttpSession();
        for (int i = 0; i < 6; i++) {
            refuse(session, "giulia" + i + "@example.com", "x", false);
        }
        @SuppressWarnings("unchecked")
        java.util.List<FlashMap> maps = (java.util.List<FlashMap>) session.getAttribute(
                org.springframework.web.servlet.support.SessionFlashMapManager.class.getName() + ".FLASH_MAPS");
        assertThat(maps).as("al più cinque per sessione (S-201)").hasSizeLessThanOrEqualTo(5);
        assertThat(maps).allSatisfy(map -> assertThat(map.getTargetRequestPath()).isEqualTo("/login"));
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

    /** La richiesta come la fa arrivare {@code LoginThrottleFilter}: lo stesso POST, inoltrato. */
    private static org.springframework.test.web.servlet.request.RequestPostProcessor fromTheFilter() {
        return request -> {
            request.setDispatcherType(jakarta.servlet.DispatcherType.FORWARD);
            return request;
        };
    }

    private void refuse(MockHttpSession session, String email, String password, boolean remember)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setSession(session);
        request.setParameter("username", email);
        request.setParameter("password", password);
        if (remember) {
            request.setParameter("remember-me", "on");
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationFailure(request, response, new BadCredentialsException("no"));
        assertThat(response.getRedirectedUrl()).isEqualTo("/login?error");
    }

    /** What the redirect's GET finds, as the DispatcherServlet finds it. */
    private Map<String, Object> keptFor(MockHttpSession session) {
        MockHttpServletRequest follow = new MockHttpServletRequest("GET", "/login");
        follow.setQueryString("error");
        follow.setParameter("error", "");
        follow.setSession(session);
        FlashMap kept = flashMaps.retrieveAndUpdate(follow, new MockHttpServletResponse());
        assertThat((Object) kept).as("il redirect trova il suo flash").isNotNull();
        return kept;
    }

    private static String loginPage(Map<String, Object> flash) throws Exception {
        var model = mvc().perform(MockMvcRequestBuilders.get("/login").param("error", "")
                .flashAttrs(new java.util.HashMap<>(flash))).andReturn().getModelAndView().getModel();
        return LayoutPages.render("auth/login", model, false);
    }

    private static MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(new AuthController(mock(RegistrationService.class),
                new PasswordPolicy(), new RateLimiter(), new ClientIpResolver(), 3, 20)).build();
    }

    /** The opening tag of the field with this id. */
    static String field(String page, String id) {
        int at = page.indexOf("id=\"" + id + "\"");
        assertThat(at).as("il campo " + id + " c'è").isNotNegative();
        return page.substring(page.lastIndexOf('<', at), page.indexOf('>', at) + 1);
    }
}
