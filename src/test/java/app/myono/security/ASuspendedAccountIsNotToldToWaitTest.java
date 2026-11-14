package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.myono.dto.AuthenticationView;
import app.myono.model.AccountStatus;
import app.myono.model.Role;
import app.myono.service.UserService;
import app.myono.util.ClientIpResolver;

/**
 * Un account sospeso non legge «ti contattiamo a breve» (taglio 10, D3, 27/09).
 *
 * <p><b>Prima</b> il gestore guardava solo {@code DisabledException}, e lo stato arrivava come un booleano
 * ({@code AuthenticationView.enabled}, falso sia per {@code PENDING} sia per {@code SUSPENDED}): chi era stato
 * sospeso, con la password giusta, leggeva «Il tuo account esiste ma non è ancora stato attivato … ti
 * contattiamo a breve», cioè di aspettare una mail che non sarebbe arrivata. {@code AccountStatus} esiste
 * proprio per dare due risposte diverse, e la pagina ne dava una.
 *
 * <p>La catena è quella vera (critica del server, E8): il {@code DatabaseUserDetailsService} vero sul servizio
 * degli utenti finto, il {@code DaoAuthenticationProvider} di Spring, e da lì il gestore. Una
 * {@code LockedException} costruita a mano sarebbe verde anche se il sospeso non diventasse mai «locked».
 * Nessuna enumerazione in più: «sospeso» lo legge solo chi ha dato la password giusta, perché il fornitore
 * della produzione ({@code SecurityConfig.passwordFirst}) guarda la password prima dello stato, con un BCrypt
 * solo per ogni stato ({@code TheSignInChecksThePasswordOnceTest}, S-248).
 */
class ASuspendedAccountIsNotToldToWaitTest {

    private static final String EMAIL = "sospesa@example.com";
    private static final String RIGHT = "la-password-giusta";

    private final PasswordEncoder passwords = PasswordEncoderFactories.createDelegatingPasswordEncoder();
    private final String hash = passwords.encode(RIGHT);

    @Test
    @DisplayName("sospeso con la password giusta: login.suspended")
    void suspendedWithTheRightPassword() {
        assertThat(signIn(AccountStatus.SUSPENDED, RIGHT)).isEqualTo("login.suspended");
    }

    @Test
    @DisplayName("sospeso con la password sbagliata: login.error, come un indirizzo che non c'è")
    void suspendedWithAWrongPassword() {
        assertThat(signIn(AccountStatus.SUSPENDED, "sbagliata")).isEqualTo("login.error");
    }

    @Test
    @DisplayName("in attesa con la password giusta: login.pending, come prima")
    void pendingStaysPending() {
        assertThat(signIn(AccountStatus.PENDING, RIGHT)).isEqualTo("login.pending");
        assertThat(signIn(AccountStatus.PENDING, "sbagliata")).isEqualTo("login.error");
    }

    private String signIn(AccountStatus status, String password) {
        UserService users = mock(UserService.class);
        when(users.findForAuthentication(EMAIL)).thenReturn(Optional.of(
                new AuthenticationView(UUID.randomUUID(), EMAIL, "Sospesa", Role.USER, hash, status)));
        DatabaseUserDetailsService details = new DatabaseUserDetailsService(users);
        AuthenticationManager manager = new ProviderManager(app.myono.config.SecurityConfig.passwordFirst(details, passwords));

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setSession(new MockHttpSession());
        request.setParameter("username", EMAIL);
        request.setParameter("password", password);
        MockHttpServletResponse response = new MockHttpServletResponse();
        try {
            manager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(EMAIL, password));
            throw new AssertionError("un account che non è attivo non entra");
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
