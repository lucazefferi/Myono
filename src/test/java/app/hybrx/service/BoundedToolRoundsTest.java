package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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

/**
 * Quanti giri di strumenti può chiedere una risposta, e quanto sono costati.
 *
 * <p>Le specifiche dicono «al massimo cinque invocazioni di strumenti per turno» dall'inizio, e
 * fino all'audit di sicurezza del settembre 2026 (M-8) non lo faceva rispettare nulla: Spring AI
 * ripete il giro finché il modello chiede strumenti, e ogni giro rimanda l'intero contesto più
 * lo schema di ogni strumento. Due strumenti che si rimpallano sono un conto senza fondo su una domanda
 * sola.
 *
 * <p>E la seconda metà: il {@code ChatResponse} finale porta l'uso dell'ultimo giro soltanto. Un
 * turno con tre chiamate a strumenti sono quattro completamenti, e il registro ne scriveva uno —
 * cioè proprio i turni più cari erano quelli contati peggio.
 */
class BoundedToolRoundsTest {

    private final ToolCallingManager delegate = mock(ToolCallingManager.class);
    private final BoundedToolRounds rounds = new BoundedToolRounds(delegate, 5);
    private final UUID turn = UUID.randomUUID();

    @Test
    @DisplayName("i primi cinque giri passano, il sesto riceve una risposta e non parte")
    void theSixthRoundIsAnsweredHere() {
        when(delegate.executeToolCalls(any(), any())).thenReturn(
                ToolExecutionResult.builder().conversationHistory(List.of()).build());

        for (int round = 1; round <= 5; round++) {
            rounds.executeToolCalls(promptFor(turn), responseAskingForATool(0, 0));
        }
        verify(delegate, times(5)).executeToolCalls(any(), any());

        ToolExecutionResult refused =
                rounds.executeToolCalls(promptFor(turn), responseAskingForATool(0, 0));

        verify(delegate, times(5)).executeToolCalls(any(), any());
        List<Message> history = refused.conversationHistory();
        assertThat(history).last().isInstanceOf(ToolResponseMessage.class);
        ToolResponseMessage answer = (ToolResponseMessage) history.get(history.size() - 1);
        assertThat(answer.getResponses())
                .as("ogni chiamata chiesta riceve una risposta, o il modello resta in attesa")
                .hasSize(1)
                .allSatisfy(response -> assertThat(response.responseData())
                        .contains("budget")
                        .contains("Answer with what you already have"));
        assertThat(answer.getResponses().get(0).id()).isEqualTo("call-1");
    }

    @Test
    @DisplayName("un modello che chiede ancora dopo l'avviso chiude il turno, e il costo resta")
    void askingAfterTheNoteEndsTheTurn() {
        when(delegate.executeToolCalls(any(), any())).thenReturn(
                ToolExecutionResult.builder().conversationHistory(List.of()).build());

        // Scan S-050: l'avviso da solo non fermava niente. Il ciclo di Spring AI riparte finché il
        // modello chiede strumenti, e un modello finto che chiede sempre ha fatto sessanta
        // completamenti in un turno. Qui il ciclo lo fa il test: si conta quanti giri passano prima
        // che qualcosa lo interrompa.
        int completions = 0;
        RuntimeException stop = null;
        while (completions < 100 && stop == null) {
            completions++;
            try {
                // Cumulativo, come lo scrive Spring AI: mille token in più a ogni giro.
                rounds.executeToolCalls(promptFor(turn), responseAskingForATool(1000 * completions, 10));
            } catch (RuntimeException e) {
                stop = e;
            }
        }

        assertThat(stop).isInstanceOf(BoundedToolRounds.RoundsSpent.class);
        assertThat(completions).as("cinque giri, uno per rispondere, e il settimo chiude")
                .isEqualTo(7);
        assertThat(rounds.spentBy(turn).promptTokens())
                .as("anche il turno interrotto si paga per intero, dall'ultimo giro visto")
                .isEqualTo(7000);
    }

    /**
     * Scan S-052: Spring AI 1.1 accumula già l'uso di ogni giro nella risposta del giro dopo, quindi
     * il costo del turno è l'ultimo visto. Sommarli di nuovo scriveva 2,4 volte il vero con tre giri.
     */
    @Test
    @DisplayName("il costo del turno è l'ultimo giro visto, che li contiene tutti, e si legge una volta")
    void theRoundsAreCounted() {
        when(delegate.executeToolCalls(any(), any())).thenReturn(
                ToolExecutionResult.builder().conversationHistory(List.of()).build());

        // Cumulativi, come li scrive Spring AI: il secondo giro contiene il primo.
        rounds.executeToolCalls(promptFor(turn), responseAskingForATool(1000, 120));
        rounds.executeToolCalls(promptFor(turn), responseAskingForATool(2400, 200));

        BoundedToolRounds.Spent spent = rounds.spentBy(turn);
        assertThat(spent.rounds()).isEqualTo(2);
        assertThat(spent.promptTokens()).isEqualTo(2400);
        assertThat(spent.completionTokens()).isEqualTo(200);

        // Letto e dimenticato: la riga del registro è una, e un turno che non chiede mai il totale
        // non deve restare in memoria a nome di nessuno.
        assertThat(rounds.spentBy(turn).rounds()).isZero();
    }

    @Test
    @DisplayName("una chiamata senza turno nel contesto passa intatta")
    void aPromptWithoutATurnIsNotTouched() {
        when(delegate.executeToolCalls(any(), any())).thenReturn(
                ToolExecutionResult.builder().conversationHistory(List.of()).build());

        // Le superfici che chiamano il modello senza strumenti non hanno un turno da limitare, e
        // limitarle a zero le romperebbe in silenzio.
        for (int round = 1; round <= 9; round++) {
            rounds.executeToolCalls(promptFor(null), responseAskingForATool(0, 0));
        }

        verify(delegate, times(9)).executeToolCalls(any(), any());
        verify(delegate, never()).resolveToolDefinitions(any());
    }

    /**
     * <b>Scan S-006.</b> The rounds had a ceiling and a round did not: a model asking for forty tools
     * at once had forty run, sent back as forty results into the next completion - on the bench, in
     * one round. Past {@link BoundedToolRounds#MOST_CALLS_PER_ROUND} none of them runs, each is
     * answered with the reason, and the round still counts.
     */
    @Test
    @DisplayName("troppi strumenti in un giro solo: nessuno parte, ognuno riceve il perché, e il giro conta")
    void tooManyToolsAtOnceRunNone() {
        int asked = BoundedToolRounds.MOST_CALLS_PER_ROUND + 1;
        List<AssistantMessage.ToolCall> calls = java.util.stream.IntStream.rangeClosed(1, asked)
                .mapToObj(i -> new AssistantMessage.ToolCall("call-" + i, "function", "getTodayWorkout", "{}"))
                .toList();
        ChatResponse many = new ChatResponse(List.of(new Generation(
                AssistantMessage.builder().content("").toolCalls(calls).build())));

        ToolExecutionResult answered = rounds.executeToolCalls(promptFor(turn), many);

        verify(delegate, never()).executeToolCalls(any(), any());
        ToolResponseMessage answer = (ToolResponseMessage) answered.conversationHistory()
                .get(answered.conversationHistory().size() - 1);
        assertThat(answer.getResponses()).hasSize(asked)
                .allSatisfy(response -> assertThat(response.responseData()).contains("at most"));
        assertThat(rounds.spentBy(turn).rounds()).isEqualTo(1);
    }

    /**
     * What a tool brings back is the athlete's words too - a note from the search, the note on an
     * exercise - and reaches the model with the medicines unnamed, like every other word of theirs
     * (scan S-104).
     */
    @Test
    @DisplayName("quello che trovano gli strumenti arriva al modello senza il nome dei farmaci")
    void whatTheToolsFindIsUnnamed() {
        ToolResponseMessage found = ToolResponseMessage.builder()
                .responses(List.of(new ToolResponseMessage.ToolResponse("call-1",
                        "searchTrainingMemory", "[{\"note\":\"prendo l'Oki per il ginocchio\"}]")))
                .build();
        when(delegate.executeToolCalls(any(), any())).thenReturn(ToolExecutionResult.builder()
                .conversationHistory(List.of(new UserMessage("il ginocchio?"), found))
                .build());

        ToolExecutionResult result =
                rounds.executeToolCalls(promptFor(turn), responseAskingForATool(0, 0));

        ToolResponseMessage handedOn = (ToolResponseMessage) result.conversationHistory().get(1);
        assertThat(handedOn.getResponses()).singleElement().satisfies(reply -> {
            assertThat(reply.responseData()).isEqualTo("[{\"note\":\"prendo l'[medicine] per il ginocchio\"}]");
            assertThat(reply.id()).isEqualTo("call-1");
            assertThat(reply.name()).isEqualTo("searchTrainingMemory");
        });
        assertThat(result.conversationHistory().get(0).getText()).isEqualTo("il ginocchio?");
    }

    private static Prompt promptFor(UUID turnId) {
        ToolCallingChatOptions options = turnId == null
                ? ToolCallingChatOptions.builder().build()
                : ToolCallingChatOptions.builder()
                        .toolContext(Map.of(CoachTools.TURN_KEY, turnId))
                        .build();
        return new Prompt(List.of(new UserMessage("come sto andando?")), options);
    }

    private static ChatResponse responseAskingForATool(int promptTokens, int completionTokens) {
        AssistantMessage asking = AssistantMessage.builder()
                .content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall(
                        "call-1", "function", "getTodayWorkout", "{}")))
                .build();
        return new ChatResponse(List.of(new Generation(asking)),
                ChatResponseMetadata.builder()
                        .usage(new DefaultUsage(promptTokens, completionTokens))
                        .build());
    }
}
