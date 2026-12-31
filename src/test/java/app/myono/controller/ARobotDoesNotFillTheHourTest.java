package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BeanPropertyBindingResult;

import com.sun.net.httpserver.HttpServer;

import app.myono.dto.RegistrationForm;
import app.myono.dto.RegistrationResult;
import app.myono.security.PasswordPolicy;
import app.myono.security.Turnstile;
import app.myono.security.Turnstiles;
import app.myono.service.RegistrationService;
import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;

/**
 * La verifica di Cloudflare sulla registrazione (21/11, Turnstile): un modulo che non la passa non arriva al conto della
 * rete né al tetto della piattaforma, e un'iscrizione vera dalla stessa rete passa dopo tre programmi rifiutati, i tre posti
 * dell'ora che senza la verifica avrebbero già speso. Le verifiche di una rete hanno il tetto dei suoi rifiuti, venti all'ora,
 * e una verifica passata restituisce il suo posto. Il tetto dell'ora di tutti si riempiva da fuori da diciassette reti (scan
 * giro 4).
 */
class ARobotDoesNotFillTheHourTest {

    private HttpServer cloudflare;
    private final AtomicReference<String> verdict = new AtomicReference<>("false");
    private final RegistrationService registrations = mock(RegistrationService.class);
    private final ClientIpResolver ips = mock(ClientIpResolver.class);

    @BeforeEach
    void start() throws IOException {
        cloudflare = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        cloudflare.createContext("/siteverify", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] body = ("{\"success\":" + verdict.get() + "}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        cloudflare.start();
        when(registrations.register(any())).thenReturn(RegistrationResult.ok());
        when(ips.resolve(any())).thenReturn("198.51.100.7");
    }

    @AfterEach
    void stop() throws Exception {
        cloudflare.stop(0);
    }

    private AuthController controller(Turnstile turnstile) {
        return new AuthController(registrations, mock(PasswordPolicy.class), new RateLimiter(), ips, 3, 20, turnstile, new app.myono.security.CurrentUserProvider(), new app.myono.security.SignInCheck(new app.myono.util.RateLimiter(), app.myono.security.Turnstiles.off()), org.mockito.Mockito.mock(app.myono.security.SignInAtSignUp.class));
    }

    private Turnstile on() {
        return Turnstiles.at("http://127.0.0.1:" + cloudflare.getAddress().getPort() + "/siteverify",
                Duration.ofMillis(500));
    }

    private static ExtendedModelMap send(AuthController controller, String token) throws Exception {
        ExtendedModelMap model = new ExtendedModelMap();
        RegistrationForm form = new RegistrationForm();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/register");
        if (token != null) {
            request.setParameter(Turnstile.FIELD, token);
        }
        controller.register(form, new BeanPropertyBindingResult(form, "form"), request, new org.springframework.mock.web.MockHttpServletResponse(), model);
        return model;
    }

    @Test
    @DisplayName("senza il gettone, o con uno falso, la registrazione non passa e non spende i tre posti della rete")
    void aRobotSpendsNothing() throws Exception {
        AuthController controller = controller(on());

        assertThat(send(controller, null).getAttribute("errorKey")).isEqualTo("registration.failed.check");
        for (int i = 0; i < 3; i++) {
            assertThat(send(controller, "gettone-falso").getAttribute("errorKey")).isEqualTo("registration.failed.check");
        }
        verify(registrations, never()).register(any());

        verdict.set("true");
        assertThat(send(controller, "gettone-buono").getAttribute("errorKey")).as("la persona vera, dopo").isNull();
        verify(registrations, times(1)).register(any());
        assertThat(send(controller, "gettone-buono").getAttribute("turnstileSiteKey"))
                .as("la pagina mostra il widget").isEqualTo("chiave-pubblica-di-prova");
    }

    @Test
    @DisplayName("le verifiche di una rete hanno il tetto dei rifiuti: venti all'ora, poi non si chiede più a Cloudflare")
    void theChecksHaveACeiling() throws Exception {
        AuthController controller = controller(on());
        for (int i = 0; i < 20; i++) {
            assertThat(send(controller, "gettone-falso").getAttribute("errorKey")).isEqualTo("registration.failed.check");
        }

        assertThat(send(controller, "gettone-falso").getAttribute("errorKey")).isEqualTo("registration.failed.rate-limited");
        verify(registrations, never()).register(any());
    }

    @Test
    @DisplayName("una verifica passata restituisce il suo posto: il tetto dei rifiuti conta i rifiuti")
    void aPassedCheckGivesItsPlaceBack() throws Exception {
        AuthController controller = controller(on());
        for (int i = 0; i < 19; i++) {
            send(controller, "gettone-falso");
        }
        verdict.set("true");
        assertThat(send(controller, "gettone-buono").getAttribute("errorKey")).isNull();

        verdict.set("false");
        assertThat(send(controller, "gettone-falso").getAttribute("errorKey")).as("il ventesimo rifiuto, non il ventunesimo")
                .isEqualTo("registration.failed.check");
        assertThat(send(controller, "gettone-falso").getAttribute("errorKey")).isEqualTo("registration.failed.rate-limited");
    }

    @Test
    @DisplayName("spenta, la registrazione è quella di prima: nessun gettone chiesto, nessun widget")
    void offIsAsBefore() throws Exception {
        ExtendedModelMap model = send(controller(Turnstiles.off()), null);

        assertThat(model.getAttribute("errorKey")).isNull();
        assertThat(model.getAttribute("turnstileSiteKey")).isEqualTo("");
        verify(registrations, times(1)).register(any());
    }
}
