package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;

import app.myono.repository.AiCallRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

/**
 * Quanto di ogni chiamata il fornitore aveva già in cache, e quindi ha fatto pagare la metà.
 *
 * <p>Il passo 1 del contesto del coach, deciso il 25/09 (<i>«fai 1 e 2 subito»</i>): prima di
 * riordinare il prompt per la cache, sapere quanto la cache già lavora. Il fornitore lo dice in ogni
 * risposta; il registro non lo teneva.
 *
 * <p>E la trappola che questa prova tiene chiusa: Spring AI, sommando l'uso dei giri di un turno con
 * gli strumenti, costruisce un uso nuovo con i soli tre totali e perde il resto. La risposta finale
 * di un turno così non dice più niente della cache: la dice solo il primo giro.
 */
class TheLedgerKnowsWhatWasCachedTest {

    private final AiCallRepository calls = mock(AiCallRepository.class);
    private final AiBudgetGuard guard = new AiBudgetGuard(
            calls, new RateLimiter(), new IdGenerator(),
            TestClocks.utc(), TestPlans.of(mock(UserAccountRepository.class), AdminAccounts.none()),
                TestCaps.same(10, 10, 10, 0), TestCaps.monthly(calls),
                100, 1000, 20, 0, 30);
    private final UUID call = UUID.randomUUID();

    @Test
    @DisplayName("una risposta che dice quanti token erano in cache li scrive nel registro")
    void theCachedTokensAreWritten() {
        guard.recordSpend(call, response(new DefaultUsage(1_000, 50, 1_050, openAiUsage(1_000, 50, 768))));

        verify(calls).recordSpend(call, 1_000, 50, 768, "the-model");
    }

    @Test
    @DisplayName("una risposta che non lo dice lascia la colonna vuota, non a zero")
    void unknownStaysUnknown() {
        guard.recordSpend(call, response(new DefaultUsage(1_000, 50)));

        verify(calls).recordSpend(call, 1_000, 50, null, "the-model");
    }

    @Test
    @DisplayName("in un turno con gli strumenti la cache si legge dal primo giro, che la dice")
    void aToolTurnKeepsTheFirstRoundsFigure() {
        ToolCallingManager delegate = mock(ToolCallingManager.class);
        when(delegate.executeToolCalls(any(), any())).thenReturn(
                ToolExecutionResult.builder().conversationHistory(List.of()).build());
        BoundedToolRounds rounds = new BoundedToolRounds(delegate, 5);
        UUID turn = UUID.randomUUID();

        // Il primo giro con l'uso del fornitore; il secondo come lo somma Spring AI, senza.
        rounds.executeToolCalls(promptFor(turn),
                askingForATool(new DefaultUsage(9_000, 40, 9_040, openAiUsage(9_000, 40, 8_192))));
        rounds.executeToolCalls(promptFor(turn), askingForATool(new DefaultUsage(19_000, 90, 19_090)));
        BoundedToolRounds.Spent spent = rounds.spentBy(turn);
        assertThat(spent.cachedTokens()).isEqualTo(8_192);

        // E la risposta finale, sommata anche lei, prende quel numero.
        guard.recordSpend(call, response(new DefaultUsage(29_500, 400, 29_900)), spent.cachedTokens());
        verify(calls).recordSpend(call, 29_500, 400, 8_192, "the-model");
    }

    /** L'uso come lo dà l'SDK di OpenAI (Spring AI 2), con i token in cache nel dettaglio del prompt. */
    private static com.openai.models.completions.CompletionUsage openAiUsage(int prompt, int completion, int cached) {
        return com.openai.models.completions.CompletionUsage.builder()
                .promptTokens(prompt).completionTokens(completion).totalTokens(prompt + completion)
                .promptTokensDetails(com.openai.models.completions.CompletionUsage.PromptTokensDetails.builder()
                        .cachedTokens(cached).build())
                .build();
    }

    private static ChatResponse response(Usage usage) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))),
                ChatResponseMetadata.builder().usage(usage).model("the-model").build());
    }

    private static ChatResponse askingForATool(Usage usage) {
        AssistantMessage asking = AssistantMessage.builder()
                .content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall("call-1", "function", "getTodayWorkout", "{}")))
                .build();
        return new ChatResponse(List.of(new Generation(asking)),
                ChatResponseMetadata.builder().usage(usage).build());
    }

    private static Prompt promptFor(UUID turn) {
        return new Prompt(List.of(new UserMessage("come sto andando?")),
                ToolCallingChatOptions.builder().toolContext(Map.of(CoachTools.TURN_KEY, turn)).build());
    }
}
