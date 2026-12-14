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

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import app.myono.event.FlameGiven;
import app.myono.event.FollowStarted;
import app.myono.model.PushPlatform;
import app.myono.repository.NoticeRepository;
import app.myono.repository.NoticeRepository.PushLine;
import app.myono.repository.PushDeviceRepository;
import app.myono.util.RateLimiter;

/**
 * The notifications of a flame and of a new follower (14/12): the sentence of «Notifiche» in the receiver's language, a tap
 * that names only a kind and a workout's id, nothing once the flame or the follow is gone, and the two limits.
 */
class SocialPushTest {

    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID GIVER = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    private static final UUID RUN = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final String IPHONE = "a".repeat(64);
    private static final String ANDROID = "f".repeat(150);

    private final PushDeviceRepository devices = mock(PushDeviceRepository.class);
    private final NoticeRepository notices = mock(NoticeRepository.class);
    private final ApnsSender apns = mock(ApnsSender.class);
    private final FcmSender fcm = mock(FcmSender.class);
    private final RateLimiter limits = mock(RateLimiter.class);

    private static ReloadableResourceBundleMessageSource messages() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("file:" + Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private SocialPush push() {
        return new SocialPush(devices, notices, messages(), apns, fcm, limits, Runnable::run);
    }

    private void phonesAndRoom() {
        when(apns.enabled()).thenReturn(true);
        when(devices.devicesOf(any())).thenReturn(List.of(new PushDeviceRepository.Device(PushPlatform.APNS, IPHONE),
                new PushDeviceRepository.Device(PushPlatform.FCM, ANDROID)));
        when(limits.tryConsumeFor(any(), anyString(), anyLong(), any(Duration.class))).thenReturn(true);
        when(apns.send(anyString(), anyString(), anyString(), anyString(), any(PushTap.class))).thenReturn(PushOutcome.SENT);
        when(fcm.send(anyString(), anyString(), anyString(), anyString(), any(PushTap.class))).thenReturn(PushOutcome.SENT);
    }

    @Test
    @DisplayName("un flame: la frase di «Notifiche» con la disciplina, e il tocco apre quell'allenamento")
    void aFlameSaysWhoAndOpensTheWorkout() {
        phonesAndRoom();
        when(notices.flameLine(OWNER, GIVER, RUN)).thenReturn(Optional.of(new PushLine("Anna Bianchi", "RUNNING", "it")));

        push().on(new FlameGiven(OWNER, GIVER, RUN));

        String said = "Anna Bianchi ha assegnato un flame alla tua attività di corsa 🔥";
        verify(apns).send(IPHONE, PushText.TITLE, said, "flame-" + RUN, new PushTap("flame", RUN.toString()));
        verify(fcm).send(ANDROID, PushText.TITLE, said, "flame-" + RUN, new PushTap("flame", RUN.toString()));
    }

    @Test
    @DisplayName("un follow: «ha iniziato a seguirti», nella lingua di chi lo riceve, e il tocco apre «Notifiche»")
    void aFollowSaysWhoInTheReceiversLanguage() {
        phonesAndRoom();
        when(notices.followLine(OWNER, GIVER)).thenReturn(Optional.of(new PushLine("Marco Rossi", null, "en")));

        push().on(new FollowStarted(OWNER, GIVER));

        verify(apns).send(eq(IPHONE), eq(PushText.TITLE), eq("Marco Rossi started following you"), eq("follow-" + GIVER),
                eq(PushTap.FOLLOW));
    }

    @Test
    @DisplayName("un flame tolto prima della notifica non manda niente")
    void aFlameTakenBackSendsNothing() {
        phonesAndRoom();
        when(notices.flameLine(OWNER, GIVER, RUN)).thenReturn(Optional.empty());

        push().on(new FlameGiven(OWNER, GIVER, RUN));

        verify(apns, never()).send(anyString(), anyString(), anyString(), anyString(), any(PushTap.class));
        verify(fcm, never()).send(anyString(), anyString(), anyString(), anyString(), any(PushTap.class));
    }

    @Test
    @DisplayName("una al giorno per persona: un flame tolto e rimesso non suona due volte")
    void onceADayForEachGiver() {
        phonesAndRoom();
        when(limits.tryConsumeFor(OWNER, "flame-push:" + GIVER, SocialPush.PER_PAIR_A_DAY, Duration.ofDays(1)))
                .thenReturn(false);

        push().on(new FlameGiven(OWNER, GIVER, RUN));

        verifyNoInteractions(notices);
        verify(apns, never()).send(anyString(), anyString(), anyString(), anyString(), any(PushTap.class));
    }

    @Test
    @DisplayName("oltre il tetto dell'ora la notifica non parte")
    void theHourlyCapHoldsItBack() {
        phonesAndRoom();
        when(notices.flameLine(OWNER, GIVER, RUN)).thenReturn(Optional.of(new PushLine("Anna", "STRENGTH", "it")));
        when(limits.tryConsumeFor(OWNER, "social-push", SocialPush.PER_HOUR, Duration.ofHours(1))).thenReturn(false);

        push().on(new FlameGiven(OWNER, GIVER, RUN));

        verify(apns, never()).send(anyString(), anyString(), anyString(), anyString(), any(PushTap.class));
    }

    @Test
    @DisplayName("senza le chiavi di Apple e di Google non si fa niente")
    void nothingWithoutTheKeys() {
        push().on(new FlameGiven(OWNER, GIVER, RUN));

        verifyNoInteractions(notices, devices, limits);
    }

    @Test
    @DisplayName("la disciplina come la dice la frase, e «allenamento» per uno sport senza parole sue")
    void theSportWord() {
        ReloadableResourceBundleMessageSource source = messages();
        assertThat(SocialPush.sportWord(new PushLine("A", "STRENGTH", "it"), source, Locale.ITALIAN)).isEqualTo("palestra");
        assertThat(SocialPush.sportWord(new PushLine("A", "SWIMMING", "en"), source, Locale.ENGLISH)).isEqualTo("swimming");
        assertThat(SocialPush.sportWord(new PushLine("A", "MOTOCROSS", "it"), source, Locale.ITALIAN))
                .isEqualTo(SocialPush.sportWord(new PushLine("A", null, "it"), source, Locale.ITALIAN));
    }
}
