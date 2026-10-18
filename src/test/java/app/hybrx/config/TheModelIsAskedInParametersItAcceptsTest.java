package app.hybrx.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import tools.jackson.databind.JsonNode;

import app.hybrx.service.CoachClient;

/**
 * Che ogni modello riceva i parametri che accetta: gpt-6-luna con {@code max_completion_tokens} e il
 * ragionamento {@code none}, gpt-4.1-mini come prima (DECISIONI 2026-10-05 (18)).
 *
 * <p>Sulla richiesta vera: un {@code OpenAiChatModel} di Spring AI, con i default di
 * {@code application.properties}, che parla a un server finto in locale ({@link FakeProvider}), e il corpo letto
 * come arriva a OpenAI. Il
 * difetto che la prova tiene lontano non si vede da un oggetto di parametri: Spring AI unisce quelli della
 * chiamata ai default, e un {@code max_tokens} di default rientrava accanto al {@code max_completion_tokens}
 * della chiamata. Il modello vero non si chiama da qui: la chiave non c'è.
 */
class TheModelIsAskedInParametersItAcceptsTest {

    private final FakeProvider provider = new FakeProvider();

    @AfterEach
    void stop() {
        provider.close();
    }

    private OpenAiChatModel model(String name) {
        return provider.model(name, new AiConfig().aiHttpLimits(new SpringAiRetryProperties()));
    }

    private JsonNode asked() {
        assertThat(provider.completionsAsked()).hasSize(1);
        return provider.completionsAsked().get(0);
    }

    @Test
    @DisplayName("gpt-6-luna: il tetto della chiamata esce come max_completion_tokens, con il ragionamento none e la temperatura")
    void theNewModelIsAskedWithoutReasoning() {
        // Come il secondo controllo: una parola, temperatura zero.
        String answer = ChatClient.builder(ModelParameters.fitted(model("gpt-6-luna"))).build().prompt().user("x")
                .options(ChatOptions.builder().maxTokens(5).temperature(0.0)).call().content();

        assertThat(answer).isEqualTo("ok");
        JsonNode body = asked();
        assertThat(body.path("model").asString("")).isEqualTo("gpt-6-luna");
        assertThat(body.path("reasoning_effort").asString("")).isEqualTo("none");
        assertThat(body.path("max_completion_tokens").asInt(0)).isEqualTo(5);
        assertThat(body.has("max_tokens")).isFalse();
        assertThat(body.path("temperature").asDouble(-1)).isEqualTo(0.0);
    }

    @Test
    @DisplayName("gpt-6-luna: una chiamata senza parametri suoi prende i default, scritti allo stesso modo")
    void aCallWithoutItsOwnParametersTakesTheDefaults() {
        ChatClient.builder(ModelParameters.fitted(model("gpt-6-luna"))).build().prompt().user("x").call().content();

        JsonNode body = asked();
        assertThat(body.path("reasoning_effort").asString("")).isEqualTo("none");
        assertThat(body.path("max_completion_tokens").asInt(0)).isEqualTo(700);
        assertThat(body.has("max_tokens")).isFalse();
        assertThat(body.path("temperature").asDouble(-1)).isEqualTo(0.3);
    }

    /**
     * La chat, con il client che costruisce {@code AiConfig}: gli strumenti del coach partono insieme al
     * ragionamento {@code none}, l'unico a cui gpt-6-luna li accetta su Chat Completions.
     */
    @Test
    @DisplayName("la chat, attraverso AiConfig: gpt-6-luna riceve gli strumenti con il ragionamento none")
    void theChatKeepsItsTools() {
        OpenAiChatModel model = model("gpt-6-luna");
        new ApplicationContextRunner()
                .withUserConfiguration(AiConfig.class, AiConfigTest.StubTools.class)
                .withBean(ChatModel.class, () -> model)
                .run(context -> context.getBean(CoachClient.class).get().orElseThrow().prompt()
                        .user("come va la settimana?").options(ChatOptions.builder().maxTokens(1400))
                        .call().content());

        JsonNode body = asked();
        assertThat(body.path("tools").isEmpty()).isFalse();
        assertThat(body.path("reasoning_effort").asString("")).isEqualTo("none");
        assertThat(body.path("max_completion_tokens").asInt(0)).isEqualTo(1400);
        assertThat(body.has("max_tokens")).isFalse();
        assertThat(body.path("temperature").asDouble(-1)).isEqualTo(0.3);
    }

    @Test
    @DisplayName("gpt-4.1-mini: il modello esce com'era, e la richiesta è quella di prima")
    void theModelOfBeforeIsLeftAlone() {
        OpenAiChatModel model = model("gpt-4.1-mini");
        assertThat(ModelParameters.fitted(model)).isSameAs(model);

        ChatClient.builder(ModelParameters.fitted(model)).build().prompt().user("x")
                .options(ChatOptions.builder().maxTokens(1400)).call().content();

        JsonNode body = asked();
        assertThat(body.path("max_tokens").asInt(0)).isEqualTo(1400);
        assertThat(body.has("max_completion_tokens")).isFalse();
        assertThat(body.has("reasoning_effort")).isFalse();
        assertThat(body.path("temperature").asDouble(-1)).isEqualTo(0.3);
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
}
