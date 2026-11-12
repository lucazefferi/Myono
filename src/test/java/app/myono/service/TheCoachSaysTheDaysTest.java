package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import app.myono.dto.GymCoachReply;
import app.myono.model.SupportedLanguage;

/**
 * La carta «Hybrx dice» del mercoledì 28/10 scriveva «il trail del 26/10 e la Spinta del 27/10»; Luca: <i>«Basta
 * menzionare le date numeriche»</i>. La regola sta nel prompt, e il server la fa rispettare su quello che il modello
 * lascia: qui un modello finto risponde con le date in numeri, e l'atleta legge i giorni.
 */
class TheCoachSaysTheDaysTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    @Test
    @DisplayName("le date in numeri di una risposta arrivano all'atleta come giorni: «di lunedì», «di ieri», «di domani»")
    void theDatesArriveAsDays() {
        ChatClient client = ChatClient.builder(prompt -> new ChatResponse(List.of(new Generation(new AssistantMessage(
                "Il trail del 26/10 e la Spinta del 27/10 sono fatti; la forza del 29/10 resta.")))))
                .build();
        CoachClient coach = mock(CoachClient.class);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserveAdvice(any(), anyString())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(LocalDate.of(2026, 10, 28));
        OneShotCoach oneShot = new OneShotCoach(coach, budget, mock(AiMetrics.class), new CoachReplyRenderer(),
                CoachLanguages.speaking(SupportedLanguage.ITALIAN), new CoachTopicPolicy(), SecondChecks.off(),
                SecondChecks.noRewrite(), clock);

        GymCoachReply reply = oneShot.askForAdvice(ATHLETE, "box-week", "You are Myono.\n", "La settimana.",
                OneShotCoach.ErrorKeys.under("dashboard.comment"));

        assertThat(reply.safeHtml()).contains("Il trail di lunedì e la Spinta di ieri sono fatti; la forza di domani resta.")
                .doesNotContain("26/10").doesNotContain("27/10").doesNotContain("29/10");
    }
}
