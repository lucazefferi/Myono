package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;

import app.hybrx.dto.ChatTurnContext;

/**
 * <b>Un turno ricorda gli strumenti che ha chiamato</b>, per il contesto sopra la risposta (04/10,
 * {@link ChatTurnContexts}): il nome, quello che il modello ha chiesto, e quello che ha letto - con i farmaci
 * senza nome, tagliato. Anche un giro rifiutato, con il perché: è quello che il modello ha letto. E il turno
 * se li porta via alla fine: la cache non tiene niente di nessuno.
 */
class ATurnRemembersItsToolsTest {

    private final ToolCallingManager delegate = mock(ToolCallingManager.class);
    private final BoundedToolRounds rounds = new BoundedToolRounds(delegate, 5);

    private static Prompt promptFor(UUID turn) {
        return new Prompt(List.of(new UserMessage("come sto andando?")),
                ToolCallingChatOptions.builder().toolContext(Map.of(CoachTools.TURN_KEY, turn)).build());
    }

    private static ChatResponse asking(String... names) {
        List<AssistantMessage.ToolCall> calls = new java.util.ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            calls.add(new AssistantMessage.ToolCall("call-" + i, "function", names[i], "{\"limit\":5}"));
        }
        return new ChatResponse(List.of(new Generation(AssistantMessage.builder().content("").toolCalls(calls).build())),
                ChatResponseMetadata.builder().usage(new DefaultUsage(100, 10)).build());
    }

    private static ToolExecutionResult answered(String... results) {
        List<ToolResponseMessage.ToolResponse> replies = new java.util.ArrayList<>();
        for (int i = 0; i < results.length; i++) {
            replies.add(new ToolResponseMessage.ToolResponse("call-" + i, "tool", results[i]));
        }
        List<Message> history = List.of(new UserMessage("come sto andando?"),
                ToolResponseMessage.builder().responses(replies).build());
        return ToolExecutionResult.builder().conversationHistory(history).build();
    }

    @Test
    @DisplayName("nome, parametri e risultato di ogni strumento, nell'ordine; il risultato tagliato")
    void everyToolInOrder() {
        UUID turn = UUID.randomUUID();
        when(delegate.executeToolCalls(any(), any())).thenReturn(
                answered("{\"workouts\":[]}", "y".repeat(ChatTurnContexts.RESULT_KEPT + 10)));

        rounds.executeToolCalls(promptFor(turn), asking("getRecentWorkouts", "getWorkoutsBetween"));

        List<ChatTurnContext.ToolUse> used = rounds.toolsUsedBy(turn);
        assertThat(used).extracting(ChatTurnContext.ToolUse::name)
                .containsExactly("getRecentWorkouts", "getWorkoutsBetween");
        assertThat(used.get(0).arguments()).isEqualTo("{\"limit\":5}");
        assertThat(used.get(0).result()).isEqualTo("{\"workouts\":[]}");
        assertThat(used.get(1).result()).endsWith("[10 more characters]");
        assertThat(rounds.toolsUsedBy(turn)).as("il turno se li è portati via").isEmpty();
    }

    @Test
    @DisplayName("un giro rifiutato si ricorda con il perché")
    void aRefusedRoundIsRemembered() {
        UUID turn = UUID.randomUUID();
        String[] seven = {"a", "b", "c", "d", "e", "f", "g"};

        rounds.executeToolCalls(promptFor(turn), asking(seven));

        List<ChatTurnContext.ToolUse> used = rounds.toolsUsedBy(turn);
        assertThat(used).hasSize(7);
        assertThat(used.get(0).result()).startsWith("Not run: ask for at most");
    }
}
