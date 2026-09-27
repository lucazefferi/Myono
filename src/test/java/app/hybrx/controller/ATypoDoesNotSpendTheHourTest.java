package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.RegistrationForm;
import app.hybrx.security.PasswordPolicy;
import app.hybrx.service.AthleteClockForTests;
import app.hybrx.service.RegistrationService;
import app.hybrx.service.UserService;
import app.hybrx.util.ClientIpResolver;
import app.hybrx.util.RateLimiter;

/**
 * Tre errori di battitura non chiudono la registrazione di tutta la rete per un'ora (taglio 10, D4, 27/09).
 *
 * <p><b>Prima</b> il secchio della rete ({@code registration-per-hour-per-ip}, tre) si consumava prima di
 * guardare il modulo: le password diverse, una data sotto i sedici anni, una password troppo comune, un
 * consenso non spuntato - ognuno spendeva un posto, e al terzo «Troppi tentativi da questa rete» per un'ora,
 * anche con il modulo giusto e per tutta la famiglia sulla stessa rete. Un modulo rifiutato non tocca il
 * database, non calcola BCrypt e non dice niente di nessun indirizzo: non c'è niente da proteggere col secchio.
 *
 * <p>Con il {@link RegistrationService} <b>vero</b> (critica del server, E9): con un servizio finto la prova
 * guarderebbe solo l'ordine nel controller, e una regola che si divide in due - l'età tolta dai controlli di
 * prima del secchio - resterebbe verde. E i rifiuti hanno un tetto loro, più largo: una persona sbaglia tre
 * volte, non venti, e ogni «troppo giovane» scrive una riga nel registro.
 */
class ATypoDoesNotSpendTheHourTest {

    private static final String GOOD = "una frase lunga che nessuno indovina";

    private final UserService users = mock(UserService.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final RegistrationService registration = new RegistrationService(users, encoder,
            new PasswordPolicy(), AthleteClockForTests.rome(), 1_000);
    private final AuthController controller = new AuthController(registration, new PasswordPolicy(),
            new RateLimiter(), sameNetwork(), 3, 20);

    @Test
    @DisplayName("tre moduli rifiutati e poi quello giusto: l'account nasce, niente «troppi tentativi»")
    void threeTyposThenTheRightForm() {
        when(encoder.encode(any())).thenReturn("{bcrypt}x");
        when(users.createAccount(any(), any(), any(), any(), any(), any())).thenReturn(UUID.randomUUID());

        assertThat(send(form(GOOD, "un'altra frase lunga", adult()))).isEqualTo("registration.failed.password-mismatch");
        assertThat(send(form(GOOD, GOOD, LocalDate.now().minusYears(15)))).isEqualTo("registration.failed.tooYoung");
        assertThat(send(form("password123", "password123", adult()))).isEqualTo("password.too-common");

        assertThat(send(form(GOOD, GOOD, adult()))).as("il quarto, quello giusto, passa").isNull();
        verify(users, times(1)).createAccount(any(), any(), any(), any(), any(), any());
    }

    /** Un errore di binding (un consenso non spuntato) non spende nemmeno lui un posto dell'ora. */
    @Test
    @DisplayName("un consenso non spuntato non spende il posto")
    void aMissingConsentDoesNotSpendIt() {
        when(encoder.encode(any())).thenReturn("{bcrypt}x");
        for (int i = 0; i < 3; i++) {
            RegistrationForm unticked = form(GOOD, GOOD, adult());
            BeanPropertyBindingResult binding = new BeanPropertyBindingResult(unticked, "form");
            binding.rejectValue("healthConsent", "validation.healthConsent.required");
            controller.register(unticked, binding, new MockHttpServletRequest(), new ExtendedModelMap(),
                    new RedirectAttributesModelMap());
        }
        assertThat(send(form(GOOD, GOOD, adult()))).isNull();
    }

    /** Il tetto dei rifiuti: venti all'ora per rete, poi la stessa frase del limite. */
    @Test
    @DisplayName("i rifiuti hanno un tetto loro, più largo")
    void theRefusalsHaveACeilingOfTheirOwn() {
        String last = null;
        for (int i = 0; i < 21; i++) {
            last = send(form(GOOD, "diversa " + i, adult()));
        }
        assertThat(last).isEqualTo("registration.failed.rate-limited");
    }

    /** The key the page reads, or null when the form went through to the login. */
    private String send(RegistrationForm form) {
        ExtendedModelMap model = new ExtendedModelMap();
        String view = controller.register(form, new BeanPropertyBindingResult(form, "form"),
                new MockHttpServletRequest(), model, new RedirectAttributesModelMap());
        return view.startsWith("redirect:") ? null : (String) model.getAttribute("errorKey");
    }

    private static RegistrationForm form(String password, String confirm, LocalDate born) {
        RegistrationForm form = new RegistrationForm();
        form.setEmail("giulia@example.com");
        form.setDisplayName("Giulia");
        form.setPassword(password);
        form.setConfirmPassword(confirm);
        form.setBirthDate(born);
        form.setPrivacyAccepted(true);
        form.setHealthConsent(true);
        return form;
    }

    private static LocalDate adult() {
        return LocalDate.of(1993, 4, 12);
    }

    private static ClientIpResolver sameNetwork() {
        ClientIpResolver ips = mock(ClientIpResolver.class);
        when(ips.resolve(any())).thenReturn("203.0.113.9");
        return ips;
    }
}
