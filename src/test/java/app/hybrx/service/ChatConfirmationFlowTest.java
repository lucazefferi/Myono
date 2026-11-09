package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.hybrx.dto.ChatReply;
import app.hybrx.model.AppSection;
import app.hybrx.model.ChatConversation;
import app.hybrx.model.ChatMessage;
import app.hybrx.repository.ChatMessageRepository;
import app.hybrx.repository.ChatRepository;
import app.hybrx.util.IdGenerator;

class ChatConfirmationFlowTest {

    @Test
    @DisplayName("a yes applies and stores its link even when no AI provider is contacted")
    void confirmationBypassesProviderAndPersistsTheAffectedSection() {
        UUID athlete = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID();
        ChatConversation conversation =
                new ChatConversation(conversationId, athlete, "Cambia obiettivo");

        CoachClient coach = mock(CoachClient.class);
        ChatRepository conversations = mock(ChatRepository.class);
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        CoachReplyRenderer renderer = mock(CoachReplyRenderer.class);
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        CoachTopicPolicy topicPolicy = mock(CoachTopicPolicy.class);
        IdGenerator ids = mock(IdGenerator.class);
        CoachActionTurns actionTurns = mock(CoachActionTurns.class);

        when(actionTurns.resolve(athlete, conversationId, "Sì"))
                .thenReturn(Optional.of(new CoachActionTurns.ResolvedAction(
                        "Fatto: ho aggiornato i tuoi obiettivi.", List.of(AppSection.GOALS))));
        when(conversations.findByIdAndUserId(conversationId, athlete))
                .thenReturn(Optional.of(conversation));
        when(ids.newId()).thenReturn(UUID.randomUUID(), UUID.randomUUID());
        when(messages.save(any(ChatMessage.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(renderer.toSafeHtml("Fatto: ho aggiornato i tuoi obiettivi."))
                .thenReturn("<p>Fatto: ho aggiornato i tuoi obiettivi.</p>");

        ChatService service = new ChatService(
                coach,
                conversations,
                messages,
                mock(MemoryService.class),
                mock(CoachPrompt.class),
                renderer,
                budget,
                mock(UserService.class),
                mock(NutritionService.class),
                mock(DashboardService.class),
                mock(BodyComposition.class),
                ids,
                mock(AthleteLanguage.class),
                topicPolicy,
                mock(DailyEnergyService.class),
                mock(AthleteClock.class),
                mock(WeightLogService.class),
                mock(HealthSleepService.class),
                mock(HealthStepsService.class),
                mock(DailyCheckInService.class),
                actionTurns,
                mock(SelfReportNotes.class),
                mock(AthleteEventService.class),
                mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5), new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.hybrx.repository.PainReportRepository.class)), SecondChecks.off(), SecondChecks.noRewrite(), mock(LifestyleHours.class), mock(SixMonths.class), mock(LookedAt.class), ChatTurnContexts.off(), new LabFacts(org.mockito.Mockito.mock(app.hybrx.repository.LabRepository.class)), org.mockito.Mockito.mock(ScheduledSessions.class));

        ChatReply reply = service.ask(athlete, conversationId, "Sì", List.of(), null);

        assertThat(reply.isAnswered()).isTrue();
        ArgumentCaptor<ChatMessage> stored = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(3)).save(stored.capture());
        // What the athlete reads is the stored message: the page draws the thread from there.
        assertThat(stored.getAllValues())
                .filteredOn(message -> message.getRole() == ChatMessage.Role.ASSISTANT)
                .extracting(ChatMessage::getContent)
                .anySatisfy(content -> assertThat(content).contains("aggiornato i tuoi obiettivi"));
        assertThat(stored.getAllValues())
                .filteredOn(message -> message.getRole() == ChatMessage.Role.ASSISTANT)
                .allSatisfy(message ->
                        assertThat(message.offeredSections()).containsExactly(AppSection.GOALS));
        verifyNoInteractions(coach, budget, topicPolicy);
    }

    /**
     * Un messaggio che non risponde alla proposta aperta la chiude prima di ogni altra cosa (09/11): prima del perimetro,
     * del tetto e del modello, così il giro del modello parte senza proposte vive e la nuova arriva con la sua domanda.
     */
    @Test
    @DisplayName("una richiesta nuova, al posto del sì o del no, chiude la proposta aperta prima del giro")
    void aNewRequestLetsTheOpenProposalGo() {
        UUID athlete = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID();
        ChatRepository conversations = mock(ChatRepository.class);
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        CoachTopicPolicy topicPolicy = mock(CoachTopicPolicy.class);
        IdGenerator ids = mock(IdGenerator.class);
        CoachActionTurns actionTurns = mock(CoachActionTurns.class);
        String asked = "Sposta la palestra a domani e annulla corsa di domani";

        when(actionTurns.resolve(athlete, conversationId, asked)).thenReturn(Optional.empty());
        when(conversations.findByIdAndUserId(conversationId, athlete))
                .thenReturn(Optional.of(new ChatConversation(conversationId, athlete, "Settimana")));
        when(ids.newId()).thenReturn(UUID.randomUUID(), UUID.randomUUID());
        when(messages.save(any(ChatMessage.class))).thenAnswer(invocation -> invocation.getArgument(0));
        // Il perimetro ferma la domanda subito dopo: qui conta solo che la proposta sia stata chiusa prima.
        when(topicPolicy.gate(asked)).thenReturn(CoachTopicPolicy.Crossing.OFF_TOPIC);
        when(topicPolicy.replyFor(any(), any())).thenReturn("Fuori tema.");
        CoachReplyRenderer renderer = mock(CoachReplyRenderer.class);
        when(renderer.toSafeHtml(any())).thenReturn("<p>Fuori tema.</p>");

        ChatService service = new ChatService(
                mock(CoachClient.class), conversations, messages, mock(MemoryService.class), mock(CoachPrompt.class),
                renderer, mock(AiBudgetGuard.class), mock(UserService.class), mock(NutritionService.class),
                mock(DashboardService.class), mock(BodyComposition.class), ids, mock(AthleteLanguage.class), topicPolicy,
                mock(DailyEnergyService.class), mock(AthleteClock.class), mock(WeightLogService.class),
                mock(HealthSleepService.class), mock(HealthStepsService.class), mock(DailyCheckInService.class), actionTurns,
                mock(SelfReportNotes.class), mock(AthleteEventService.class), mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class),
                        org.mockito.Mockito.mock(app.hybrx.repository.PainReportRepository.class)),
                SecondChecks.off(), SecondChecks.noRewrite(), mock(LifestyleHours.class), mock(SixMonths.class),
                mock(LookedAt.class), ChatTurnContexts.off(),
                new LabFacts(org.mockito.Mockito.mock(app.hybrx.repository.LabRepository.class)),
                org.mockito.Mockito.mock(ScheduledSessions.class));

        service.ask(athlete, conversationId, asked, List.of(), null);

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(actionTurns, topicPolicy);
        order.verify(actionTurns).resolve(athlete, conversationId, asked);
        order.verify(actionTurns).letGoOfTheIgnored(athlete, conversationId);
        order.verify(topicPolicy).gate(asked);
    }
}
