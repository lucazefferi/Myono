package app.myono.security;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.servlet.LocaleResolver;

import app.myono.model.AccountStatus;
import app.myono.model.Role;
import app.myono.service.AppOpens;
import app.myono.service.OnboardingService;
import app.myono.service.UserService;

/**
 * <b>Un accesso con la password dice anche da dove</b> (Luca, 26/11: «da dove è stato fatto l'ultimo accesso»). La pagina
 * «Utenti» scrive accanto all'ora il dispositivo dell'ultimo accesso, e un accesso con la password è un ultimo accesso:
 * l'handler vero, con la richiesta dell'app su un iPhone, passa a {@link AppOpens#signedIn} l'iPhone, non il sito.
 */
class ASignInSaysWhereFromTest {

    @Test
    @DisplayName("l'accesso dall'app su iPhone è scritto come iPhone, dal browser come il sito")
    void theDeviceOfTheSignIn() throws Exception {
        AppOpens opens = mock(AppOpens.class);
        UserService users = mock(UserService.class);
        org.mockito.Mockito.when(users.getPreferredLanguage(any())).thenReturn(app.myono.model.SupportedLanguage.values()[0]);
        LanguageAwareAuthenticationSuccessHandler handler = new LanguageAwareAuthenticationSuccessHandler(
                users, mock(LocaleResolver.class), mock(OnboardingService.class), opens);
        UUID athlete = UUID.randomUUID();
        CurrentUserPrincipal principal = new CurrentUserPrincipal(
                new CurrentUser(athlete, "a@example.test", "Ada", Role.USER), "x", AccountStatus.ACTIVE);

        handler.onAuthenticationSuccess(from("Mozilla/5.0 (iPhone; CPU iPhone OS 26_6 like Mac OS X) MyonoApp/1"),
                new MockHttpServletResponse(), new UsernamePasswordAuthenticationToken(principal, null, java.util.List.of()));
        verify(opens).signedIn(athlete, AppOpens.Device.IPHONE);

        handler.onAuthenticationSuccess(from("Mozilla/5.0 (Macintosh) Safari/605.1.15"), new MockHttpServletResponse(),
                new UsernamePasswordAuthenticationToken(principal, null, java.util.List.of()));
        verify(opens).signedIn(athlete, AppOpens.Device.WEB);
        verify(opens, org.mockito.Mockito.times(2)).signedIn(any(), any());
    }

    private static MockHttpServletRequest from(String agent) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.addHeader("User-Agent", agent);
        return request;
    }
}
