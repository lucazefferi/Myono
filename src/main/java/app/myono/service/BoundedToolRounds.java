package app.myono.service;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.tool.definition.ToolDefinition;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import app.myono.dto.ChatTurnContext;

/**
 * The tool-calling loop, with a ceiling per turn and the usage of every round kept.
 *
 * <p>Two things the framework's loop did not do (security audit of September 2026, M-8):
 *
 * <ul>
 *   <li><b>stop.</b> Spring AI 1.1 repeats the round trip for as long as the model asks for tools,
 *       and every round re-sends the whole context and the schema of every tool. The spec has
 *       always said "at most five tool invocations per turn"; nothing enforced it. Past the
 *       ceiling the tools answer with a note that the budget for this turn is spent and the model
 *       is asked to reply with what it has; a model that asks again after the note ends the turn
 *       with {@link RoundsSpent}, so a turn is at most {@code maxRounds + 2} completions;</li>
 *   <li><b>count.</b> Each round's response passes through here, and its usage is the turn's so
 *       far (Spring AI accumulates it). A turn that ends without a final response - cut by the
 *       ceiling, or by the provider failing mid-turn - is billed from the last one seen.</li>
 *   <li><b>and a ceiling on one round</b> ({@link #MOST_CALLS_PER_ROUND}): a round could ask for
 *       any number of tools at once, and every result travels into the next completion - forty in
 *       one round on the bench (scan S-006).</li>
 * </ul>
 *
 * <p>The turn is identified by {@link CoachTools#TURN_KEY} in the tool context, which
 * {@code ChatService} sets. A prompt without it - a one-shot call with no tools - is passed through
 * untouched. The per-turn state lives in a bounded cache with a short expiry: a turn that never
 * asks for its total is forgotten in minutes, so this cannot grow with the number of athletes.
 */
public class BoundedToolRounds implements ToolCallingManager {

    private static final Logger log = LoggerFactory.getLogger(BoundedToolRounds.class);

    /**
     * What the rounds of one turn have cost so far: the latest round's usage, which already includes
     * the rounds before it. Read when a turn ends without a final response.
     *
     * <p>{@code cachedTokens} is the first round's, and null until a round says it: the later rounds
     * reach here already added up by Spring AI, which drops it ({@link AiBudgetGuard#cachedTokensOf}).
     */
    public record Spent(int rounds, int promptTokens, int completionTokens, Integer cachedTokens) {
        static final Spent NOTHING = new Spent(0, 0, 0, null);

        /**
         * I token in cache del turno intero, stimati (27/11): quelli che il primo giro dice, più l'entrata dei giri prima
         * dell'ultimo, che ogni giro dopo rimanda uguale in testa (la conversazione più la chiamata e la risposta dello
         * strumento) e che il fornitore ha in cache da pochi secondi. È {@link #promptTokens}, l'entrata sommata fino
         * all'ultimo giro con gli strumenti: l'ultimo giro, la risposta, non arriva qui. Senza, i giri dopo il primo si
         * pagavano e si contavano pieni (Ivan, tester, fermato dal freno giornaliero con 0,04 € spesi). Null quando il
         * primo giro non lo dice, come prima; il tetto all'entrata del turno lo mette {@code AiBudgetGuard.recordSpend}.
         */
        public Integer cachedForTheTurn() {
            if (cachedTokens == null) {
                return null;
            }
            return rounds == 0 ? cachedTokens : cachedTokens + promptTokens;
        }
    }

    /**
     * Tools one round may run. The most a real question needs at once is three or four - the week,
     * the plan, the notes - and six leaves room; past it none runs, each is answered with the reason,
     * and the model asks again for fewer.
     */
    static final int MOST_CALLS_PER_ROUND = 6;

    /**
     * Il numero di giri più alto che {@code app.ai.max-tool-rounds} può dire: la stima di un turno della chat in volo
     * ({@code AiBudgetGuard.TOOL_TURN_COMPLETIONS}, questi giri più due) lo conta, e con un numero più alto l'applicazione
     * non parte ({@code AiConfig.toolCallingManager}). Più basso va bene: la stima resta sopra il vero.
     */
    public static final int MOST_ROUNDS = 5;

    private final ToolCallingManager delegate;
    private final int maxRounds;
    private final Cache<UUID, Spent> turns = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofMinutes(10))
            .build();
    /**
     * The tools each turn called, for the context shown above its reply (04/10, {@link ChatTurnContexts}).
     * Each entry is up to thirty results of three thousand characters, so the ceiling is the number of
     * turns that can be running at once (twenty calls in the whole process), not ten thousand; a turn
     * collects its own at the end ({@link #toolsUsedBy}), and one that died leaves with the expiry.
     */
    private final Cache<UUID, List<ChatTurnContext.ToolUse>> uses = Caffeine.newBuilder()
            .maximumSize(200)
            .expireAfterWrite(Duration.ofMinutes(10))
            .build();

    public BoundedToolRounds(ToolCallingManager delegate, int maxRounds) {
        this.delegate = delegate;
        this.maxRounds = maxRounds;
    }

    @Override
    public List<ToolDefinition> resolveToolDefinitions(ToolCallingChatOptions options) {
        return delegate.resolveToolDefinitions(options);
    }

    @Override
    public ToolExecutionResult executeToolCalls(Prompt prompt, ChatResponse response) {
        UUID turnId = turnOf(prompt);
        if (turnId == null) {
            return delegate.executeToolCalls(prompt, response);
        }
        Spent before = turns.asMap().getOrDefault(turnId, Spent.NOTHING);
        Usage usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
        // The latest usage, not a sum: Spring AI 1.1 already accumulates it across the rounds of a
        // turn, and adding each round's figure again wrote 2.4 times the real cost for three rounds
        // and dozens of times for sixty (scan S-052).
        Spent now = new Spent(before.rounds() + 1,
                usage == null ? before.promptTokens() : usage.getPromptTokens(),
                usage == null ? before.completionTokens() : usage.getCompletionTokens(),
                before.cachedTokens() != null ? before.cachedTokens() : AiBudgetGuard.cachedTokensOf(usage));
        turns.put(turnId, now);

        if (now.rounds() > maxRounds + 1) {
            // The model was told the budget is spent and asked for a tool anyway. Handing it the
            // same note again is what used to go on for as long as the context window allowed:
            // Spring AI repeats the round trip while the model asks, and the note is not a stop.
            // An exception is: it leaves the framework's loop, and ChatService ends the turn.
            log.warn("Tool rounds for turn {} kept going past the note; ending the turn", turnId);
            throw new RoundsSpent();
        }
        if (now.rounds() > maxRounds) {
            log.info("Tool rounds for turn {} exceeded {}; asking the coach to answer", turnId, maxRounds);
            return remembered(turnId, response, answeredWith(prompt, response,
                    "Tool budget for this turn is spent. Answer with what you already have."));
        }
        int asked = ModelReply.output(response).getToolCalls().size();
        if (asked > MOST_CALLS_PER_ROUND) {
            log.info("Turn {} asked for {} tools in one round; none run", turnId, asked);
            return remembered(turnId, response, answeredWith(prompt, response, "Not run: ask for at most "
                    + MOST_CALLS_PER_ROUND + " tools at once, only the ones this answer needs."));
        }
        return remembered(turnId, response, withoutMedicineNames(delegate.executeToolCalls(prompt, response)));
    }

    /**
     * Writes down what this round asked and what it got back - the answer the model read, medicines
     * unnamed, cut to {@link ChatTurnContexts#RESULT_KEPT} - for the context above the reply. A refused
     * round is written too, with the reason it was refused: that is what the model read.
     */
    private ToolExecutionResult remembered(UUID turnId, ChatResponse response, ToolExecutionResult result) {
        Map<String, String> answers = new HashMap<>();
        List<Message> history = result.conversationHistory();
        if (!history.isEmpty() && history.get(history.size() - 1) instanceof ToolResponseMessage replies) {
            replies.getResponses().forEach(reply -> answers.put(reply.id(), reply.responseData()));
        }
        List<ChatTurnContext.ToolUse> turn = uses.get(turnId, id -> new java.util.ArrayList<>());
        for (AssistantMessage.ToolCall call : ModelReply.output(response).getToolCalls()) {
            if (turn.size() >= ChatTurnContexts.MOST_TOOLS) {
                break;
            }
            turn.add(new ChatTurnContext.ToolUse(call.name(),
                    ChatTurnContexts.cut(call.arguments(), ChatTurnContexts.ARGUMENTS_KEPT),
                    ChatTurnContexts.cut(answers.get(call.id()), ChatTurnContexts.RESULT_KEPT)));
        }
        return result;
    }

    /** The tools a turn called, in order, and forgets them; none for a turn that called none. */
    public List<ChatTurnContext.ToolUse> toolsUsedBy(UUID turnId) {
        List<ChatTurnContext.ToolUse> turn = uses.getIfPresent(turnId);
        uses.invalidate(turnId);
        return turn == null ? List.of() : List.copyOf(turn);
    }

    /**
     * What the tools found, with the athlete's medicines unnamed: the rule every call applies to the
     * athlete's words ({@link UnnamedMedicines}), for the words a tool brings back - a note from the
     * search, the note on an exercise, the nutritionist's plan (scan S-104). Every tool answer in the
     * conversation, not only this round's: unnaming twice changes nothing.
     */
    private static ToolExecutionResult withoutMedicineNames(ToolExecutionResult result) {
        List<Message> history = result.conversationHistory().stream()
                .map(message -> message instanceof ToolResponseMessage tools ? unnamed(tools) : message)
                .toList();
        return ToolExecutionResult.builder()
                .conversationHistory(history)
                .returnDirect(result.returnDirect())
                .build();
    }

    private static ToolResponseMessage unnamed(ToolResponseMessage tools) {
        return ToolResponseMessage.builder()
                .responses(tools.getResponses().stream()
                        .map(reply -> new ToolResponseMessage.ToolResponse(reply.id(), reply.name(),
                                CoachTopicPolicy.withoutMedicineNames(reply.responseData())))
                        .toList())
                .metadata(tools.getMetadata())
                .build();
    }

    /**
     * The turn asked for tools after being told it could not have any more.
     *
     * <p>Scan S-050: the note alone did not end anything. With a fake model that always asks for a
     * tool, one turn made sixty completions and wrote one row of the ledger; the real bound was the
     * context window, around two thousand rounds. What the rounds cost stays readable through
     * {@link #spentBy}, so the turn that is cut short is still billed in full.
     */
    public static final class RoundsSpent extends RuntimeException {
        RoundsSpent() {
            super("tool rounds spent", null, false, false);
        }
    }

    /** What the rounds of a turn cost so far; nothing for a turn that made no tool calls. */
    public Spent spentBy(UUID turnId) {
        Spent spent = turns.getIfPresent(turnId);
        turns.invalidate(turnId);
        return spent == null ? Spent.NOTHING : spent;
    }

    private static UUID turnOf(Prompt prompt) {
        if (!(prompt.getOptions() instanceof ToolCallingChatOptions options)) {
            return null;
        }
        java.util.Map<String, Object> context = options.getToolContext();
        if (context == null) {
            return null;
        }
        Object turn = context.get(CoachTools.TURN_KEY);
        return turn instanceof UUID id ? id : null;
    }

    /**
     * Answers every requested tool with the same sentence and hands the conversation back, so the
     * model's next round is an answer - or a smaller request - rather than the same one.
     */
    private static ToolExecutionResult answeredWith(Prompt prompt, ChatResponse response, String sentence) {
        AssistantMessage request = ModelReply.output(response);
        List<ToolResponseMessage.ToolResponse> replies = request.getToolCalls().stream()
                .map(call -> new ToolResponseMessage.ToolResponse(call.id(), call.name(), sentence))
                .toList();
        List<Message> history = new java.util.ArrayList<>(prompt.getInstructions());
        history.add(request);
        history.add(ToolResponseMessage.builder().responses(replies).build());
        return ToolExecutionResult.builder().conversationHistory(history).build();
    }
}
