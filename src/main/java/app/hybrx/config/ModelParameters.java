package app.hybrx.config;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.ModelOptionsUtils;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;

/**
 * I parametri di ogni chiamata al modello, scritti come li accetta il modello configurato.
 *
 * <p><b>Perché esiste.</b> Il 05/10 il modello passa da {@code gpt-4.1-mini} a {@code gpt-6-luna} (Luca:
 * <i>«prestazioni nettamente migliori a un costo nettamente inferiore»</i>). I modelli dalla famiglia gpt-5 in
 * poi ragionano prima di rispondere, e su Chat Completions - l'unica strada di Spring AI 1.1.8 - chiedono
 * altro: il tetto della risposta è {@code max_completion_tokens}, non {@code max_tokens}; il ragionamento ha
 * un livello, che su {@code gpt-6-luna} è {@code medium} se non lo si dice; e a {@code medium} rifiutano la
 * {@code temperature} e gli strumenti della chat. Con la sola variabile ogni chiamata sarebbe fallita
 * (DECISIONI 2026-10-04 (16)).
 *
 * <p><b>Cosa fa.</b> Per un modello nuovo ogni chiamata dichiara il ragionamento {@code none}: è il livello
 * a cui la chat tiene i suoi strumenti e ogni superficie la sua temperatura. Il tetto che il chiamante scrive
 * con {@code maxTokens} esce come {@code max_completion_tokens}, con lo stesso numero. Per
 * {@code gpt-4.1-mini} e {@code gpt-4o-mini} il modello esce da qui com'era, e tornare indietro resta un
 * cambio di {@code APP_AI_CHAT_MODEL}. Accendere il ragionamento è una voce di {@code docs/lavoro/DA-FARE.md}
 * (§34): la chat ha bisogno di un'altra strada, la Responses API.
 *
 * <p><b>Perché in due punti.</b> Spring AI unisce i parametri della chiamata a quelli di default del modello
 * ({@code application.properties}: {@code max_tokens} 700 e la temperatura 0,3), e un parametro nullo nella
 * chiamata vuol dire «usa il default»: un parametro di default non si toglie chiamata per chiamata. Quindi i
 * default si riscrivono una volta, sul modello ({@link #fitted}), e i parametri di ogni chiamata qui
 * ({@link #call}).
 */
final class ModelParameters implements ChatModel {

    /** Il livello del ragionamento: nessuno, perché la chat ha gli strumenti (DA-FARE §34). */
    static final String REASONING = "none";

    private final ChatModel model;

    private ModelParameters(ChatModel model) {
        this.model = model;
    }

    /**
     * Il modello con i parametri che accetta: lo stesso oggetto per un modello della famiglia di prima, o per
     * uno che non è di OpenAI.
     */
    static ChatModel fitted(ChatModel model) {
        if (!(model instanceof OpenAiChatModel openAi) || !reasons(openAi.getDefaultOptions().getModel())) {
            return model;
        }
        OpenAiChatOptions defaults = (OpenAiChatOptions) openAi.getDefaultOptions();
        return new ModelParameters(openAi.mutate().defaultOptions(fit(defaults)).build());
    }

    /**
     * Se il modello è della famiglia che ragiona: tutto quello che non è gpt-4 o gpt-3.5. Al contrario, e non
     * con l'elenco dei nuovi, perché il modello di domani sarà nuovo: gpt-5, gpt-6 e la serie o lo sono già.
     */
    static boolean reasons(String model) {
        return model != null && !model.startsWith("gpt-4") && !model.startsWith("gpt-3.5");
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        return model.call(new Prompt(prompt.getInstructions(), fit(prompt.getOptions())));
    }

    @Override
    public ChatOptions getDefaultOptions() {
        return model.getDefaultOptions();
    }

    /**
     * I parametri scritti per un modello nuovo, su una copia: quelli del chiamante non si toccano. Gli
     * strumenti della chat passano dalla stessa copia che fa {@code OpenAiChatModel}.
     */
    static OpenAiChatOptions fit(ChatOptions options) {
        if (options == null) {
            return null;
        }
        OpenAiChatOptions fitted = options instanceof OpenAiChatOptions openAi ? openAi.copy()
                : options instanceof ToolCallingChatOptions tools
                        ? ModelOptionsUtils.copyToTarget(tools, ToolCallingChatOptions.class, OpenAiChatOptions.class)
                        : ModelOptionsUtils.copyToTarget(options, ChatOptions.class, OpenAiChatOptions.class);
        if (fitted.getMaxTokens() != null) {
            fitted.setMaxCompletionTokens(fitted.getMaxTokens());
            fitted.setMaxTokens(null);
        }
        fitted.setReasoningEffort(REASONING);
        return fitted;
    }
}
