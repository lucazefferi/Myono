package app.myono.view;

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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BeanPropertyBindingResult;

import app.myono.controller.AuthController;
import app.myono.dto.RegistrationForm;
import app.myono.dto.TextLimits;
import app.myono.security.PasswordPolicy;
import app.myono.service.AthleteClockForTests;
import app.myono.service.RegistrationService;
import app.myono.service.UserService;
import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;

/**
 * Le regole dell'ingresso che nessuna prova del taglio 10 guardava (verifica delle prove, 27/09): ognuna chiude
 * una mutazione che restava verde su tutta la suite - l'ordine degli avvisi dell'accesso e il loro tono (A1, A2,
 * A5, A6), «Mantieni l'accesso» rimessa spuntata (A3), l'indirizzo della pagina del limite senza taglio (A4), il
 * tetto dei rifiuti preso a tre (R1), gli anni fino a 99 (O1), un campo nascosto illeggibile che non rifiuta più
 * (O2). Tutto passando dal controller vero e dalla pagina resa.
 */
class TheEntranceHoldsItsRulesTest {

    /**
     * A1, A6: l'ordine detto in {@code chooseTheNotice} (la sessione scaduta prima dell'account eliminato), in vista. Le
     * credenziali sbagliate non sono più un parametro dal 14/11: arrivano con l'inoltro del rifiuto, e
     * {@code ?error} non dice niente.
     */
    @Test
    @DisplayName("?error&expired&deleted: vince «sessione scaduta», rossa, e arriva in vista")
    void expiredWinsOverError() {
        String box = notice(new AuthPages().login(Map.of(), "error", "", "expired", "", "deleted", ""));
        assertThat(box).contains("alert-error").contains("data-arrive-here").contains("La sessione è scaduta")
                .doesNotContain("Credenziali non valide").doesNotContain("eliminato");
    }

    /** Il rifiuto dell'accesso: le credenziali e il posto occupato sono allarmi, rossi e in vista (14/11). */
    @Test
    @DisplayName("credenziali sbagliate e server occupato: avvisi rossi, ognuno con la sua frase")
    void aRefusalIsAnAlert() {
        assertThat(notice(new AuthPages().refusedSignIn("login.error"))).contains("alert-error")
                .contains("data-arrive-here").contains("Credenziali non valide");
        assertThat(notice(new AuthPages().refusedSignIn("server.busy"))).contains("alert-error")
                .contains("Troppe richieste in questo momento. Riprova tra qualche secondo.");
    }

    /** A2, A5: «in attesa» e «sospeso» sono notizie, non allarmi; e il sospeso non legge di aspettare (D3). */
    @Test
    @DisplayName("in attesa e sospeso: avvisi quieti, ognuno con la sua frase")
    void pendingAndSuspendedAreNotices() {
        String pending = notice(new AuthPages().refusedSignIn("login.pending"));
        assertThat(pending).contains("alert-notice").doesNotContain("alert-error").contains("non è ancora stato attivato");
        String suspended = notice(new AuthPages().refusedSignIn("login.suspended"));
        assertThat(suspended).contains("alert-notice").contains("sospeso")
                .doesNotContain("non è ancora stato attivato").doesNotContain("a breve");
    }

    /** A3, T10-D9: «Mantieni l'accesso» è spenta di default, e un rifiuto senza la spunta non la accende. */
    @Test
    @DisplayName("un accesso sbagliato senza la spunta torna senza la spunta")
    void noTickComesBackWithoutTick() throws Exception {
        String page = new AuthPages().refusedSignIn("login.error", "username", "giulia@example.com", "password", "x");
        assertThat(OnboardingPages.field(page, "remember-me")).doesNotContain("checked");
        assertThat(OnboardingPages.field(page, "username")).contains("giulia@example.com");
    }

    /** A4: la pagina del limite taglia l'indirizzo come il gestore ({@code aHugeAddressIsCut}). */
    @Test
    @DisplayName("«troppi tentativi» con un indirizzo enorme: tagliato al campo")
    void theThrottledPageCutsTheAddress() throws Exception {
        var model = MockMvcBuilders.standaloneSetup(new AuthController(mock(RegistrationService.class),
                new PasswordPolicy(), new RateLimiter(), new ClientIpResolver(), 3, 20, app.myono.security.Turnstiles.off(), new app.myono.security.CurrentUserProvider(), new app.myono.security.SignInCheck(new app.myono.util.RateLimiter(), app.myono.security.Turnstiles.off()))).build()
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
        AuthController controller = new AuthController(registration, new PasswordPolicy(), new RateLimiter(), ips, 3, 20, app.myono.security.Turnstiles.off(), new app.myono.security.CurrentUserProvider(), new app.myono.security.SignInCheck(new app.myono.util.RateLimiter(), app.myono.security.Turnstiles.off()));
        for (int i = 1; i <= 21; i++) {
            RegistrationForm form = new RegistrationForm();
            form.setEmail("giulia@example.com");
            form.setDisplayName("Giulia");
            form.setPassword("una frase lunga che nessuno indovina");
            form.setConfirmPassword("diversa " + i);
            form.setBirthDate(java.time.LocalDate.of(1993, 4, 12));
            ExtendedModelMap model = new ExtendedModelMap();
            controller.register(form, new BeanPropertyBindingResult(form, "form"), new MockHttpServletRequest(), model);
            assertThat(model.getAttribute("errorKey")).as("il tentativo " + i).isEqualTo(i <= 20
                    ? "registration.failed.password-mismatch" : "registration.failed.rate-limited");
        }
    }

    /** O1: la frase dice «da 0 a 80», e il server lo fa. */
    @Test
    @DisplayName("gli anni d'allenamento: 80 passa, 81 torna con la frase")
    void eightyYearsIsTheCeiling() {
        OnboardingPages ok = new OnboardingPages();
        // Il passo sul chilometro secco, obbligatorio per la corsa dal 26/11.
        ok.post("/welcome/sports", "disciplines[0].sport", "RUNNING", "disciplines[0].selected", "true",
                "disciplines[0].parts[oneKmM]", "5", "disciplines[0].parts[oneKmS]", "30", "disciplines[0].yearsTraining", "80");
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
