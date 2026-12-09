package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import app.myono.model.PushPlatform;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.push.PushDevices;
import app.myono.util.RateLimiter;

/**
 * La registrazione del telefono per le notifiche (27/11): legata all'atleta della sessione, con un corpo letto con un tetto e
 * un lettore severo, un codice della forma della sua piattaforma, una piattaforma che è quella del telefono che chiama, e
 * l'interruttore acceso.
 */
class PushDeviceControllerTest {

    private static final UUID ATHLETE = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final String IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) MyonoApp/3";
    private static final String ANDROID = "Mozilla/5.0 (Linux; Android 15) MyonoApp/3";
    private static final String APNS = "ab".repeat(32);

    private final PushDevices devices = mock(PushDevices.class);
    private final RateLimiter limits = mock(RateLimiter.class);
    private PushDeviceController controller;

    @BeforeEach
    void setUp() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "Atleta", app.myono.model.Role.USER));
        when(limits.tryConsumeFor(eq(ATHLETE), anyString(), anyLong(), any(Duration.class))).thenReturn(true);
        when(devices.switchedOn(ATHLETE)).thenReturn(true);
        controller = new PushDeviceController(devices, current, limits);
    }

    private static MockHttpServletRequest sent(String agent, String body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/notifiche/dispositivo");
        request.addHeader("User-Agent", agent);
        request.setContentType("application/json");
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }

    @Test
    @DisplayName("un iPhone registra il suo codice di Apple, per l'atleta della sessione")
    void anIPhoneRegisters() throws Exception {
        var answer = controller.register(sent(IPHONE, "{\"platform\":\"APNS\",\"token\":\"" + APNS + "\"}"));
        assertThat(answer.getStatusCode().value()).isEqualTo(204);
        verify(devices).register(ATHLETE, PushPlatform.APNS, APNS);
    }

    @Test
    @DisplayName("400: un iPhone che dice Google, il browser, un codice di un'altra forma, un campo in più")
    void whatDoesNotFitIsRefused() throws Exception {
        assertThat(controller.register(sent(ANDROID, "{\"platform\":\"APNS\",\"token\":\"" + APNS + "\"}"))
                .getStatusCode().value()).as("Android che dice Apple").isEqualTo(400);
        assertThat(controller.register(sent("Mozilla/5.0 (iPhone) Safari", "{\"platform\":\"APNS\",\"token\":\"" + APNS + "\"}"))
                .getStatusCode().value()).as("Safari, non l'app").isEqualTo(400);
        assertThat(controller.register(sent(IPHONE, "{\"platform\":\"APNS\",\"token\":\"<script>\"}"))
                .getStatusCode().value()).as("un codice che non è esadecimale").isEqualTo(400);
        assertThat(controller.register(sent(IPHONE, "{\"platform\":\"APNS\",\"token\":\"" + APNS + "\",\"userId\":\"x\"}"))
                .getStatusCode().value()).as("un atleta scritto nel corpo").isEqualTo(400);
        assertThat(controller.register(sent(ANDROID, "{\"platform\":\"FCM\",\"token\":\""
                + "a".repeat(PushPlatform.TOKEN_MOST + 1) + "\"}")).getStatusCode().value())
                .as("un codice oltre il tetto, che l'indice unico rifiuterebbe con un 500").isEqualTo(400);
        verify(devices, never()).register(any(), any(), anyString());
    }

    @Test
    @DisplayName("409 con l'interruttore spento, 429 oltre il tetto: in nessuno dei due si registra")
    void offAndTheCap() throws Exception {
        when(devices.switchedOn(ATHLETE)).thenReturn(false);
        assertThat(controller.register(sent(IPHONE, "{\"platform\":\"APNS\",\"token\":\"" + APNS + "\"}"))
                .getStatusCode().value()).isEqualTo(409);
        when(limits.tryConsumeFor(eq(ATHLETE), eq("push-register"), anyLong(), any(Duration.class))).thenReturn(false);
        assertThat(controller.register(sent(IPHONE, "{\"platform\":\"APNS\",\"token\":\"" + APNS + "\"}"))
                .getStatusCode().value()).isEqualTo(429);
        verify(devices, never()).register(any(), any(), anyString());
    }

    @Test
    @DisplayName("togliere il telefono lo toglie all'atleta della sessione; l'interruttore solo con true o false")
    void forgetAndSwitch() throws Exception {
        assertThat(controller.forget(sent(IPHONE, "{\"token\":\"" + APNS + "\"}")).getStatusCode().value()).isEqualTo(204);
        verify(devices).forget(ATHLETE, APNS);
        controller.switchTo("false", new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap());
        verify(devices).switchTo(ATHLETE, false);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> controller.switchTo("forse",
                new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap()))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
    }

    @Test
    @DisplayName("il telefono che non dà il suo codice lo dice: 204 per un motivo dell'elenco, 400 per il resto, e non registra niente")
    void thePhoneSaysWhyItGaveNoCode() throws Exception {
        // 08/12, dal Motorola di Luca: tre volte la pagina ha chiesto il codice e il server non ha ricevuto niente, senza
        // una riga nel registro. Il motivo arriva ora qui, e si scrive.
        for (String code : PushDeviceController.REFUSALS) {
            assertThat(controller.refused(sent(ANDROID, "{\"code\":\"" + code + "\"}")).getStatusCode().value())
                    .as(code).isEqualTo(204);
        }
        assertThat(controller.refused(sent(ANDROID, "{\"code\":\"<script>\"}")).getStatusCode().value())
                .as("un motivo fuori elenco").isEqualTo(400);
        assertThat(controller.refused(sent(ANDROID, "{\"code\":\"DENIED\",\"token\":\"x\"}")).getStatusCode().value())
                .as("un campo in più").isEqualTo(400);
        assertThat(controller.refused(sent("Mozilla/5.0 (Linux; Android 15) Chrome", "{\"code\":\"DENIED\"}"))
                .getStatusCode().value()).as("il browser, non l'app").isEqualTo(400);
        verify(devices, never()).register(any(), any(), anyString());
    }

    @Test
    @DisplayName("i motivi hanno il loro tetto: oltre, 429 senza leggere il corpo")
    void theRefusalsHaveACap() throws Exception {
        when(limits.tryConsumeFor(eq(ATHLETE), eq("push-refused"), anyLong(), any(Duration.class))).thenReturn(false);
        assertThat(controller.refused(sent(ANDROID, "{\"code\":\"DENIED\"}")).getStatusCode().value()).isEqualTo(429);
    }
}
