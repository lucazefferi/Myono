package app.myono.service.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.event.CoachWrote;
import app.myono.model.ChatMessage;
import app.myono.model.PushPlatform;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.PushDeviceRepository;
import app.myono.service.CoachReplyRenderer;
import app.myono.util.RateLimiter;

/**
 * Chi manda la notifica di un messaggio del coach (27/11): ai telefoni dell'atleta, con il testo del messaggio letto con
 * l'atleta nella query, il codice non più valido cancellato, il tetto dell'ora, e niente senza le chiavi.
 */
class CoachPushTest {

    private static final UUID ATHLETE = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID MESSAGE = UUID.fromString("00000000-0000-0000-0000-0000000000b2");

    private final PushDeviceRepository devices = mock(PushDeviceRepository.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final CoachReplyRenderer renderer = mock(CoachReplyRenderer.class);
    private final ApnsSender apns = mock(ApnsSender.class);
    private final FcmSender fcm = mock(FcmSender.class);
    private final RateLimiter limits = mock(RateLimiter.class);

    private CoachPush push(Runnable[] ran) {
        return new CoachPush(devices, messages, renderer, apns, fcm, limits, task -> {
            ran[0] = task;
            task.run();
        });
    }

    private void aMessage() {
        ChatMessage message = new ChatMessage(MESSAGE, UUID.randomUUID(), ATHLETE, ChatMessage.Role.ASSISTANT, "Ciao **atleta**");
        when(messages.findByIdAndUserId(MESSAGE, ATHLETE)).thenReturn(Optional.of(message));
        when(renderer.toSafeHtml("Ciao **atleta**")).thenReturn("<p>Ciao <strong>atleta</strong></p>");
        when(limits.tryConsumeFor(eq(ATHLETE), eq("coach-push"), anyLong(), any(Duration.class))).thenReturn(true);
    }

    @Test
    @DisplayName("un iPhone e un Android: «Myono» e il testo a tutti e due, con l'id del messaggio")
    void everyPhoneOfTheAthleteHearsIt() {
        when(apns.enabled()).thenReturn(true);
        aMessage();
        when(devices.devicesOf(ATHLETE)).thenReturn(List.of(
                new PushDeviceRepository.Device(PushPlatform.APNS, "a".repeat(64)),
                new PushDeviceRepository.Device(PushPlatform.FCM, "f".repeat(150))));
        when(apns.send(anyString(), anyString(), anyString(), anyString())).thenReturn(PushOutcome.SENT);
        when(fcm.send(anyString(), anyString(), anyString(), anyString())).thenReturn(PushOutcome.SENT);

        push(new Runnable[1]).on(new CoachWrote(ATHLETE, MESSAGE));

        verify(apns).send("a".repeat(64), "Myono", "Ciao atleta.", MESSAGE.toString());
        verify(fcm).send("f".repeat(150), "Myono", "Ciao atleta.", MESSAGE.toString());
    }

    @Test
    @DisplayName("un codice che Apple dice non più valido si cancella")
    void aGoneTokenIsForgotten() {
        when(apns.enabled()).thenReturn(true);
        aMessage();
        when(devices.devicesOf(ATHLETE)).thenReturn(List.of(new PushDeviceRepository.Device(PushPlatform.APNS, "a".repeat(64))));
        when(apns.send(anyString(), anyString(), anyString(), anyString())).thenReturn(PushOutcome.GONE);

        push(new Runnable[1]).on(new CoachWrote(ATHLETE, MESSAGE));

        verify(devices).forgetToken("a".repeat(64));
    }

    @Test
    @DisplayName("oltre il tetto dell'ora nessun invio; senza telefoni nemmeno la lettura del messaggio")
    void theCapAndNoPhones() {
        when(fcm.enabled()).thenReturn(true);
        aMessage();
        when(limits.tryConsumeFor(eq(ATHLETE), eq("coach-push"), anyLong(), any(Duration.class))).thenReturn(false);
        when(devices.devicesOf(ATHLETE)).thenReturn(List.of(new PushDeviceRepository.Device(PushPlatform.FCM, "f".repeat(150))));
        push(new Runnable[1]).on(new CoachWrote(ATHLETE, MESSAGE));
        verify(fcm, never()).send(anyString(), anyString(), anyString(), anyString());

        when(devices.devicesOf(ATHLETE)).thenReturn(List.of());
        org.mockito.Mockito.clearInvocations(messages);
        push(new Runnable[1]).on(new CoachWrote(ATHLETE, MESSAGE));
        verifyNoInteractions(messages);
    }

    @Test
    @DisplayName("senza le chiavi di Apple né di Google non parte niente, nemmeno il lavoro in sottofondo")
    void withoutKeysNothingStarts() {
        Runnable[] ran = new Runnable[1];
        push(ran).on(new CoachWrote(ATHLETE, MESSAGE));
        assertThat(ran[0]).isNull();
        verifyNoInteractions(devices, messages);
    }

    @Test
    @DisplayName("nel registro l'impronta del telefono, mai il codice")
    void theLogHasAFingerprint() {
        String token = "a".repeat(64);
        assertThat(CoachPush.fingerprint(token)).hasSize(8).doesNotContain("aaaa");
    }
}
