package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BeanPropertyBindingResult;

import app.myono.dto.RegistrationForm;
import app.myono.dto.RegistrationResult;
import app.myono.service.RegistrationService;
import app.myono.security.PasswordPolicy;
import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;

/**
 * La registrazione si conta per rete, come l'accesso.
 *
 * <p>Giro 3 dello scan (GDPR-2). Il limite era per indirizzo esatto, e un abbonato IPv6 riceve un
 * /64 intero: ogni richiesta un indirizzo nuovo, e un secchio nuovo. Da lì si creavano account senza
 * limite - un BCrypt e una riga ciascuno - e chiavi nuove nella cache dei limiti. L'accesso contava
 * già per /64 (S-025); la registrazione no.
 */
class ARegistrationIsCountedPerNetworkTest {

    @Test
    @DisplayName("quattro iscrizioni da quattro indirizzi dello stesso /64: la quarta è rifiutata")
    void oneNetworkIsOneBucket() throws Exception {
        RegistrationService registrations = mock(RegistrationService.class);
        when(registrations.register(any())).thenReturn(RegistrationResult.ok());
        ClientIpResolver ips = mock(ClientIpResolver.class);
        when(ips.resolve(any())).thenReturn("2001:db8:0:1::1", "2001:db8:0:1::2",
                "2001:db8:0:1::3", "2001:db8:0:1::4");
        AuthController controller = new AuthController(registrations, mock(PasswordPolicy.class),
                new RateLimiter(), ips, 3, 20, app.myono.security.Turnstiles.off(), new app.myono.security.CurrentUserProvider(), new app.myono.security.SignInCheck(new app.myono.util.RateLimiter(), app.myono.security.Turnstiles.off()), org.mockito.Mockito.mock(app.myono.security.SignInAtSignUp.class));

        ExtendedModelMap last = new ExtendedModelMap();
        for (int i = 0; i < 4; i++) {
            last = new ExtendedModelMap();
            RegistrationForm form = new RegistrationForm();
            controller.register(form, new BeanPropertyBindingResult(form, "form"),
                    new MockHttpServletRequest(), new org.springframework.mock.web.MockHttpServletResponse(), last);
        }

        assertThat(last.getAttribute("errorKey")).isEqualTo("registration.failed.rate-limited");
        verify(registrations, times(3)).register(any());
    }
}
