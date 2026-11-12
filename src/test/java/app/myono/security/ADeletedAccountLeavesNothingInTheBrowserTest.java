package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionRegistryImpl;

import app.myono.model.Role;

/**
 * Cancellare l'account lascia nel browser quello che lascia il logout: niente.
 *
 * <p>Il logout toglie i due cookie e manda {@code Clear-Site-Data: "storage"}, per le pagine che htmx
 * aveva salvato in {@code localStorage} prima di S-121. La cancellazione invalidava la sessione e
 * basta: il cookie del «ricordami» restava, e le pagine salvate restavano su un computer condiviso
 * dopo che l'account non c'era più (scan, giro 3, S-178). Ora le due strade passano dallo stesso
 * {@link SessionTerminator#FORGET_THE_BROWSER}.
 */
class ADeletedAccountLeavesNothingInTheBrowserTest {

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("la risposta alla cancellazione toglie i due cookie e chiede di svuotare la memoria del sito")
    void theBrowserForgetsTheAccount() {
        CurrentUserPrincipal me = new CurrentUserPrincipal(
                new CurrentUser(UUID.randomUUID(), "a@b.c", "A", Role.USER), "hash", app.myono.model.AccountStatus.ACTIVE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(me, null, me.getAuthorities()));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSecure(true);
        request.setSession(new MockHttpSession(null, "mia"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        new SessionTerminator(new SessionRegistryImpl(),
                org.mockito.Mockito.mock(app.myono.repository.UserAccountRepository.class))
                .endSession(request, response);

        assertThat(response.getHeader("Clear-Site-Data")).isEqualTo("\"storage\"");
        assertThat(Arrays.stream(response.getCookies()).filter(c -> c.getMaxAge() == 0)
                .map(jakarta.servlet.http.Cookie::getName))
                .containsExactlyInAnyOrder("JSESSIONID", "myono-remember", "hybrx-remember");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
