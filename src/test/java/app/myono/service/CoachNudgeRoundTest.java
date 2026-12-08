package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.myono.dto.AthleteNow;
import app.myono.model.PushPlatform;
import app.myono.model.SupportedLanguage;
import app.myono.repository.PushDeviceRepository;
import app.myono.repository.UserActivitySummaryRepository;
import app.myono.service.push.CoachPush;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * I messaggi di Java del coach con l'app chiusa (08/12, Luca: «Con risparmio energetico attivo non arrivano notifiche finché
 * non apro l'app»): un giro sul server li scrive per chi può ricevere una notifica, così la notifica parte quando il messaggio
 * è dovuto e non quando l'app si apre. Di giorno soltanto, nella lingua dell'atleta, dopo il buongiorno e non sotto a una
 * proposta appena fatta; mai per chi non è attivo o senza le chiavi delle notifiche.
 */
class CoachNudgeRoundTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final UUID LUCA = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID DAVIDE = UUID.fromString("00000000-0000-0000-0000-0000000000a2");

    private PushDeviceRepository devices;
    private UserActivitySummaryRepository active;
    private CoachPush push;
    private CoachNudges nudges;
    private DayBookends bookends;
    private CoachPendingActions pending;
    private AthleteClock clock;
    private AthleteLanguage language;

    @BeforeEach
    void setUp() {
        devices = mock(PushDeviceRepository.class);
        active = mock(UserActivitySummaryRepository.class);
        push = mock(CoachPush.class);
        nudges = mock(CoachNudges.class);
        bookends = mock(DayBookends.class);
        pending = mock(CoachPendingActions.class);
        clock = mock(AthleteClock.class);
        language = mock(AthleteLanguage.class);
        when(language.of(LUCA)).thenReturn(SupportedLanguage.ITALIAN);
        when(language.of(DAVIDE)).thenReturn(SupportedLanguage.ENGLISH);
        when(push.platformsOn()).thenReturn(EnumSet.of(PushPlatform.APNS));
        when(devices.athletesWithPush(eq(Set.of(PushPlatform.APNS)), anyInt())).thenReturn(List.of(LUCA, DAVIDE));
        when(active.findEngagedSince(any(), any())).thenReturn(List.of(LUCA, DAVIDE));
    }

    private void at(UUID athlete, LocalTime time) {
        when(clock.now(athlete)).thenReturn(new AthleteNow(ROME, LocalDate.of(2026, 12, 8), time));
    }

    private CoachNudgeRound round(boolean enabled) {
        return new CoachNudgeRound(devices, active, push, nudges, bookends, pending, clock, language, enabled);
    }

    @Test
    @DisplayName("alle 13:05 il pasto non registrato si scrive dal server, senza aspettare che l'app si apra, nella lingua di ognuno")
    void theMessagesAreWrittenWithTheAppClosed() {
        at(LUCA, LocalTime.of(13, 5));
        at(DAVIDE, LocalTime.of(13, 5));

        round(true).catchUpDue();

        verify(nudges).catchUp(LUCA, Locale.ITALIAN);
        verify(nudges).catchUp(DAVIDE, Locale.ENGLISH);
    }

    @Test
    @DisplayName("di notte niente: un messaggio dovuto dalle 5 suonerebbe all'alba, e arriva dalle 8")
    void notAtNight() {
        at(LUCA, LocalTime.of(5, 30));
        at(DAVIDE, LocalTime.of(22, 0));

        round(true).catchUpDue();

        verify(nudges, never()).catchUp(any(), any());
        assertThat(CoachNudgeRound.awake(LocalTime.of(7, 59))).isFalse();
        assertThat(CoachNudgeRound.awake(LocalTime.of(8, 0))).isTrue();
        assertThat(CoachNudgeRound.awake(LocalTime.of(21, 59))).isTrue();
    }

    @Test
    @DisplayName("finché il buongiorno sta per arrivare si aspetta: scritta prima, la carta del dolore perderebbe i bottoni")
    void afterTheGoodMorning() {
        at(LUCA, LocalTime.of(8, 0));
        at(DAVIDE, LocalTime.of(8, 0));
        when(bookends.openingExpected(eq(LUCA), any())).thenReturn(true);

        round(true).catchUpDue();

        verify(nudges, never()).catchUp(eq(LUCA), any());
        verify(nudges).catchUp(DAVIDE, Locale.ENGLISH);
    }

    @Test
    @DisplayName("con una proposta appena fatta davanti all'atleta si aspetta: il suo «Sì» non diventa «è ancora aperta»")
    void notUnderAFreshProposal() {
        at(LUCA, LocalTime.of(13, 5));
        at(DAVIDE, LocalTime.of(13, 5));
        when(pending.awaitsAnAnswer(eq(LUCA), any(), eq(CoachNudgeRound.BUSY_FOR))).thenReturn(true);

        round(true).catchUpDue();

        verify(nudges, never()).catchUp(eq(LUCA), any());
        verify(nudges).catchUp(DAVIDE, Locale.ENGLISH);
    }

    @Test
    @DisplayName("chi non è attivo negli ultimi giorni non riceve niente, come il buongiorno")
    void onlyWhoIsActive() {
        at(LUCA, LocalTime.of(13, 5));
        at(DAVIDE, LocalTime.of(13, 5));
        when(active.findEngagedSince(any(), any())).thenReturn(List.of(DAVIDE));

        round(true).catchUpDue();

        verify(nudges, never()).catchUp(eq(LUCA), any());
        verify(nudges).catchUp(DAVIDE, Locale.ENGLISH);
    }

    @Test
    @DisplayName("senza le chiavi delle notifiche il giro non scrive niente: un messaggio che non suona aspetta l'apertura")
    void notWithoutTheKeys() {
        when(push.platformsOn()).thenReturn(EnumSet.noneOf(PushPlatform.class));

        round(true).catchUpDue();

        verifyNoInteractions(devices, nudges);
    }

    @Test
    @DisplayName("un atleta che fallisce non ferma il giro")
    void oneFailureDoesNotStopTheRound() {
        at(LUCA, LocalTime.of(13, 5));
        at(DAVIDE, LocalTime.of(13, 5));
        when(nudges.catchUp(LUCA, Locale.ITALIAN)).thenThrow(new IllegalStateException("database"));

        round(true).catchUpDue();

        verify(nudges).catchUp(DAVIDE, Locale.ENGLISH);
    }

    @Test
    @DisplayName("spento dalla configurazione non legge niente")
    void offDoesNothing() {
        round(false).catchUpDue();

        verifyNoInteractions(devices, nudges, push);
    }
}
