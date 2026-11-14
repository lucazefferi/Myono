package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;

import app.myono.util.ClientIpResolver;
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

        new FailedLoginHandler(new ClientIpResolver())
                .onAuthenticationFailure(request, response, new BadCredentialsException("no"));

        List<String> written = lines.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(written).singleElement().satisfies(line -> assertThat(line)
                .startsWith("Login failed")
                .contains("ip=203.0.113.9")
                .contains("emailHash=")
                .doesNotContain("mario.rossi")
                .doesNotContain("tentativo"));
        assertThat(response.getForwardedUrl()).isEqualTo(FailedLoginHandler.REFUSED_VIEW);
        assertThat(response.getStatus()).as("rifiutato, non un 200 che sembra riuscito").isEqualTo(401);
        assertThat(request.getAttribute(FailedLoginHandler.NOTICE)).isEqualTo("login.error");
    }

    /**
     * Il gestore legge lo stato dall'eccezione, e non ricontrolla la password: un account disattivato arriva qui
     * solo dopo che la password è stata provata giusta dal fornitore ({@code SecurityConfig.passwordFirst}).
     * Ricontrollarla qui era il secondo BCrypt che diceva chi si era iscritto (S-248); la regola «in attesa solo
     * con la password giusta» la tiene {@code TheSignInChecksThePasswordOnceTest}, sulla catena vera.
     */
    @Test
    @DisplayName("lo stato viene dall'eccezione: disattivato «in attesa», bloccato «sospeso», il resto «errore»")
    void theStateComesFromTheException() throws Exception {
        FailedLoginHandler handler = new FailedLoginHandler(new ClientIpResolver());

        assertThat(noticeFor(handler, new org.springframework.security.authentication.DisabledException("p")))
                .isEqualTo("login.pending");
        assertThat(noticeFor(handler, new org.springframework.security.authentication.LockedException("s")))
                .isEqualTo("login.suspended");
        assertThat(noticeFor(handler, new BadCredentialsException("no"))).isEqualTo("login.error");
        assertThat(noticeFor(handler, new org.springframework.security.authentication
                .InternalAuthenticationServiceException("il database non risponde"))).isEqualTo("login.error");
    }

    /** The sentence the refused sign-in is drawn with, after checking it is drawn by a forward, with no session. */
    static String noticeFor(FailedLoginHandler handler, AuthenticationException failure)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setParameter("username", "mario@example.com");
        request.setParameter("password", "qualunque");
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationFailure(request, response, failure);
        assertThat(response.getForwardedUrl()).isEqualTo(FailedLoginHandler.REFUSED_VIEW);
        assertThat(request.getSession(false)).as("un rifiuto non apre una sessione").isNull();
        return (String) request.getAttribute(FailedLoginHandler.NOTICE);
    }
}
