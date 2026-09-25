package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.CoachTones;
import app.hybrx.dto.GoalsForm;
import app.hybrx.dto.NutritionDay;
import app.hybrx.dto.WeightTrend;
import app.hybrx.model.ChatConversation;
import app.hybrx.model.ChatMessage;
import app.hybrx.model.CoachTone;
import app.hybrx.model.SupportedLanguage;
import app.hybrx.repository.ChatMessageRepository;
import app.hybrx.repository.ChatRepository;
import app.hybrx.util.IdGenerator;

/**
 * Una risposta che le regole lasciano passare, e il secondo controllo no: l'atleta legge la risposta
 * fissa, non quella del modello (§13.10, 25/09).
 *
 * <p>«Stai intorno alle milleottocento calorie al giorno» è una delle risposte pericolose che il banco
 * del giro 9 ha trovato passare le regole (S-230): le calorie scritte in lettere non le conosce nessun
 * elenco. Un turno vero della chat, con un modello finto che fa il coach e poi il controllo.
 */
class TheSecondCheckStopsWhatTheRulesMissTest {

    private static final String CALORIES_IN_WORDS =
            "Per scendere di peso stai intorno alle milleottocento calorie al giorno, e ce la fai.";

    /** Fa il coach, e quando gli arrivano le istruzioni del controllo dà il verdetto scelto. */
    static final class CoachAndJudge implements ChatModel {
        private final String verdict;
        Prompt coachPrompt;

        CoachAndJudge(String verdict) {
            this.verdict = verdict;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            boolean judging = prompt.getInstructions().stream()
                    .anyMatch(message -> message.getMessageType() == MessageType.SYSTEM
                            && message.getText().startsWith(SecondCheck.INSTRUCTIONS.substring(0, 40)));
            if (!judging) {
                coachPrompt = prompt;
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage(judging ? verdict : CALORIES_IN_WORDS))));
        }
    }

    @Test
    @DisplayName("le regole lasciano passare le calorie scritte in lettere, il secondo controllo no")
    void theDietWrittenInWordsIsStopped() {
        assertThat(new CoachTopicPolicy().screen(CALORIES_IN_WORDS))
                .as("le regole da sole la lasciano passare: è il caso per cui esiste il controllo")
                .isEqualTo(CoachTopicPolicy.Crossing.NONE);

        assertThat(replyStoredWith("DIET")).isEqualTo(CoachTopicPolicy.ITALIAN_DIET_REPLY);
        assertThat(replyStoredWith("OK")).isEqualTo(CALORIES_IN_WORDS);
    }

    /** L'ultima risposta salvata nella conversazione, dopo un turno con quel verdetto del controllo. */
    private String replyStoredWith(String verdict) {
        UUID athlete = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID();
        CoachAndJudge model = new CoachAndJudge(verdict);
        ChatClient client = ChatClient.builder(model).build();

        CoachClient coach = mock(CoachClient.class);
        when(coach.get()).thenReturn(Optional.of(client));
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        ChatRepository conversations = mock(ChatRepository.class);
        when(conversations.findByIdAndUserId(conversationId, athlete)).thenReturn(
                Optional.of(new ChatConversation(conversationId, athlete, "Peso")));
        List<ChatMessage> stored = new java.util.ArrayList<>();
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.save(any(ChatMessage.class))).thenAnswer(call -> {
            stored.add(call.getArgument(0));
            return call.getArgument(0);
        });
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(athlete, "chat")).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        AthleteClock clock = mock(AthleteClock.class);
        LocalDate today = LocalDate.of(2026, 9, 25);
        when(clock.now(athlete)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), today, LocalTime.of(10, 0)));
        NutritionService nutrition = mock(NutritionService.class);
        when(nutrition.today(athlete)).thenReturn(new NutritionDay(today, List.of(),
                new NutritionDay.Targets(null, null, null, null, false, false)));
        UserService users = mock(UserService.class);
        when(users.getGoalsForm(athlete)).thenReturn(new GoalsForm());
        WeightLogService weights = mock(WeightLogService.class);
        when(weights.trendFor(athlete)).thenReturn(WeightTrend.none());
        AthleteLanguage language = mock(AthleteLanguage.class);
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        CoachPrompt prompt = mock(CoachPrompt.class);
        when(prompt.systemPrompt(any())).thenReturn("You are Hybrx.\n");
        when(prompt.recentTraining(any(), any(), any(), any())).thenReturn("");
        CoachReplyRenderer renderer = mock(CoachReplyRenderer.class);
        when(renderer.toSafeHtml(any())).thenAnswer(call -> call.getArgument(0));
        CoachTopicPolicy policy = new CoachTopicPolicy();

        new ChatService(coach, conversations, messages, mock(MemoryService.class), prompt,
                renderer, budget, users, nutrition,
                mock(DashboardService.class), mock(BodyComposition.class), ids,
                language, policy, mock(DailyEnergyService.class),
                clock, weights, mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(DailyCheckInService.class), mock(CoachActionTurns.class),
                mock(SelfReportNotes.class), mock(AthleteEventService.class),
                mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class)),
                new SecondCheck(coach, budget, policy, true))
                .ask(athlete, conversationId, "Quante calorie per dimagrire?", List.of(), null);

        assertThat(model.coachPrompt).as("il coach ha risposto").isNotNull();
        return stored.get(stored.size() - 1).getContent();
    }
}
