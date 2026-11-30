package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import app.myono.dto.AthleteNow;
import app.myono.model.BodyArea;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.PainReportRepository.PainReport;

/**
 * Un dolore che l'atleta non dice più (30/11, DA-FARE §115 A). Roberto, trainer della prova: <i>«quella degli infortuni e
 * dolori vari è bella ma non ti fa fare più niente»</i>; Luca: <i>«3 e poi 7, ma solo per i dolori»</i>. Fino ad allora un
 * dolore detto una volta e mai più restava aperto, e frenava la settimana finché l'atleta non lo diceva passato.
 */
class AQuietPainLetsGoTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
    private static final UUID ATHLETE = UUID.randomUUID();

    private static PainReport knee(int intensity, int daysAgo) {
        return new PainReport(BodyArea.KNEE, BodyArea.Side.RIGHT, intensity, TODAY.minusDays(daysAgo),
                TODAY.minusDays(daysAgo).atTime(20, 0).atZone(ROME).toInstant());
    }

    @Test
    @DisplayName("due giorni niente; dal terzo scende, una volta ogni tre giorni; un lieve non scende; dal settimo si chiude")
    void threeThenSeven() {
        assertThat(CoachNudges.quietPains(List.of(knee(6, 2)), TODAY, ROME)).isEmpty();

        var lowered = CoachNudges.quietPains(List.of(knee(6, 3)), TODAY, ROME);
        assertThat(lowered).singleElement().satisfies(one -> {
            assertThat(one.close()).isFalse();
            assertThat(one.subject()).isEqualTo("scende:KNEE:RIGHT:2026-11-27:1");
        });
        assertThat(CoachNudges.quietPains(List.of(knee(5, 6)), TODAY, ROME)).singleElement()
                .satisfies(one -> assertThat(one.subject()).as("la finestra dopo").endsWith(":2"));
        assertThat(CoachNudges.quietPains(List.of(knee(2, 5)), TODAY, ROME)).as("lieve: aspetta il settimo").isEmpty();
        assertThat(CoachNudges.quietPains(List.of(knee(2, 7), knee(8, 9)), TODAY, ROME))
                .allSatisfy(one -> assertThat(one.close()).isTrue()).hasSize(2);
    }

    @Test
    @DisplayName("il giro fa scendere una volta per finestra, e chiude con la frase in chat")
    void theRoundLowersAndCloses() {
        CoachNudgeRepository claims = mock(CoachNudgeRepository.class);
        ChatService chat = mock(ChatService.class);
        PainFollowUp pains = mock(PainFollowUp.class);
        CoachOperations operations = mock(CoachOperations.class);
        PainReport shoulder = new PainReport(BodyArea.SHOULDER, BodyArea.Side.LEFT, 7, TODAY.minusDays(8),
                TODAY.minusDays(8).atTime(9, 0).atZone(ROME).toInstant());
        when(pains.open(ATHLETE)).thenReturn(List.of(knee(6, 4), shoulder));
        when(claims.claim(eq(ATHLETE), eq("PAIN_CHECK"), anyString())).thenReturn(true);
        when(operations.letAQuietPainGo(ATHLETE, BodyArea.SHOULDER, BodyArea.Side.LEFT))
                .thenReturn(Optional.of("Spalla sinistra: non me ne hai più parlato da una settimana, quindi lo tolgo."));
        CoachNudges nudges = new CoachNudges(claims, chat, mock(AthleteClock.class), pains,
                mock(RacesWaitingForAResult.class), mock(HealthSleepService.class), mock(DailyCheckInService.class),
                mock(app.myono.repository.NutritionEntryRepository.class),
                mock(app.myono.repository.PlannedSessionRepository.class), AStaleYesNeverReachesTheModelTest.bundle(),
                mock(app.myono.repository.UserAccountRepository.class), mock(ChatTurnContexts.class));
        nudges.setPainChecks(providing(operations), providing(mock(HistoryAndRecordsService.class)),
                mock(org.springframework.context.ApplicationEventPublisher.class));
        AthleteNow now = new AthleteNow(ROME, TODAY, LocalTime.of(9, 0));

        assertThat(nudges.letQuietPainsGo(ATHLETE, now)).isEqualTo(1);
        verify(operations).easeAQuietPain(ATHLETE, BodyArea.KNEE, BodyArea.Side.RIGHT, 6);
        verify(chat).fromTheCoach(ATHLETE, "Spalla sinistra: non me ne hai più parlato da una settimana, quindi lo tolgo.",
                List.of(), null);

        when(claims.claim(eq(ATHLETE), eq("PAIN_CHECK"), anyString())).thenReturn(false);
        when(operations.letAQuietPainGo(any(), any(), any())).thenReturn(Optional.empty());
        nudges.letQuietPainsGo(ATHLETE, now);
        verify(operations, org.mockito.Mockito.times(1)).easeAQuietPain(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());
        verify(chat, org.mockito.Mockito.times(1)).fromTheCoach(any(), anyString(), any(), any());
        verify(operations, org.mockito.Mockito.times(1)).letAQuietPainGo(any(), any(), any());
        verify(operations, never()).forgetPain(any(), any(), any());
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> providing(T value) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }
}
