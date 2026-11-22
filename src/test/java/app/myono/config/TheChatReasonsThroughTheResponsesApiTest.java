package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntFunction;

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
import org.springframework.ai.retry.autoconfigure.SpringAiRetryProperties;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import app.myono.service.BoundedToolRounds;
import app.myono.service.CoachTools;

/**
 * Il ragionamento acceso dalla Responses API (DA-FARE §34, 16/10, Luca: «Fai punto 34»), contro un server finto in
 * locale che parla come OpenAI ({@link FakeProvider}). Si prova la strada vera: il client della chat con uno strumento, {@link ModelParameters},
 * {@link ResponsesChatModel}, il giro degli strumenti con il suo tetto ({@link BoundedToolRounds}); e quello che il server
 * riceve, perché un campo sbagliato è un 400 in produzione e qui non c'è la chiave.
 */
class TheChatReasonsThroughTheResponsesApiTest {

    private static final ObjectMapper JSON = app.myono.TestJson.mapper();

    private final FakeProvider provider = new FakeProvider();
    private final AtomicReference<String> toolGot = new AtomicReference<>();

    private void responsesReply(IntFunction<String> reply) {
        provider.responses(round -> {
            String body = reply.apply(round);
            return new FakeProvider.Reply(body.startsWith("{\"error\"") ? 400 : 200, body, java.time.Duration.ZERO);
        });
    }

    @BeforeEach
    void start() {
        provider.completions(round -> FakeProvider.Reply.ok(FakeProvider.completion("Senza ragionamento.")));
    }

    @AfterEach
    void stop() {
        provider.close();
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

    /** Il client come lo costruisce {@code AiConfig}: il modello, la strada che ragiona, il giro degli strumenti. */
    private ChatClient client(String effort) {
        BoundedToolRounds tools = new BoundedToolRounds(ToolCallingManager.builder().build(), 5);
        OpenAiChatModel openAi = provider.model("gpt-6-luna", new AiConfig().aiHttpLimits(new SpringAiRetryProperties()));
        ChatModel model = ModelParameters.fitted(openAi,
                AiConfig.responses(effort, "test-key", provider.base(), tools, new SpringAiRetryProperties(), JSON));
        return ChatClient.builder(model).defaultTools(new Tools()).defaultAdvisors(AiConfig.toolLoop(tools)).build();
    }

    private ChatResponse ask(ChatClient client, int cap) {
        return client.prompt()
                .options(ChatOptions.builder().maxTokens(cap))
                .system("You are Myono.")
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
        responsesReply(round -> round == 1 ? CALLS_A_TOOL : ANSWERS);

        ChatResponse response = ask(client("medium"), 3000);

        assertThat(response.getResult().getOutput().getText()).isEqualTo("Il tempo di contatto era 280 ms.");
        assertThat(toolGot.get()).as("lo strumento con l'atleta dal contesto").isEqualTo("2026-10-15 " + ATHLETE);
        assertThat(provider.completionsAsked()).as("niente dalla strada di prima").isEmpty();

        JsonNode first = provider.responsesAsked().get(0);
        assertThat(first.path("model").asString("")).isEqualTo("gpt-6-luna");
        assertThat(first.path("reasoning").path("effort").asString("")).isEqualTo("medium");
        assertThat(first.path("max_output_tokens").asInt(0)).as("il tetto della chat più lo spazio del ragionamento")
                .isEqualTo(3000 + ModelParameters.REASONING_ROOM);
        assertThat(first.path("store").asBoolean(true)).as("niente si salva da OpenAI").isFalse();
        assertThat(first.path("include").get(0).asString("")).isEqualTo("reasoning.encrypted_content");
        assertThat(first.has("temperature")).as("con il ragionamento la temperatura è rifiutata").isFalse();
        assertThat(first.path("input").get(0).path("role").asString("")).isEqualTo("developer");
        assertThat(first.path("input").get(1).path("role").asString("")).isEqualTo("user");
        JsonNode tool = first.path("tools").get(0);
        assertThat(tool.path("type").asString("")).isEqualTo("function");
        assertThat(tool.path("name").asString("")).isEqualTo("getWorkoutAnalysis");
        assertThat(tool.path("parameters").path("properties").has("date")).isTrue();
        assertThat(tool.path("parameters").path("properties").has("context"))
                .as("il contesto dell'atleta non è un parametro che il modello vede").isFalse();

        JsonNode second = provider.responsesAsked().get(1).path("input");
        assertThat(second.get(2).path("type").asString("")).as("il ragionamento del primo giro, tale e quale")
                .isEqualTo("reasoning");
        assertThat(second.get(2).path("encrypted_content").asString("")).isEqualTo("secret-thoughts");
        assertThat(second.get(3).path("type").asString("")).isEqualTo("function_call");
        assertThat(second.get(3).path("call_id").asString("")).isEqualTo("call_1");
        assertThat(second.get(4).path("type").asString("")).isEqualTo("function_call_output");
        assertThat(second.get(4).path("call_id").asString("")).isEqualTo("call_1");
        assertThat(second.get(4).path("output").asString("")).contains("280");

        var usage = response.getMetadata().getUsage();
        assertThat(usage.getPromptTokens()).as("i due giri sommati, come Chat Completions").isEqualTo(2300);
        assertThat(usage.getCompletionTokens()).as("il ragionamento si paga, ed è contato").isEqualTo(600);
    }

    @Test
    @DisplayName("una chiamata corta resta senza ragionamento; un rifiuto della Responses API si rifà dalla strada di prima")
    void shortCallsAndRefusalsStayOnChatCompletions() throws Exception {
        responsesReply(round -> ANSWERS);
        assertThat(ask(client("medium"), 200).getResult().getOutput().getText()).isEqualTo("Senza ragionamento.");
        assertThat(provider.responsesAsked()).as("200 token sono una classificazione").isEmpty();
        assertThat(provider.completionsAsked().get(0).path("reasoning_effort").asString("")).isEqualTo("none");

        responsesReply(round -> "{\"error\":{\"message\":\"Unknown parameter: 'x'.\",\"type\":\"invalid_request_error\"}}");
        assertThat(ask(client("medium"), 3000).getResult().getOutput().getText()).isEqualTo("Senza ragionamento.");
        assertThat(provider.responsesAsked()).hasSize(1);
        assertThat(provider.completionsAsked()).hasSize(2);
    }

    @Test
    @DisplayName("una foto va al modello dentro al messaggio dell'atleta, come immagine, e da nessun'altra parte")
    void aPhotoTravelsAsAnImage() {
        responsesReply(round -> ANSWERS);
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3};

        client("low").prompt().options(ChatOptions.builder().maxTokens(800))
                .user(user -> user.text("Leggi lo screen").media(org.springframework.util.MimeTypeUtils.IMAGE_JPEG,
                        new org.springframework.core.io.ByteArrayResource(jpeg)))
                .call().content();

        JsonNode content = provider.responsesAsked().get(0).path("input").get(0).path("content");
        assertThat(content.get(0).path("type").asString("")).isEqualTo("input_text");
        assertThat(content.get(1).path("type").asString("")).isEqualTo("input_image");
        assertThat(content.get(1).path("image_url").asString(""))
                .isEqualTo("data:image/jpeg;base64," + java.util.Base64.getEncoder().encodeToString(jpeg));
        assertThat(provider.responsesAsked().get(0).path("reasoning").path("effort").asString("")).isEqualTo("low");
    }

    @Test
    @DisplayName("con il ragionamento a none tutto resta su Chat Completions, com'era")
    void noneIsTheOldRoad() {
        responsesReply(round -> ANSWERS);
        assertThat(ask(client("none"), 3000).getResult().getOutput().getText()).isEqualTo("Senza ragionamento.");
        assertThat(provider.responsesAsked()).isEmpty();
    }

    @Test
    @DisplayName("una chiamata che chiede il suo livello (la chat, a low) lo ottiene; chi non lo chiede resta al livello di tutti")
    void aCallCanAskForItsOwnEffort() {
        responsesReply(round -> ANSWERS);
        client("medium").prompt()
                .options(org.springframework.ai.openai.OpenAiChatOptions.builder().maxTokens(3000).reasoningEffort("low"))
                .system("You are Myono.").user("Ciao").call().content();
        client("medium").prompt().options(ChatOptions.builder().maxTokens(3000)).system("You are Myono.").user("Ciao")
                .call().content();

        assertThat(provider.responsesAsked().get(0).path("reasoning").path("effort").asString("")).isEqualTo("low");
        assertThat(provider.responsesAsked().get(1).path("reasoning").path("effort").asString("")).as("senza richiesta: il livello di tutti")
                .isEqualTo("medium");
        assertThat(ModelParameters.askedEffort(org.springframework.ai.openai.OpenAiChatOptions.builder().reasoningEffort("none").build()))
                .as("un livello che la Responses API non ha, non conta").isNull();
    }

    /**
     * Una risposta senza il blocco {@code usage} è un uso vuoto, non zero token (revisione del 22/11): con lo zero il
     * registro scriveva una chiamata pagata che sui tetti non pesava niente; con l'uso vuoto lascia i token nulli e la riga
     * pesa la stima della sua corsia ({@code AiBudgetGuard.weighsItsEstimate}).
     */
    @Test
    @DisplayName("una risposta senza usage è un uso vuoto, non zero token")
    void anAnswerWithoutUsageIsNotZero() {
        ObjectMapper json = tools.jackson.databind.json.JsonMapper.builder().build();
        assertThat(ResponsesChatModel.usage(json.readTree("{}").path("usage")))
                .isInstanceOf(org.springframework.ai.chat.metadata.EmptyUsage.class);
        assertThat(ResponsesChatModel.usage(json.readTree("{\"usage\":{\"input_tokens\":12,\"output_tokens\":3}}")
                .path("usage")).getPromptTokens()).isEqualTo(12);
    }

    /**
     * La stima di un turno della chat in volo conta al più {@link BoundedToolRounds#MOST_ROUNDS} giri (revisione del
     * 22/11): con più giri i tetti prenoterebbero meno di quanto un turno spende, quindi l'applicazione non parte.
     */
    @Test
    @DisplayName("più giri di strumenti di quanti la stima di un turno ne conta: l'applicazione non parte")
    @SuppressWarnings("unchecked")
    void moreRoundsThanTheEstimateCountsStopTheStart() {
        org.springframework.beans.factory.ObjectProvider<org.springframework.ai.tool.resolution.ToolCallbackResolver> none =
                org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        org.springframework.beans.factory.ObjectProvider<
                org.springframework.ai.tool.execution.ToolExecutionExceptionProcessor> noExceptions =
                org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        org.springframework.beans.factory.ObjectProvider<io.micrometer.observation.ObservationRegistry> noObservations =
                org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        AiConfig config = new AiConfig();
        assertThat(config.toolCallingManager(none, noExceptions, noObservations, BoundedToolRounds.MOST_ROUNDS))
                .isNotNull();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> config.toolCallingManager(none, noExceptions,
                noObservations, BoundedToolRounds.MOST_ROUNDS + 1))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("app.ai.max-tool-rounds");
    }
}
