package app.hybrx.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;

import app.hybrx.service.CoachClient;

/**
 * Che ogni modello riceva i parametri che accetta: gpt-6-luna con {@code max_completion_tokens} e il
 * ragionamento {@code none}, gpt-4.1-mini come prima (DECISIONI 2026-10-05 (18)).
 *
 * <p>Sulla richiesta vera: un {@code OpenAiChatModel} di Spring AI, con i default di
 * {@code application.properties}, che parla a un server finto, e il corpo letto come arriva a OpenAI. Il
 * difetto che la prova tiene lontano non si vede da un oggetto di parametri: Spring AI unisce quelli della
 * chiamata ai default, e un {@code max_tokens} di default rientrava accanto al {@code max_completion_tokens}
 * della chiamata. Il modello vero non si chiama da qui: la chiave non c'è.
 */
class TheModelIsAskedInParametersItAcceptsTest {

    private static final String ANSWER = """
            {"id": "chatcmpl-1", "object": "chat.completion", "created": 1759600000,
             "model": "gpt-6-luna-2026-09-22",
             "choices": [{"index": 0, "message": {"role": "assistant", "content": "ok"}, "finish_reason": "stop"}],
             "usage": {"prompt_tokens": 12, "completion_tokens": 1, "total_tokens": 13}}""";

    @Test
    @DisplayName("gpt-6-luna: il tetto della chiamata esce come max_completion_tokens, con il ragionamento none e la temperatura")
    void theNewModelIsAskedWithoutReasoning() {
        Wire wire = new Wire("gpt-6-luna");
        wire.expect()
                .andExpect(jsonPath("$.model").value("gpt-6-luna"))
                .andExpect(jsonPath("$.reasoning_effort").value("none"))
                .andExpect(jsonPath("$.max_completion_tokens").value(5))
                .andExpect(jsonPath("$.max_tokens").doesNotExist())
                .andExpect(jsonPath("$.temperature").value(0.0))
                .andRespond(withSuccess(ANSWER, MediaType.APPLICATION_JSON));

        // Come il secondo controllo: una parola, temperatura zero.
        String answer = ChatClient.builder(ModelParameters.fitted(wire.model)).build().prompt().user("x")
                .options(ChatOptions.builder().maxTokens(5).temperature(0.0).build()).call().content();

        assertThat(answer).isEqualTo("ok");
        wire.server.verify();
    }

    @Test
    @DisplayName("gpt-6-luna: una chiamata senza parametri suoi prende i default, scritti allo stesso modo")
    void aCallWithoutItsOwnParametersTakesTheDefaults() {
        Wire wire = new Wire("gpt-6-luna");
        wire.expect()
                .andExpect(jsonPath("$.reasoning_effort").value("none"))
                .andExpect(jsonPath("$.max_completion_tokens").value(700))
                .andExpect(jsonPath("$.max_tokens").doesNotExist())
                .andExpect(jsonPath("$.temperature").value(0.3))
                .andRespond(withSuccess(ANSWER, MediaType.APPLICATION_JSON));

        ChatClient.builder(ModelParameters.fitted(wire.model)).build().prompt().user("x").call().content();

        wire.server.verify();
    }

    /**
     * La chat, con il client che costruisce {@code AiConfig}: gli strumenti del coach partono insieme al
     * ragionamento {@code none}, l'unico a cui gpt-6-luna li accetta su Chat Completions.
     */
    @Test
    @DisplayName("la chat, attraverso AiConfig: gpt-6-luna riceve gli strumenti con il ragionamento none")
    void theChatKeepsItsTools() {
        Wire wire = new Wire("gpt-6-luna");
        wire.expect()
                .andExpect(jsonPath("$.tools").isNotEmpty())
                .andExpect(jsonPath("$.reasoning_effort").value("none"))
                .andExpect(jsonPath("$.max_completion_tokens").value(1400))
                .andExpect(jsonPath("$.max_tokens").doesNotExist())
                .andExpect(jsonPath("$.temperature").value(0.3))
                .andRespond(withSuccess(ANSWER, MediaType.APPLICATION_JSON));

        new ApplicationContextRunner()
                .withUserConfiguration(AiConfig.class, AiConfigTest.StubTools.class)
                .withBean(ChatModel.class, () -> wire.model)
                .run(context -> context.getBean(CoachClient.class).get().orElseThrow().prompt()
                        .user("come va la settimana?").options(ChatOptions.builder().maxTokens(1400).build())
                        .call().content());

        wire.server.verify();
    }

    @Test
    @DisplayName("gpt-4.1-mini: il modello esce com'era, e la richiesta è quella di prima")
    void theModelOfBeforeIsLeftAlone() {
        Wire wire = new Wire("gpt-4.1-mini");
        assertThat(ModelParameters.fitted(wire.model)).isSameAs(wire.model);
        wire.expect()
                .andExpect(jsonPath("$.max_tokens").value(1400))
                .andExpect(jsonPath("$.max_completion_tokens").doesNotExist())
                .andExpect(jsonPath("$.reasoning_effort").doesNotExist())
                .andExpect(jsonPath("$.temperature").value(0.3))
                .andRespond(withSuccess(ANSWER, MediaType.APPLICATION_JSON));

        ChatClient.builder(ModelParameters.fitted(wire.model)).build().prompt().user("x")
                .options(ChatOptions.builder().maxTokens(1400).build()).call().content();

        wire.server.verify();
    }

    @Test
    @DisplayName("chi ragiona: dalla famiglia gpt-5 in poi e la serie o; gpt-4 e gpt-3.5 no")
    void whoReasons() {
        assertThat(ModelParameters.reasons("gpt-6-luna")).isTrue();
        assertThat(ModelParameters.reasons("gpt-6-luna-2026-09-22")).isTrue();
        assertThat(ModelParameters.reasons("gpt-5-mini")).isTrue();
        assertThat(ModelParameters.reasons("o4-mini")).isTrue();
        assertThat(ModelParameters.reasons("gpt-4.1-mini")).isFalse();
        assertThat(ModelParameters.reasons("gpt-4.1-mini-2025-04-14")).isFalse();
        assertThat(ModelParameters.reasons("gpt-4o-mini")).isFalse();
        assertThat(ModelParameters.reasons("gpt-3.5-turbo")).isFalse();
    }

    /**
     * Un {@code OpenAiChatModel} vero, con i default di {@code application.properties} (temperatura 0,3,
     * 700 token), e il server finto a cui parla.
     */
    private static final class Wire {

        final MockRestServiceServer server;
        final OpenAiChatModel model;

        Wire(String modelName) {
            RestClient.Builder rest = RestClient.builder();
            server = MockRestServiceServer.bindTo(rest).build();
            OpenAiApi api = OpenAiApi.builder().baseUrl("https://api.openai.test").apiKey("test")
                    .restClientBuilder(rest).build();
            model = OpenAiChatModel.builder().openAiApi(api)
                    .defaultOptions(OpenAiChatOptions.builder().model(modelName).temperature(0.3).maxTokens(700).build())
                    .build();
        }

        ResponseActions expect() {
            return server.expect(requestTo("https://api.openai.test/v1/chat/completions"));
        }
    }
}
