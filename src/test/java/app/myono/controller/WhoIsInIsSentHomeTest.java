package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.ExtendedModelMap;

import app.myono.security.PasswordPolicy;
import app.myono.security.Turnstiles;
import app.myono.service.RegistrationService;
import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;

/**
 * Chi è già entrato e apre l'accesso o la registrazione va alla Home (21/11, Luca: *«riesca a raggiungere register anche
 * quando sono loggato»*); chi non è entrato, e anche chi Spring segna come anonimo, vede le pagine come prima.
 */
class WhoIsInIsSentHomeTest {

    private final AuthController controller = new AuthController(mock(RegistrationService.class), new PasswordPolicy(),
            new RateLimiter(), new ClientIpResolver(), 3, 20, Turnstiles.off(), new app.myono.security.CurrentUserProvider(), new app.myono.security.SignInCheck(new app.myono.util.RateLimiter(), app.myono.security.Turnstiles.off()), org.mockito.Mockito.mock(app.myono.security.SignInAtSignUp.class));

    @AfterEach
    void forget() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("collegato: l'accesso e la registrazione portano alla Home")
    void signedInGoesHome() {
        app.myono.security.CurrentUserPrincipal athlete = new app.myono.security.CurrentUserPrincipal(
                new app.myono.security.CurrentUser(java.util.UUID.randomUUID(), "atleta@example.test", "Atleta",
                        app.myono.model.Role.USER), "x", app.myono.model.AccountStatus.ACTIVE);
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                athlete, null, athlete.getAuthorities()));

        assertThat(controller.loginPage(new MockHttpServletRequest(), new ExtendedModelMap())).isEqualTo("redirect:/dashboard");
        assertThat(controller.registerPage(null, new MockHttpServletRequest(), new ExtendedModelMap())).isEqualTo("redirect:/dashboard");
    }

    @Test
    @DisplayName("non collegato, o anonimo per Spring: le due pagine come prima")
    void strangersSeeThePages() {
        assertThat(controller.loginPage(new MockHttpServletRequest(), new ExtendedModelMap())).isEqualTo("auth/login");
        assertThat(controller.registerPage(null, new MockHttpServletRequest(), new ExtendedModelMap())).isEqualTo("auth/register");

        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken("chiave", "anonymousUser",
                AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        assertThat(controller.loginPage(new MockHttpServletRequest(), new ExtendedModelMap())).isEqualTo("auth/login");
        assertThat(controller.registerPage(null, new MockHttpServletRequest(), new ExtendedModelMap())).isEqualTo("auth/register");
    }
}
