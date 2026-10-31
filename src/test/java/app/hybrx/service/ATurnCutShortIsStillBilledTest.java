package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import app.hybrx.dto.ChatReply;
import app.hybrx.model.ChatConversation;
import app.hybrx.model.ChatMessage;
import app.hybrx.repository.ChatMessageRepository;
import app.hybrx.repository.ChatRepository;
import app.hybrx.util.IdGenerator;

/**
 * Un turno che il tetto dei giri di strumenti interrompe lo dice all'atleta, e si paga.
 *
 * <p>Scan S-050: prima il tetto non interrompeva niente; adesso interrompe con
 * {@link BoundedToolRounds.RoundsSpent}, e il ramo che la riceve è quello dei guasti del fornitore,
 * che fino a qui non scriveva nel registro quello che i giri avevano già consumato. Il turno più caro
 * sarebbe stato quello contato come gratuito.
 */
class ATurnCutShortIsStillBilledTest {

    @Test
    @DisplayName("il turno interrotto dal tetto dice di dividere la domanda e scrive i giri nel registro")
    void theCutTurnSaysSoAndIsBilled() {
        UUID athlete = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID();
        UUID callId = UUID.randomUUID();
        UUID turnId = UUID.randomUUID();

        CoachClient coach = mock(CoachClient.class);
        when(coach.get()).thenReturn(Optional.of(mock(ChatClient.class)));
        ChatRepository conversations = mock(ChatRepository.class);
        when(conversations.findByIdAndUserId(conversationId, athlete)).thenReturn(
                Optional.of(new ChatConversation(conversationId, athlete, "Settimana")));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.save(any(ChatMessage.class))).thenAnswer(call -> call.getArgument(0));
        CoachTopicPolicy topics = mock(CoachTopicPolicy.class);
        when(topics.gate(any())).thenReturn(CoachTopicPolicy.Crossing.NONE);
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(athlete, "chat")).thenReturn(new AiBudgetGuard.Reservation(null, callId));
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenReturn(UUID.randomUUID(), turnId, UUID.randomUUID(), UUID.randomUUID());
        BoundedToolRounds rounds = mock(BoundedToolRounds.class);
        when(rounds.spentBy(any())).thenReturn(new BoundedToolRounds.Spent(7, 70_000, 700, null));
        // Il primo passo della chiamata al modello: da dove esca l'interruzione non conta, conta il
        // ramo che la riceve.
        UserService users = mock(UserService.class);
        when(users.getProfile(athlete)).thenThrow(new BoundedToolRounds.RoundsSpent());

        ChatService service = new ChatService(coach, conversations, messages,
                mock(MemoryService.class), mock(CoachPrompt.class), mock(CoachReplyRenderer.class),
                budget, users, mock(NutritionService.class), mock(DashboardService.class),
                mock(BodyComposition.class), ids, mock(AthleteLanguage.class), topics,
                mock(DailyEnergyService.class), mock(AthleteClock.class), mock(WeightLogService.class),
                mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(DailyCheckInService.class), mock(CoachActionTurns.class),
                mock(SelfReportNotes.class), mock(AthleteEventService.class),
                mock(PlannedSessionService.class), rounds,
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.hybrx.repository.PainReportRepository.class)), SecondChecks.off(), SecondChecks.noRewrite(), mock(LifestyleHours.class), mock(SixMonths.class), mock(LookedAt.class), ChatTurnContexts.off(), new LabFacts(org.mockito.Mockito.mock(app.hybrx.repository.LabRepository.class)), org.mockito.Mockito.mock(ScheduledSessions.class));

        ChatReply reply = service.ask(athlete, conversationId, "Riorganizza tutta la settimana",
                List.of(), null);

        assertThat(reply.messageKey()).isEqualTo("chat.error.tooManySteps");
        verify(budget).recordRounds(callId, 70_000, 700);
        verify(budget).releaseCallSlot(any());
    }
}
