package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.model.ChatConversation;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;
import app.myono.util.IdGenerator;

/**
 * Una conversazione sola per atleta (Luca, 04/10): la prima domanda la crea, ogni altra la continua. Fino
 * ad allora una domanda senza id apriva un filo nuovo, e il coach ricordava solo gli ultimi scambi del filo
 * in cui si trovava.
 */
class TheAthleteHasOneConversationTest {

    private final UUID athlete = UUID.randomUUID();
    private final ChatRepository conversations = mock(ChatRepository.class);

    private ChatService service() {
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(invocation -> UUID.randomUUID());
        when(conversations.save(any(ChatConversation.class))).thenAnswer(invocation -> invocation.getArgument(0));
        return new ChatService(mock(CoachClient.class), conversations, mock(ChatMessageRepository.class),
                mock(MemoryService.class), mock(CoachPrompt.class), mock(CoachReplyRenderer.class),
                mock(AiBudgetGuard.class), mock(UserService.class), mock(NutritionService.class),
                mock(DashboardService.class), mock(BodyComposition.class), ids, mock(AthleteLanguage.class),
                new CoachTopicPolicy(), mock(DailyEnergyService.class), mock(AthleteClock.class),
                mock(WeightLogService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(DailyCheckInService.class), mock(CoachActionTurns.class), mock(SelfReportNotes.class),
                mock(AthleteEventService.class), mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), SecondChecks.off(), SecondChecks.noRewrite(),
                mock(LifestyleHours.class), mock(SixMonths.class), mock(LookedAt.class), ChatTurnContexts.off(), new LabFacts(org.mockito.Mockito.mock(app.myono.repository.LabRepository.class)), org.mockito.Mockito.mock(ScheduledSessions.class));
    }

    @Test
    @DisplayName("la prima domanda crea la conversazione dell'atleta, con la domanda per titolo")
    void theFirstQuestionCreatesIt() {
        when(conversations.findMostRecent(athlete)).thenReturn(Optional.empty());

        ChatConversation created = service().conversationOf(athlete, "Come imposto la settimana?");

        ArgumentCaptor<ChatConversation> saved = ArgumentCaptor.forClass(ChatConversation.class);
        verify(conversations).save(saved.capture());
        assertThat(saved.getValue().getTitle()).isEqualTo("Come imposto la settimana?");
        assertThat(created).isSameAs(saved.getValue());
    }

    @Test
    @DisplayName("da li' in poi ogni domanda continua quella: niente di nuovo si salva")
    void everyOtherQuestionContinuesIt() {
        ChatConversation theirs = new ChatConversation(UUID.randomUUID(), athlete, "Prima domanda");
        when(conversations.findMostRecent(athlete)).thenReturn(Optional.of(theirs));

        assertThat(service().conversationOf(athlete, "E la palestra?")).isSameAs(theirs);
        verify(conversations, never()).save(any());
    }
}
