package app.myono.config;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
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
 * <p><b>Cosa fa.</b> Per un modello nuovo, su Chat Completions, ogni chiamata dichiara il ragionamento {@code none}: è
 * il livello a cui la chat tiene i suoi strumenti e ogni superficie la sua temperatura. Il tetto che il chiamante scrive
 * con {@code maxTokens} esce come {@code max_completion_tokens}, con lo stesso numero. Per {@code gpt-4.1-mini} e
 * {@code gpt-4o-mini} il modello esce da qui com'era, e tornare indietro resta il cambio di una riga
 * ({@code spring.ai.openai.chat.options.model} in {@code application.properties}; una variabile di Railway fino al 23/10).
 *
 * <p><b>E dal 16/10 sceglie la strada</b> (DA-FARE §34, Luca: <i>«Fai punto 34»</i>). Con un livello di ragionamento
 * configurato ({@code APP_AI_REASONING}, {@code medium} di default) una chiamata che chiede almeno {@link #SHORTEST_THAT_REASONS}
 * token va alla Responses API con il ragionamento acceso ({@link ResponsesChatModel}), strumenti compresi, e al suo tetto
 * si aggiunge {@link #REASONING_ROOM}: il ragionamento si conta nella stessa uscita, e senza spazio la risposta resterebbe
 * vuota. Una chiamata più corta - il secondo controllo da cinque token, la lettura di un obiettivo - resta qui a
 * {@code none}: è una classificazione, e ragionarci costerebbe più della risposta. Una richiesta che la Responses API
 * rifiuta si rifà da qui, una volta, e il registro lo dice: la chat non si rompe per un campo che il fornitore non vuole.
 *
 * <p><b>Perché in due punti.</b> Il client di Spring AI unisce i parametri della chiamata a quelli del modello
 * ({@link #getOptions}: {@code application.properties}, {@code max_tokens} 700 e la temperatura 0,3), e un parametro
 * nullo nella chiamata vuol dire «usa il default»: un parametro di default non si toglie chiamata per chiamata. Quindi i
 * default si riscrivono una volta ({@link #fitted}), e i parametri di ogni chiamata qui ({@link #call}). Con Spring AI 2
 * (18/10) il modello di OpenAI usa le opzioni della richiesta così come arrivano, e quelle sue solo se la richiesta non ne
 * ha: per questo una chiamata senza opzioni prende qui i default già scritti per il modello nuovo. Al client invece i
 * default si danno come li scrive il chiamante, con {@code maxTokens}: in Spring AI 2 un {@code maxTokens} unito sopra a
 * un {@code max_completion_tokens} si scarta, e ogni chiamata sarebbe uscita con il tetto di default.
 */
final class ModelParameters implements ChatModel {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ModelParameters.class);

    /** Il livello del ragionamento su Chat Completions: nessuno, perché lì gli strumenti lo vogliono così. */
    static final String REASONING = "none";

    /** I livelli che la Responses API accetta; {@code none} (o vuoto) lascia tutto su Chat Completions. */
    static final java.util.Set<String> EFFORTS = java.util.Set.of("minimal", "low", "medium", "high");

    /**
     * Lo spazio del ragionamento, in più del tetto del chiamante. Si paga solo quello che il modello usa; a {@code medium}
     * una domanda della chat ne usa di solito qualche migliaio, e senza spazio la risposta visibile si taglia.
     */
    static final int REASONING_ROOM = 8_000;

    /**
     * Il tetto più corto che va al ragionamento: la stima di un pasto (400) sì, la lettura di un obiettivo (200) e il
     * secondo controllo (5) no.
     */
    static final int SHORTEST_THAT_REASONS = 400;

    private final OpenAiChatModel model;
    private final OpenAiChatOptions defaults;
    private final ResponsesChatModel responses;

    private ModelParameters(OpenAiChatModel model, OpenAiChatOptions defaults, ResponsesChatModel responses) {
        this.model = model;
        this.defaults = defaults;
        this.responses = responses;
    }

    /**
     * Il modello con i parametri che accetta: lo stesso oggetto per un modello della famiglia di prima, o per
     * uno che non è di OpenAI. Senza ragionamento: la strada di prima per ogni chiamata.
     */
    static ChatModel fitted(ChatModel model) {
        return fitted(model, null);
    }

    /**
     * Lo stesso, con la Responses API per le chiamate che ragionano.
     *
     * @param reasoning come raggiungerla; null, o un livello che non è fra {@link #EFFORTS}, la lascia spenta
     */
    static ChatModel fitted(ChatModel model, Reasoning reasoning) {
        if (!(model instanceof OpenAiChatModel openAi) || !reasons(openAi.getOptions().getModel())) {
            return model;
        }
        OpenAiChatOptions defaults = fit(openAi.getOptions());
        ResponsesChatModel responses = reasoning == null || !EFFORTS.contains(reasoning.effort()) ? null
                : new ResponsesChatModel(reasoning.http(), reasoning.retries(), reasoning.tools(), reasoning.json(),
                        defaults.getModel(), reasoning.effort(), defaults, ProviderCredit.SHARED);
        log.info("Model {}: reasoning {}", defaults.getModel(), responses == null ? REASONING
                : reasoning.effort() + " through the Responses API, for calls of at least " + SHORTEST_THAT_REASONS
                        + " tokens");
        return new ModelParameters(openAi, defaults, responses);
    }

    /** Come si arriva alla Responses API: il client con l'indirizzo e la chiave, i ritentativi, gli strumenti, il livello. */
    record Reasoning(String effort, org.springframework.web.client.RestClient http,
            org.springframework.core.retry.RetryTemplate retries,
            org.springframework.ai.model.tool.ToolCallingManager tools,
            tools.jackson.databind.ObjectMapper json) {
    }

    /** Il tetto che una chiamata ha scritto, come {@code maxTokens} o già come {@code max_completion_tokens}. */
    static Integer capOf(ChatOptions options) {
        if (options == null) {
            return null;
        }
        if (options.getMaxTokens() != null) {
            return options.getMaxTokens();
        }
        return options instanceof OpenAiChatOptions openAi ? openAi.getMaxCompletionTokens() : null;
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
        String asked = askedEffort(prompt.getOptions());
        Prompt fitted = new Prompt(prompt.getInstructions(),
                prompt.getOptions() == null ? defaults : fit(prompt.getOptions()));
        if (responses != null && reasonsAbout(fitted.getOptions())) {
            try {
                return responses.call(fitted, asked);
            } catch (ResponsesChatModel.Refused refused) {
                // Una volta, dalla strada di prima: un turno con gli strumenti ricomincia da capo, e gli strumenti di
                // lettura si rileggono. Nel registro, perché un rifiuto ripetuto è un campo da correggere qui.
                log.warn("Responses API refused a call, answered without reasoning: {}", refused.getMessage());
            }
        }
        return model.call(fitted);
    }

    /**
     * Il livello di ragionamento che il chiamante ha chiesto per la sua chiamata (20/11: la chat ne vuole uno più basso di
     * quello del piano di una settimana), letto PRIMA di {@link #fit}, che sulle opzioni scrive quello di Chat Completions.
     * Un livello che la Responses API non conosce, o nessuno, lascia il livello di tutti.
     */
    static String askedEffort(ChatOptions options) {
        if (options instanceof OpenAiChatOptions openAi && openAi.getReasoningEffort() != null
                && EFFORTS.contains(openAi.getReasoningEffort())) {
            return openAi.getReasoningEffort();
        }
        return null;
    }

    /** Se questa chiamata va al ragionamento: un tetto da {@link #SHORTEST_THAT_REASONS} in su, o nessun tetto suo. */
    private boolean reasonsAbout(ChatOptions options) {
        Integer cap = capOf(options);
        if (cap == null) {
            cap = capOf(defaults);
        }
        return cap == null || cap >= SHORTEST_THAT_REASONS;
    }

    /**
     * I default del modello come li ha scritti {@code application.properties}: è da qui che il client di Spring AI parte
     * per ogni chiamata, e ci unisce sopra quelli del chiamante. Si riscrivono dopo, in {@link #call}: un
     * {@code max_completion_tokens} già qui farebbe scartare il {@code maxTokens} della chiamata.
     */
    @Override
    public ChatOptions getOptions() {
        return model.getOptions();
    }

    /**
     * I parametri scritti per un modello nuovo, su una copia: quelli del chiamante non si toccano. Con Spring AI 2 le
     * opzioni di una chiamata dal client sono già quelle di OpenAI, unite ai default ({@link #getOptions}); una chiamata
     * fatta a mano con le opzioni generiche diventa di OpenAI qui, con il tetto e la temperatura che ha.
     */
    static OpenAiChatOptions fit(ChatOptions options) {
        if (options == null) {
            return null;
        }
        OpenAiChatOptions.Builder fitted = options instanceof OpenAiChatOptions openAi ? openAi.mutate()
                : OpenAiChatOptions.builder().model(options.getModel()).maxTokens(options.getMaxTokens())
                        .temperature(options.getTemperature()).topP(options.getTopP())
                        .stopSequences(options.getStopSequences());
        OpenAiChatOptions read = fitted.build();
        if (read.getMaxTokens() != null) {
            // In this order: the builder of Spring AI 2 logs a warning when one of the two is set over the other.
            fitted.maxTokens(null).maxCompletionTokens(read.getMaxTokens());
        }
        return fitted.reasoningEffort(REASONING).build();
    }
}
