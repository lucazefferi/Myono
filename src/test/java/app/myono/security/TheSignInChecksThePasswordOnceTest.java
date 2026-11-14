package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.myono.config.SecurityConfig;
import app.myono.dto.AuthenticationView;
import app.myono.model.AccountStatus;
import app.myono.model.Role;
import app.myono.service.UserService;
import app.myono.util.ClientIpResolver;

/**
 * Un accesso controlla la password <b>una volta</b>, qualunque sia l'account (scan S-248, giro 10, 03/10).
 *
 * <p><b>Prima</b> Spring guardava lo stato prima della password, e per un account in attesa o sospeso il
 * gestore degli accessi falliti rifaceva il BCrypt per decidere se dirlo: due BCrypt contro uno. Il tempo
 * della risposta - la stessa pagina, «credenziali sbagliate» - diceva così chi si era iscritto: ~0,30 s per un
 * indirizzo che non c'è o un account attivo, ~0,59 s per uno in attesa o sospeso, in quattro tentativi. Ora
 * la password viene prima ({@link SecurityConfig#passwordFirst}): sbagliata, «credenziali sbagliate» per
 * tutti; giusta, lo stato dell'account.
 *
 * <p>Il conto delle chiamate a {@code matches} e non un cronometro: il tempo dipende dalla macchina, il
 * numero di BCrypt no, ed è lui che fa il tempo. La catena è quella vera: il {@code DatabaseUserDetailsService}
 * sul servizio degli utenti finto, il fornitore che usa la produzione, il gestore degli accessi falliti.
 */
class TheSignInChecksThePasswordOnceTest {

    private static final String RIGHT = "la-password-giusta";

    private final PasswordEncoder real = PasswordEncoderFactories.createDelegatingPasswordEncoder();
    private final String hash = real.encode(RIGHT);
    private final AtomicInteger checks = new AtomicInteger();
    private final PasswordEncoder counted = new PasswordEncoder() {
        @Override
        public String encode(CharSequence raw) {
            return real.encode(raw);
        }

        @Override
        public boolean matches(CharSequence raw, String encoded) {
            checks.incrementAndGet();
            return real.matches(raw, encoded);
        }
    };

    @ParameterizedTest(name = "{0} con la password sbagliata: un BCrypt e login.error")
    @CsvSource({"NOBODY", "ACTIVE", "PENDING", "SUSPENDED"})
    @DisplayName("password sbagliata: un controllo e la stessa risposta, per ogni stato")
    void aWrongPasswordIsOneCheckForEveryone(String state) {
        String landed = signIn(state, "sbagliata");

        assertThat(checks).as("i BCrypt di un tentativo su %s", state).hasValue(1);
        assertThat(landed).isEqualTo("login.error");
    }

    @ParameterizedTest(name = "{0} con la password giusta: un BCrypt e {1}")
    @CsvSource({"PENDING, login.pending", "SUSPENDED, login.suspended"})
    @DisplayName("password giusta su un account non attivo: un controllo, e lo stato detto a chi la sa")
    void theRightPasswordLearnsTheState(String state, String expected) {
        String landed = signIn(state, RIGHT);

        assertThat(checks).hasValue(1);
        assertThat(landed).isEqualTo(expected);
    }

    private String signIn(String state, String password) {
        String email = "atleta@example.com";
        UserService users = mock(UserService.class);
        when(users.findForAuthentication(email)).thenReturn("NOBODY".equals(state) ? Optional.empty()
                : Optional.of(new AuthenticationView(UUID.randomUUID(), email, "Atleta", Role.USER, hash,
                        AccountStatus.valueOf(state))));
        DatabaseUserDetailsService details = new DatabaseUserDetailsService(users);
        ProviderManager manager = new ProviderManager(SecurityConfig.passwordFirst(details, counted));
        checks.set(0);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setSession(new MockHttpSession());
        request.setParameter("username", email);
        request.setParameter("password", password);
        MockHttpServletResponse response = new MockHttpServletResponse();
        try {
            manager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(email, password));
            throw new AssertionError("nessuno di questi tentativi entra");
        } catch (AuthenticationException refused) {
            try {
                new FailedLoginHandler(new ClientIpResolver())
                        .onAuthenticationFailure(request, response, refused);
            } catch (java.io.IOException | jakarta.servlet.ServletException impossible) {
                throw new AssertionError(impossible);
            }
        }
        assertThat(response.getForwardedUrl()).isEqualTo(FailedLoginHandler.REFUSED_VIEW);
        return (String) request.getAttribute(FailedLoginHandler.NOTICE);
    }
}
