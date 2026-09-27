package app.hybrx.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.hybrx.util.ClientIpResolver;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * Scan S-018: un accesso fallito lascia una riga, e la riga non dice chi.
 *
 * <p>Il gestore reindirizzava e basta; il registro {@code SECURITY} parlava solo quando scattava il
 * limitatore, quindi chi provava lentamente la password di un account, sotto il limite, non lasciava
 * niente. Provato scrivendo davvero la riga e leggendola dal logger, non cercando la stringa nel
 * sorgente: quello che conta è cosa finisce nel log.
 */
class AFailedLoginLeavesALineTest {

    private final Logger security = (Logger) LoggerFactory.getLogger("SECURITY");
    private final ListAppender<ILoggingEvent> lines = new ListAppender<>();

    @AfterEach
    void detach() {
        security.detachAppender(lines);
    }

    @Test
    @DisplayName("un accesso fallito scrive una riga SECURITY con l'IP e lo pseudonimo, mai l'email")
    void aFailureIsLoggedWithoutTheAddress() throws Exception {
        lines.start();
        security.addAppender(lines);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setRemoteAddr("203.0.113.9");
        request.setParameter("username", "mario.rossi@example.com");
        request.setParameter("password", "tentativo");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new FailedLoginHandler(new ClientIpResolver(), mock(UserDetailsService.class),
                mock(PasswordEncoder.class), new app.hybrx.config.BoundedFlashMaps())
                .onAuthenticationFailure(request, response, new BadCredentialsException("no"));

        List<String> written = lines.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(written).singleElement().satisfies(line -> assertThat(line)
                .startsWith("Login failed")
                .contains("ip=203.0.113.9")
                .contains("emailHash=")
                .doesNotContain("mario.rossi")
                .doesNotContain("tentativo"));
        assertThat(response.getRedirectedUrl()).isEqualTo("/login?error");
    }

    /**
     * «In attesa di attivazione» solo a chi ha dato la password giusta: Spring controlla l'account
     * disattivato prima della password, e il messaggio da solo direbbe a chiunque che l'indirizzo
     * esiste.
     */
    @Test
    @DisplayName("il messaggio «in attesa» solo con la password giusta")
    void thePendingMessageNeedsThePassword() throws Exception {
        UserDetailsService users = mock(UserDetailsService.class);
        PasswordEncoder passwords = mock(PasswordEncoder.class);
        org.mockito.Mockito.when(users.loadUserByUsername("mario@example.com")).thenReturn(
                org.springframework.security.core.userdetails.User.withUsername("mario@example.com")
                        .password("hash").disabled(true).build());
        org.mockito.Mockito.when(passwords.matches("giusta", "hash")).thenReturn(true);
        FailedLoginHandler handler = new FailedLoginHandler(new ClientIpResolver(), users, passwords,
                new app.hybrx.config.BoundedFlashMaps());

        assertThat(redirectFor(handler, "giusta")).isEqualTo("/login?pending");
        assertThat(redirectFor(handler, "sbagliata")).isEqualTo("/login?error");
    }

    private static String redirectFor(FailedLoginHandler handler, String password) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setParameter("username", "mario@example.com");
        request.setParameter("password", password);
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationFailure(request, response,
                new org.springframework.security.authentication.DisabledException("pending"));
        return response.getRedirectedUrl();
    }
}
