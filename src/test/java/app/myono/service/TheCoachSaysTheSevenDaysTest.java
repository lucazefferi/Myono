package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;

import app.myono.dto.AthleteNow;
import app.myono.dto.GoalsForm;
import app.myono.dto.NutritionDay;
import app.myono.dto.WeightTrend;
import app.myono.model.ChatConversation;
import app.myono.model.ChatMessage;
import app.myono.model.SupportedLanguage;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;
import app.myono.util.IdGenerator;

/**
 * <b>«Posso caricare allenamenti solo fino a 7 giorni fa.» la legge l'atleta, comunque risponda il modello</b> (Luca,
 * 15/11: <i>«deve dire specificatamente "posso caricare allenamenti solo fino a 7 giorni fa"»</i>). Lo strumento che
 * rifiuta un giorno troppo vecchio mette la frase nella lista del turno ({@link CoachTools#SAY_KEY}); se la risposta del
 * modello non la contiene, la chat la aggiunge prima della domanda finale.
 *
 * <p>Il giro vero di {@link ChatService}, con un modello finto che fa quello che fa lo strumento - la frase nella lista
 * del turno - e poi risponde a parole sue.
 */
class TheCoachSaysTheSevenDaysTest {

    private static final String SEVEN_DAYS = "Posso caricare allenamenti solo fino a 7 giorni fa.";

    /** Il coach: rifiuta come lo strumento, e scrive la risposta data. */
    static final class RefusingCoach implements ChatModel {
        private final String answer;

        RefusingCoach(String answer) {
            this.answer = answer;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            if (prompt.getOptions() instanceof ToolCallingChatOptions options && options.getToolContext() != null) {
                CoachTools.mustSay(new ToolContext(options.getToolContext()), SEVEN_DAYS);
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
        }

        /** Le opzioni da cui il client parte: con quelle di uno strumento, come un modello vero, porta il contesto del turno. */
        @Override
        public ChatOptions getOptions() {
            return ToolCallingChatOptions.builder().build();
        }
    }

    @Test
    @DisplayName("la risposta del modello senza la frase dei sette giorni la riceve prima della domanda finale")
    void theSentenceIsAddedWhenTheModelLeftItOut() {
        assertThat(replyStoredFor("Non riesco a segnarlo così indietro. Vuoi che lo metta su ieri?"))
                .isEqualTo("Non riesco a segnarlo così indietro. " + SEVEN_DAYS + " Vuoi che lo metta su ieri?");
        assertThat(replyStoredFor("Mi spiace: " + SEVEN_DAYS))
                .as("detta dal modello, resta una volta").isEqualTo("Mi spiace: " + SEVEN_DAYS);
    }

    /** L'ultima risposta salvata nella conversazione, dopo un turno in cui il coach ha scritto quella risposta. */
    private static String replyStoredFor(String answer) {
        UUID athlete = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID();
        ChatClient client = ChatClient.builder(new RefusingCoach(answer)).build();

        CoachClient coach = mock(CoachClient.class);
        when(coach.get()).thenReturn(Optional.of(client));
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        ChatRepository conversations = mock(ChatRepository.class);
        when(conversations.findByIdAndUserId(conversationId, athlete)).thenReturn(
                Optional.of(new ChatConversation(conversationId, athlete, "Allenamenti")));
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
        LocalDate today = LocalDate.of(2026, 11, 15);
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
        when(prompt.systemPrompt(any())).thenReturn("You are Myono.\n");
        when(prompt.recentTraining(any(), any(), any(), any())).thenReturn("");
        CoachReplyRenderer renderer = mock(CoachReplyRenderer.class);
        when(renderer.toSafeHtml(any())).thenAnswer(call -> call.getArgument(0));

        new ChatService(coach, conversations, messages, mock(MemoryService.class), prompt,
                renderer, budget, users, nutrition,
                AnEmptyHome.dashboard(), mock(BodyComposition.class), ids,
                language, new CoachTopicPolicy(), mock(DailyEnergyService.class),
                clock, weights, mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(DailyCheckInService.class), mock(CoachActionTurns.class),
                mock(SelfReportNotes.class), mock(AthleteEventService.class),
                mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class),
                        mock(app.myono.repository.PainReportRepository.class)),
                SecondChecks.off(), SecondChecks.noRewrite(), mock(DaysOff.class), mock(SixMonths.class),
                mock(LookedAt.class), ChatTurnContexts.off(),
                new LabFacts(mock(app.myono.repository.LabRepository.class)), mock(ScheduledSessions.class))
                .ask(athlete, conversationId, "Segna la corsa di dieci giorni fa, 10 km in 50 minuti", List.of(), null);

        return stored.get(stored.size() - 1).getContent();
    }
}
