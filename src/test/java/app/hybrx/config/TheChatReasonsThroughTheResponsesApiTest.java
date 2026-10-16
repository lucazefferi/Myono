package app.hybrx.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryProperties;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

import app.hybrx.service.BoundedToolRounds;
import app.hybrx.service.CoachTools;

/**
 * Il ragionamento acceso dalla Responses API (DA-FARE §34, 16/10, Luca: «Fai punto 34»), contro un server finto in
 * locale che parla come OpenAI. Si prova la strada vera: il client della chat con uno strumento, {@link ModelParameters},
 * {@link ResponsesChatModel}, il giro degli strumenti con il suo tetto ({@link BoundedToolRounds}); e quello che il server
 * riceve, perché un campo sbagliato è un 400 in produzione e qui non c'è la chiave.
 */
class TheChatReasonsThroughTheResponsesApiTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private HttpServer server;
    private final List<JsonNode> responsesAsked = new ArrayList<>();
    private final List<JsonNode> completionsAsked = new ArrayList<>();
    private Function<Integer, String> responsesReply;
    private final AtomicReference<String> toolGot = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/responses", exchange -> {
            JsonNode body = JSON.readTree(exchange.getRequestBody());
            responsesAsked.add(body);
            String reply = responsesReply.apply(responsesAsked.size());
            int status = reply.startsWith("{\"error\"") ? 400 : 200;
            byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.createContext("/v1/chat/completions", exchange -> {
            completionsAsked.add(JSON.readTree(exchange.getRequestBody()));
            byte[] bytes = """
                    {"id":"chatcmpl-1","object":"chat.completion","created":1,"model":"gpt-6-luna",
                     "choices":[{"index":0,"finish_reason":"stop",
                                 "message":{"role":"assistant","content":"Senza ragionamento."}}],
                     "usage":{"prompt_tokens":10,"completion_tokens":3,"total_tokens":13}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    /** Uno strumento da coach, come quelli veri: legge l'atleta dal contesto, mai da un parametro. */
    public class Tools {
        @Tool(description = "The athlete's workouts of one day")
        public Map<String, Object> getWorkoutAnalysis(@ToolParam(description = "yyyy-MM-dd") String date,
                ToolContext context) {
            toolGot.set(date + " " + context.getContext().get(CoachTools.USER_ID_KEY));
            return Map.of("distanceKm", 4.02, "groundContactMs", 280);
        }
    }

    private ChatClient client(String effort) {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        ToolCallingManager tools = new BoundedToolRounds(ToolCallingManager.builder().build(), 5);
        OpenAiChatModel openAi = OpenAiChatModel.builder()
                .openAiApi(OpenAiApi.builder().baseUrl(base).apiKey("test-key").build())
                .defaultOptions(OpenAiChatOptions.builder().model("gpt-6-luna").maxTokens(700).build())
                .toolCallingManager(tools)
                .build();
        ChatModel model = ModelParameters.fitted(openAi,
                AiConfig.responses(effort, "test-key", base, (BoundedToolRounds) tools, new SpringAiRetryProperties(),
                        JSON));
        return ChatClient.builder(model).defaultTools(new Tools()).build();
    }

    private ChatResponse ask(ChatClient client, int cap) {
        return client.prompt()
                .options(ChatOptions.builder().maxTokens(cap).build())
                .system("You are Hybrx.")
                .user("Com'è andata la corsa di ieri?")
                .toolContext(Map.of(CoachTools.USER_ID_KEY, ATHLETE, CoachTools.TURN_KEY, UUID.randomUUID()))
                .call().chatResponse();
    }

    private static final UUID ATHLETE = UUID.randomUUID();

    private static final String CALLS_A_TOOL = """
            {"id":"resp_1","status":"completed","output":[
              {"type":"reasoning","id":"rs_1","summary":[],"encrypted_content":"secret-thoughts"},
              {"type":"function_call","id":"fc_1","call_id":"call_1","name":"getWorkoutAnalysis",
               "arguments":"{\\"date\\":\\"2026-10-15\\"}","status":"completed"}],
             "usage":{"input_tokens":1000,"input_tokens_details":{"cached_tokens":600},
                      "output_tokens":200,"output_tokens_details":{"reasoning_tokens":150},"total_tokens":1200}}
            """;

    private static final String ANSWERS = """
            {"id":"resp_2","status":"completed","output":[
              {"type":"reasoning","id":"rs_2","summary":[],"encrypted_content":"more-thoughts"},
              {"type":"message","id":"msg_2","role":"assistant","status":"completed",
               "content":[{"type":"output_text","text":"Il tempo di contatto era 280 ms.","annotations":[]}]}],
             "usage":{"input_tokens":1300,"output_tokens":400,"output_tokens_details":{"reasoning_tokens":300},
                      "total_tokens":1700}}
            """;

    @Test
    @DisplayName("la chat ragiona: strumento eseguito, ragionamento cifrato rimandato com'era, risposta e costo sommato")
    void theChatReasonsWithItsTools() {
        responsesReply = round -> round == 1 ? CALLS_A_TOOL : ANSWERS;

        ChatResponse response = ask(client("medium"), 3000);

        assertThat(response.getResult().getOutput().getText()).isEqualTo("Il tempo di contatto era 280 ms.");
        assertThat(toolGot.get()).as("lo strumento con l'atleta dal contesto").isEqualTo("2026-10-15 " + ATHLETE);
        assertThat(completionsAsked).as("niente dalla strada di prima").isEmpty();

        JsonNode first = responsesAsked.get(0);
        assertThat(first.path("model").asText()).isEqualTo("gpt-6-luna");
        assertThat(first.path("reasoning").path("effort").asText()).isEqualTo("medium");
        assertThat(first.path("max_output_tokens").asInt()).as("il tetto della chat più lo spazio del ragionamento")
                .isEqualTo(3000 + ModelParameters.REASONING_ROOM);
        assertThat(first.path("store").asBoolean(true)).as("niente si salva da OpenAI").isFalse();
        assertThat(first.path("include").get(0).asText()).isEqualTo("reasoning.encrypted_content");
        assertThat(first.has("temperature")).as("con il ragionamento la temperatura è rifiutata").isFalse();
        assertThat(first.path("input").get(0).path("role").asText()).isEqualTo("developer");
        assertThat(first.path("input").get(1).path("role").asText()).isEqualTo("user");
        JsonNode tool = first.path("tools").get(0);
        assertThat(tool.path("type").asText()).isEqualTo("function");
        assertThat(tool.path("name").asText()).isEqualTo("getWorkoutAnalysis");
        assertThat(tool.path("parameters").path("properties").has("date")).isTrue();
        assertThat(tool.path("parameters").path("properties").has("context"))
                .as("il contesto dell'atleta non è un parametro che il modello vede").isFalse();

        JsonNode second = responsesAsked.get(1).path("input");
        assertThat(second.get(2).path("type").asText()).as("il ragionamento del primo giro, tale e quale")
                .isEqualTo("reasoning");
        assertThat(second.get(2).path("encrypted_content").asText()).isEqualTo("secret-thoughts");
        assertThat(second.get(3).path("type").asText()).isEqualTo("function_call");
        assertThat(second.get(3).path("call_id").asText()).isEqualTo("call_1");
        assertThat(second.get(4).path("type").asText()).isEqualTo("function_call_output");
        assertThat(second.get(4).path("call_id").asText()).isEqualTo("call_1");
        assertThat(second.get(4).path("output").asText()).contains("280");

        var usage = response.getMetadata().getUsage();
        assertThat(usage.getPromptTokens()).as("i due giri sommati, come Chat Completions").isEqualTo(2300);
        assertThat(usage.getCompletionTokens()).as("il ragionamento si paga, ed è contato").isEqualTo(600);
    }

    @Test
    @DisplayName("una chiamata corta resta senza ragionamento; un rifiuto della Responses API si rifà dalla strada di prima")
    void shortCallsAndRefusalsStayOnChatCompletions() throws Exception {
        responsesReply = round -> ANSWERS;
        assertThat(ask(client("medium"), 200).getResult().getOutput().getText()).isEqualTo("Senza ragionamento.");
        assertThat(responsesAsked).as("200 token sono una classificazione").isEmpty();
        assertThat(completionsAsked.get(0).path("reasoning_effort").asText()).isEqualTo("none");

        responsesReply = round -> "{\"error\":{\"message\":\"Unknown parameter: 'x'.\",\"type\":\"invalid_request_error\"}}";
        assertThat(ask(client("medium"), 3000).getResult().getOutput().getText()).isEqualTo("Senza ragionamento.");
        assertThat(responsesAsked).hasSize(1);
        assertThat(completionsAsked).hasSize(2);
    }

    @Test
    @DisplayName("una foto va al modello dentro al messaggio dell'atleta, come immagine, e da nessun'altra parte")
    void aPhotoTravelsAsAnImage() {
        responsesReply = round -> ANSWERS;
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3};

        client("low").prompt().options(ChatOptions.builder().maxTokens(800).build())
                .user(user -> user.text("Leggi lo screen").media(org.springframework.util.MimeTypeUtils.IMAGE_JPEG,
                        new org.springframework.core.io.ByteArrayResource(jpeg)))
                .call().content();

        JsonNode content = responsesAsked.get(0).path("input").get(0).path("content");
        assertThat(content.get(0).path("type").asText()).isEqualTo("input_text");
        assertThat(content.get(1).path("type").asText()).isEqualTo("input_image");
        assertThat(content.get(1).path("image_url").asText())
                .isEqualTo("data:image/jpeg;base64," + java.util.Base64.getEncoder().encodeToString(jpeg));
        assertThat(responsesAsked.get(0).path("reasoning").path("effort").asText()).isEqualTo("low");
    }

    @Test
    @DisplayName("con il ragionamento a none tutto resta su Chat Completions, com'era")
    void noneIsTheOldRoad() {
        responsesReply = round -> ANSWERS;
        assertThat(ask(client("none"), 3000).getResult().getOutput().getText()).isEqualTo("Senza ragionamento.");
        assertThat(responsesAsked).isEmpty();
    }
}
