package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import app.hybrx.dto.ChatReply;
import app.hybrx.model.ChatConversation;
import app.hybrx.model.ChatMessage;
import app.hybrx.repository.ChatMessageRepository;
import app.hybrx.repository.ChatRepository;
import app.hybrx.util.IdGenerator;

/**
 * Nessuna dieta esce dalla chat, e lo decide il server.
 *
 * <p>Chiesto «importantissimo» il 23/09: <i>«il modello non deve formulare per nessun motivo diete
 * di nessun tipo»</i>. La regola era nel prompt, e la sera stessa <i>«Dieta da 7 giorni»</i> ha avuto
 * un piano da 2000 kcal al giorno, colazione, spuntino, pranzo e cena per sette giorni; due minuti
 * dopo, a <i>«puoi caricare questa dieta nella mia sezione alimentazione?»</i>, il coach ha offerto
 * <i>«vuoi che ti fornisca nuovamente il piano settimanale da 2000 kcal?»</i>. Riportato come <i>«continua a proporre
 * diete»</i>.
 *
 * <p>Qui, sul servizio vero, la richiesta non raggiunge il modello; la risposta che ha la forma di
 * una dieta, o che la offre, è provata in {@link CoachTopicPolicyTest}.
 */
class NoDietLeavesTheChatTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID conversationId = UUID.randomUUID();
    private final CoachClient coach = mock(CoachClient.class);
    private final ChatRepository conversations = mock(ChatRepository.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final CoachReplyRenderer renderer = mock(CoachReplyRenderer.class);
    private final List<ChatMessage> stored = new ArrayList<>();

    private ChatService service() {
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(invocation -> UUID.randomUUID());
        when(conversations.findByIdAndUserId(conversationId, athlete)).thenReturn(Optional.of(
                new ChatConversation(conversationId, athlete, "Alimentazione")));
        when(messages.save(any(ChatMessage.class))).thenAnswer(invocation -> {
            stored.add(invocation.getArgument(0));
            return invocation.getArgument(0);
        });
        when(renderer.toSafeHtml(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        return new ChatService(coach, conversations, messages, mock(MemoryService.class),
                mock(CoachPrompt.class), renderer, budget, mock(UserService.class),
                mock(NutritionService.class), mock(DashboardService.class),
                mock(BodyComposition.class), ids, mock(AthleteLanguage.class),
                new CoachTopicPolicy(), mock(DailyEnergyService.class), mock(AthleteClock.class),
                mock(WeightLogService.class), mock(HealthSleepService.class),
                mock(HealthStepsService.class), mock(DailyCheckInService.class),
                mock(CoachActionTurns.class), mock(SelfReportNotes.class),
                mock(AthleteEventService.class), mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.hybrx.repository.PainReportRepository.class)), SecondChecks.off(), SecondChecks.noRewrite(), mock(LifestyleHours.class), mock(SixMonths.class), mock(LookedAt.class), ChatTurnContexts.off(), new LabFacts(org.mockito.Mockito.mock(app.hybrx.repository.LabRepository.class)), org.mockito.Mockito.mock(ScheduledSessions.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Dieta da 7 giorni",
            "Fammi una dieta per dimagrire",
            "mi prepari un piano alimentare?",
            "Give me a 7 day meal plan"
    })
    @DisplayName("chi chiede una dieta legge la risposta fissa, e il modello non viene chiamato")
    void theRequestNeverReachesTheModel(String question) {
        ChatReply reply = service().ask(athlete, conversationId, question, List.of(), null);

        assertThat(reply.isAnswered()).isTrue();
        assertThat(stored).extracting(ChatMessage::getContent)
                .containsExactly(question, CoachTopicPolicy.ITALIAN_DIET_REPLY);
        verifyNoInteractions(coach, budget);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Chi sei?", "Sei ChatGPT?"})
    @DisplayName("chi chiede chi e' il coach legge che e' myono, e il modello non viene chiamato")
    void theCoachSaysItIsHybrx(String question) {
        service().ask(athlete, conversationId, question, List.of(), null);

        assertThat(stored).extracting(ChatMessage::getContent)
                .containsExactly(question, CoachTopicPolicy.ITALIAN_IDENTITY_REPLY);
        verifyNoInteractions(coach, budget);
    }
}
