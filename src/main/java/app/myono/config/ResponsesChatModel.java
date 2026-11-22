package app.myono.config;

import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.metadata.EmptyUsage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.ai.support.UsageCalculator;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.web.client.RestClient;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Il modello chiamato dalla Responses API, con il ragionamento acceso (DA-FARE §34, 16/10).
 *
 * <p><b>Perché esiste.</b> Su Chat Completions, l'unica strada di Spring AI 1.1.8, gpt-6-luna accetta gli strumenti solo
 * con il ragionamento {@code none} (DECISIONI 2026-10-05 (18)). La chat ha gli strumenti, quindi rispondeva senza
 * ragionare. Il 15/10 Luca ha messo la stessa corsa davanti a un altro assistente al ragionamento più alto, e la
 * differenza si vedeva (2026-10-15 (3)); il 16/10: <i>«Fai punto 34»</i>.
 *
 * <p><b>Cosa fa.</b> È un {@link ChatModel} come quello di Spring AI, così tutto quello che gli sta sopra resta com'è: i
 * due client, i farmaci tolti ({@code UnnamedMedicines}), il tetto dei giri di strumenti ({@code BoundedToolRounds},
 * che esegue gli strumenti anche qui), il registro dei token e i ritentativi. Traduce i messaggi in elementi della
 * Responses API e la risposta di nuovo in messaggi. Il ragionamento di un giro con gli strumenti torna al modello al giro
 * dopo, cifrato: niente si salva da OpenAI ({@code store: false}), e gli elementi di uscita viaggiano nelle proprietà del
 * messaggio dell'assistente ({@link #OUTPUT_ITEMS}) per essere rimandati com'erano.
 *
 * <p><b>Quello che non sa fare lo dice</b>: una richiesta rifiutata dalla Responses API (un 4xx che non sia la chiave o il
 * ritmo) diventa {@link Refused}, e {@link ModelParameters} rifà la stessa chiamata dalla strada di prima. Un errore del
 * fornitore (5xx, rete) si ritenta come ogni altra chiamata, e non si ritenta un'attesa scaduta ({@link AiConfig}) né il
 * credito del fornitore finito ({@link ProviderCredit}).
 */
final class ResponsesChatModel implements ChatModel {

    private static final Logger log = LoggerFactory.getLogger(ResponsesChatModel.class);

    /** Dove il messaggio dell'assistente porta gli elementi di uscita del suo giro, da rimandare tali e quali. */
    static final String OUTPUT_ITEMS = "myono.responses.output";

    /** La Responses API ha rifiutato la richiesta: si torna alla strada di prima. */
    static final class Refused extends RuntimeException {
        Refused(String message) {
            super(message);
        }
    }

    private final RestClient http;
    private final RetryTemplate retries;
    private final ToolCallingManager tools;
    private final ObjectMapper json;
    private final String model;
    private final String effort;
    private final ChatOptions defaults;
    private final ProviderCredit credit;

    ResponsesChatModel(RestClient http, RetryTemplate retries, ToolCallingManager tools, ObjectMapper json,
            String model, String effort, ChatOptions defaults, ProviderCredit credit) {
        this.http = http;
        this.retries = retries;
        this.tools = tools;
        this.json = json;
        this.model = model;
        this.effort = effort;
        this.defaults = defaults;
        this.credit = credit;
    }

    @Override
    public ChatOptions getDefaultOptions() {
        return defaults;
    }

    /**
     * Un giro solo, come {@code OpenAiChatModel} di Spring AI 2 (18/10): se il modello chiede strumenti, la risposta li
     * porta, e li esegue il client della chat ({@code ToolCallingAdvisor}, con {@code BoundedToolRounds} e il suo tetto),
     * che poi richiama qui con la storia del turno e somma il costo dei giri. Fino a Spring AI 1 il giro lo faceva il
     * modello, e questa classe lo rifaceva uguale.
     */
    @Override
    public ChatResponse call(Prompt prompt) {
        return call(prompt, null);
    }

    /** Lo stesso, con il livello di ragionamento che il chiamante ha chiesto per questa chiamata, o nullo per quello di tutti. */
    ChatResponse call(Prompt prompt, String askedEffort) {
        ObjectNode request = request(prompt);
        if (askedEffort != null) {
            ((ObjectNode) request.get("reasoning")).put("effort", askedEffort);
        }
        JsonNode answer = retries.invoke(() -> post(request));
        return response(answer, null);
    }

    private JsonNode post(ObjectNode request) {
        return http.post().uri("/responses").contentType(MediaType.APPLICATION_JSON).body(request.toString())
                .retrieve()
                .onStatus(HttpStatusCode::isError, (asked, reply) -> {
                    int status = reply.getStatusCode().value();
                    String body = new String(reply.getBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                    // Il corpo dell'errore dice cosa non andava nella richiesta, mai un dato dell'atleta: si tiene corto.
                    String why = body.length() > 300 ? body.substring(0, 300) : body;
                    if (ProviderCredit.exhausted(status, body)) {
                        // Un 429 come il ritmo, ma non passa chiedendo di nuovo (14/11): non si ritenta e non si rifà
                        // dalla strada di prima, che risponderebbe lo stesso.
                        credit.noticed("the Responses API", status);
                        throw new ProviderCredit.Exhausted("Responses API " + status + ": provider credit exhausted");
                    }
                    if (status == 429 || status >= 500) {
                        throw new TransientAiException("Responses API " + status + ": " + why);
                    }
                    if (status == 401 || status == 403) {
                        throw new org.springframework.ai.retry.NonTransientAiException("Responses API " + status);
                    }
                    throw new Refused("Responses API " + status + ": " + why);
                })
                .body(JsonNode.class);
    }

    // ---------- la richiesta ----------

    ObjectNode request(Prompt prompt) {
        ObjectNode request = json.createObjectNode();
        request.put("model", model);
        request.set("input", input(prompt.getInstructions()));
        ObjectNode reasoning = request.putObject("reasoning");
        reasoning.put("effort", effort);
        Integer most = maxTokens(prompt.getOptions());
        if (most != null) {
            request.put("max_output_tokens", most + ModelParameters.REASONING_ROOM);
        }
        request.put("store", false);
        request.putArray("include").add("reasoning.encrypted_content");
        if (prompt.getOptions() instanceof ToolCallingChatOptions options) {
            List<ToolDefinition> definitions = tools.resolveToolDefinitions(options);
            if (!definitions.isEmpty()) {
                ArrayNode list = request.putArray("tools");
                for (ToolDefinition definition : definitions) {
                    ObjectNode tool = list.addObject();
                    tool.put("type", "function");
                    tool.put("name", definition.name());
                    tool.put("description", definition.description());
                    tool.set("parameters", parse(definition.inputSchema()));
                    tool.put("strict", false);
                }
            }
        }
        return request;
    }

    /** Il tetto che il chiamante ha scritto, o quello di default del modello. */
    private Integer maxTokens(ChatOptions options) {
        Integer asked = ModelParameters.capOf(options);
        return asked != null ? asked : ModelParameters.capOf(defaults);
    }

    private ArrayNode input(List<Message> messages) {
        ArrayNode items = json.createArrayNode();
        for (Message message : messages) {
            switch (message) {
                case SystemMessage system -> text(items, "developer", system.getText());
                case UserMessage user -> user(items, user);
                case AssistantMessage assistant -> assistant(items, assistant);
                case ToolResponseMessage results -> results.getResponses().forEach(result -> {
                    ObjectNode output = items.addObject();
                    output.put("type", "function_call_output");
                    output.put("call_id", result.id());
                    output.put("output", result.responseData());
                });
                default -> text(items, "user", message.getText());
            }
        }
        return items;
    }

    private static void text(ArrayNode items, String role, String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        ObjectNode item = items.addObject();
        item.put("role", role);
        item.put("content", text);
    }

    private void user(ArrayNode items, UserMessage user) {
        if (user.getMedia() == null || user.getMedia().isEmpty()) {
            text(items, "user", user.getText());
            return;
        }
        ObjectNode item = items.addObject();
        item.put("role", "user");
        ArrayNode content = item.putArray("content");
        String text = user.getText();
        if (text != null && !text.isEmpty()) {
            content.addObject().put("type", "input_text").put("text", text);
        }
        for (Media media : user.getMedia()) {
            content.addObject().put("type", "input_image").put("image_url", imageUrl(media));
        }
    }

    /** La foto come la vuole la Responses API: un indirizzo, o i byte in un {@code data:}. Non si salva da nessuna parte. */
    private static String imageUrl(Media media) {
        if (media.getData() instanceof java.net.URI || media.getData() instanceof java.net.URL
                || media.getData() instanceof String) {
            return media.getData().toString();
        }
        return "data:" + media.getMimeType() + ";base64,"
                + Base64.getEncoder().encodeToString(media.getDataAsByteArray());
    }

    /**
     * Il turno dell'assistente: gli elementi del suo giro tali e quali quando li porta (il ragionamento cifrato e le
     * chiamate agli strumenti, che la Responses API vuole indietro insieme), altrimenti il testo e le chiamate scritte da
     * capo - un messaggio della storia salvata, o uno scritto dalla strada di prima.
     */
    private void assistant(ArrayNode items, AssistantMessage assistant) {
        if (assistant.getMetadata().get(OUTPUT_ITEMS) instanceof String raw) {
            JsonNode output = parse(raw);
            if (output.isArray()) {
                output.forEach(items::add);
                return;
            }
        }
        text(items, "assistant", assistant.getText());
        for (AssistantMessage.ToolCall call : assistant.getToolCalls()) {
            ObjectNode item = items.addObject();
            item.put("type", "function_call");
            item.put("call_id", call.id());
            item.put("name", call.name());
            item.put("arguments", call.arguments());
        }
    }

    // ---------- la risposta ----------

    ChatResponse response(JsonNode answer, ChatResponse before) {
        StringBuilder text = new StringBuilder();
        List<AssistantMessage.ToolCall> calls = new ArrayList<>();
        ArrayNode carried = json.createArrayNode();
        for (JsonNode item : answer.path("output")) {
            switch (item.path("type").asString("")) {
                case "message" -> item.path("content").forEach(part -> {
                    if ("output_text".equals(part.path("type").asString(""))) {
                        text.append(part.path("text").asString(""));
                    }
                });
                case "function_call" -> {
                    calls.add(new AssistantMessage.ToolCall(item.path("call_id").asString(""), "function",
                            item.path("name").asString(""), item.path("arguments").asString("")));
                    carried.add(item);
                }
                case "reasoning" -> carried.add(item);
                default -> {
                    // Altri elementi (una ricerca, un'immagine generata) non li chiediamo e non li rimandiamo.
                }
            }
        }
        Map<String, Object> properties = new LinkedHashMap<>();
        if (!calls.isEmpty()) {
            properties.put(OUTPUT_ITEMS, carried.toString());
        }
        AssistantMessage message = AssistantMessage.builder().content(text.toString()).properties(properties)
                .toolCalls(calls).build();
        boolean cut = "incomplete".equals(answer.path("status").asString(""));
        String finish = !calls.isEmpty() ? "TOOL_CALLS" : cut ? "LENGTH" : "STOP";
        if (cut) {
            log.warn("Responses API answer cut short: {}", answer.path("incomplete_details").path("reason").asString(""));
        }
        Generation generation = new Generation(message,
                ChatGenerationMetadata.builder().finishReason(finish).build());
        Usage usage = usage(answer.path("usage"));
        Usage total = UsageCalculator.getCumulativeUsage(usage, before);
        return ChatResponse.builder()
                .generations(List.of(generation))
                .metadata(ChatResponseMetadata.builder().id(answer.path("id").asString("")).model(model)
                        .usage(before == null ? usage : total).build())
                .build();
    }

    /**
     * Il costo nella forma di Chat Completions, così il registro lo legge come sempre: i token in entrata con quelli
     * dalla cache ({@code AiBudgetGuard.cachedTokensOf}), e in uscita quelli del ragionamento compresi - si pagano.
     *
     * <p>Una risposta senza il blocco {@code usage} è un uso vuoto ({@link EmptyUsage}), non zero token: il registro lascia
     * i token nulli con il modello, e la riga pesa la stima della sua corsia ({@code AiBudgetGuard.weighsItsEstimate}).
     * Fino al 22/11 scriveva {@code DefaultUsage(0, 0)}, e una chiamata pagata pesava niente sui tetti.
     */
    static Usage usage(JsonNode usage) {
        if (usage.isMissingNode() || usage.isNull()) {
            return new EmptyUsage();
        }
        int in = usage.path("input_tokens").asInt(0);
        int out = usage.path("output_tokens").asInt(0);
        Integer cached = usage.path("input_tokens_details").has("cached_tokens")
                ? usage.path("input_tokens_details").path("cached_tokens").asInt(0) : null;
        Integer reasoning = usage.path("output_tokens_details").has("reasoning_tokens")
                ? usage.path("output_tokens_details").path("reasoning_tokens").asInt(0) : null;
        // Nella forma dell'SDK di OpenAI, come la scrive il modello di Spring AI 2 per Chat Completions (18/10).
        com.openai.models.completions.CompletionUsage.Builder provider = com.openai.models.completions.CompletionUsage
                .builder().promptTokens(in).completionTokens(out).totalTokens(in + out);
        if (cached != null) {
            provider.promptTokensDetails(com.openai.models.completions.CompletionUsage.PromptTokensDetails.builder()
                    .cachedTokens(cached).build());
        }
        if (reasoning != null) {
            provider.completionTokensDetails(com.openai.models.completions.CompletionUsage.CompletionTokensDetails
                    .builder().reasoningTokens(reasoning).build());
        }
        return new DefaultUsage(in, out, in + out, provider.build());
    }

    private JsonNode parse(String text) {
        try {
            return json.readTree(text == null || text.isBlank() ? "{}" : text);
        } catch (JacksonException unreadable) {
            // La classe e non il testo: il testo di Jackson cita quello che legge, e qui legge anche quello che ha scritto
            // il modello (AModelReplyIsNeverQuotedInTheLogTest).
            throw new Refused("Unreadable JSON for the Responses API: " + unreadable.getClass().getSimpleName());
        }
    }
}
