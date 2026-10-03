package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.config.BoundedFlashMaps;
import app.hybrx.controller.AuthController;
import app.hybrx.dto.RegistrationForm;
import app.hybrx.dto.TextLimits;
import app.hybrx.security.FailedLoginHandler;
import app.hybrx.security.PasswordPolicy;
import app.hybrx.service.AthleteClockForTests;
import app.hybrx.service.RegistrationService;
import app.hybrx.service.UserService;
import app.hybrx.util.ClientIpResolver;
import app.hybrx.util.RateLimiter;

/**
 * Le regole dell'ingresso che nessuna prova del taglio 10 guardava (verifica delle prove, 27/09): ognuna chiude
 * una mutazione che restava verde su tutta la suite - l'ordine degli avvisi dell'accesso e il loro tono (A1, A2,
 * A5, A6), «Mantieni l'accesso» rimessa spuntata (A3), l'indirizzo della pagina del limite senza taglio (A4), il
 * tetto dei rifiuti preso a tre (R1), gli anni fino a 99 (O1), un campo nascosto illeggibile che non rifiuta più
 * (O2). Tutto passando dal controller vero e dalla pagina resa.
 */
class TheEntranceHoldsItsRulesTest {

    /** A1, A6: l'ordine detto in {@code chooseTheNotice} (la sessione scaduta prima delle credenziali), in vista. */
    @Test
    @DisplayName("?error&expired: vince «sessione scaduta», rossa, e arriva in vista")
    void expiredWinsOverError() {
        String box = notice(new AuthPages().login(Map.of(), "error", "", "expired", ""));
        assertThat(box).contains("alert-error").contains("data-arrive-here").contains("La sessione è scaduta")
                .doesNotContain("Credenziali non valide");
    }

    /** A2, A5: «in attesa» e «sospeso» sono notizie, non allarmi; e il sospeso non legge di aspettare (D3). */
    @Test
    @DisplayName("in attesa e sospeso: avvisi quieti, ognuno con la sua frase")
    void pendingAndSuspendedAreNotices() {
        String pending = notice(new AuthPages().login(Map.of(), "pending", ""));
        assertThat(pending).contains("alert-notice").doesNotContain("alert-error").contains("non è ancora stato attivato");
        String suspended = notice(new AuthPages().login(Map.of(), "suspended", ""));
        assertThat(suspended).contains("alert-notice").contains("sospeso")
                .doesNotContain("non è ancora stato attivato").doesNotContain("a breve");
    }

    /** A3, T10-D9: «Mantieni l'accesso» è spenta di default, e un rifiuto senza la spunta non la accende. */
    @Test
    @DisplayName("un accesso sbagliato senza la spunta torna senza la spunta")
    void noTickComesBackWithoutTick() throws Exception {
        BoundedFlashMaps flashMaps = new BoundedFlashMaps();
        MockHttpSession session = new MockHttpSession();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setSession(session);
        request.setParameter("username", "giulia@example.com");
        request.setParameter("password", "x");
        new FailedLoginHandler(new ClientIpResolver(), mock(UserDetailsService.class), mock(PasswordEncoder.class),
                flashMaps).onAuthenticationFailure(request, new MockHttpServletResponse(), new BadCredentialsException("no"));
        MockHttpServletRequest follow = new MockHttpServletRequest("GET", "/login");
        follow.setSession(session);
        FlashMap kept = flashMaps.retrieveAndUpdate(follow, new MockHttpServletResponse());
        assertThat((Map<String, Object>) kept).containsEntry("signInRemember", false);
        assertThat(OnboardingPages.field(new AuthPages().login(kept, "error", ""), "remember-me")).doesNotContain("checked");
    }

    /** A4: la pagina del limite taglia l'indirizzo come il gestore ({@code aHugeAddressIsCut}). */
    @Test
    @DisplayName("«troppi tentativi» con un indirizzo enorme: tagliato al campo")
    void theThrottledPageCutsTheAddress() throws Exception {
        var model = MockMvcBuilders.standaloneSetup(new AuthController(mock(RegistrationService.class),
                new PasswordPolicy(), new RateLimiter(), new ClientIpResolver(), 3, 20)).build()
                .perform(MockMvcRequestBuilders.post("/login/throttled").param("username", "a".repeat(100_000))
                        .with(request -> {
                            // Come arriva dal filtro: lo stesso POST, inoltrato.
                            request.setDispatcherType(jakarta.servlet.DispatcherType.FORWARD);
                            return request;
                        }))
                .andReturn().getModelAndView().getModel();
        assertThat((String) model.get("signInEmail")).hasSize(TextLimits.EMAIL);
    }

    /** R1: il tetto dei rifiuti è il suo (20), non quello della rete (3): il quarto errore dice ancora il suo perché. */
    @Test
    @DisplayName("venti errori di battitura dicono ognuno il suo perché; il ventunesimo il limite")
    void twentyTyposAreTwentyReasons() {
        RegistrationService registration = new RegistrationService(mock(UserService.class), mock(PasswordEncoder.class),
                new PasswordPolicy(), AthleteClockForTests.rome(), 1_000);
        ClientIpResolver ips = mock(ClientIpResolver.class);
        when(ips.resolve(any())).thenReturn("203.0.113.9");
        AuthController controller = new AuthController(registration, new PasswordPolicy(), new RateLimiter(), ips, 3, 20);
        for (int i = 1; i <= 21; i++) {
            RegistrationForm form = new RegistrationForm();
            form.setEmail("giulia@example.com");
            form.setDisplayName("Giulia");
            form.setPassword("una frase lunga che nessuno indovina");
            form.setConfirmPassword("diversa " + i);
            form.setBirthDate(java.time.LocalDate.of(1993, 4, 12));
            ExtendedModelMap model = new ExtendedModelMap();
            controller.register(form, new BeanPropertyBindingResult(form, "form"), new MockHttpServletRequest(), model,
                    new RedirectAttributesModelMap());
            assertThat(model.getAttribute("errorKey")).as("il tentativo " + i).isEqualTo(i <= 20
                    ? "registration.failed.password-mismatch" : "registration.failed.rate-limited");
        }
    }

    /** O1: la frase dice «da 0 a 80», e il server lo fa. */
    @Test
    @DisplayName("gli anni d'allenamento: 80 passa, 81 torna con la frase")
    void eightyYearsIsTheCeiling() {
        OnboardingPages ok = new OnboardingPages();
        ok.post("/welcome/sports", "disciplines[0].sport", "RUNNING", "disciplines[0].selected", "true",
                "disciplines[0].yearsTraining", "80");
        verify(ok.users).updateGoals(any(), any(), any());
        OnboardingPages over = new OnboardingPages();
        String page = OnboardingPages.render(over.post("/welcome/sports", "disciplines[0].sport", "RUNNING",
                "disciplines[0].selected", "true", "disciplines[0].yearsTraining", "81"));
        verify(over.users, never()).updateGoals(any(), any(), any());
        assertThat(page).contains("da 0 a 80");
    }

    /** O2: un campo nascosto scritto a mano che non si legge rifiuta il modulo invece di scriverne metà. */
    @Test
    @DisplayName("un numero nascosto illeggibile rifiuta gli obiettivi, niente scritto")
    void anUnreadableHiddenFieldRefuses() {
        OnboardingPages pages = new OnboardingPages();
        String page = OnboardingPages.render(pages.post("/welcome/goals", "goals[0].obstacles", "abc"));
        verify(pages.users, never()).updateGoals(any(), any(), any());
        assertThat(page).contains("Un numero di questa pagina non si legge");
    }

    /** L'avviso dell'accesso, dal tag d'apertura fino alla sua chiusura. */
    private static String notice(String page) {
        String main = LayoutPages.main(page);
        int at = main.indexOf("<div class=\"alert");
        assertThat(at).as("l'avviso c'è").isNotNegative();
        return main.substring(at, main.indexOf("</div>", at));
    }
}
