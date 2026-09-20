package app.hybrx.config;

import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;

import app.hybrx.service.CoachClient;
import app.hybrx.service.AiCoachToolCatalog;

/**
 * Wires the coach's model client (spec §9.2).
 *
 * <p>Without an API key there is no chat model, and so no client. The application still starts and
 * every other feature works — the chat simply reports the coach unavailable. That matters for local
 * development, for tests, and for the day a key is rotated badly.
 */
@Configuration
public class AiConfig {

    /** How long to wait for api.openai.com to accept the connection at all. */
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /**
     * How long to wait for bytes once connected. Sixty seconds fits the longest answer this
     * application asks for - {@code DietVisionService} at six thousand tokens - with room, and it
     * is the number that decides how long a hung provider can hold one of the twenty call permits.
     */
    static final Duration READ_TIMEOUT = Duration.ofSeconds(60);

    /**
     * Timeouts on the HTTP client the model is called through, which it had none of.
     *
     * <p>Strava's client has had explicit connect and read timeouts from the start; the OpenAI one
     * was built by Spring AI on Boot's default {@code RestClient.Builder}, which sets neither.
     * Security audit of September 2026 (A-4): a connection that is accepted and never answered -
     * a blackhole, a middlebox, a degraded provider - blocks {@code call()} for ever, and the
     * {@code finally} that releases the concurrency permit is never reached. Twenty of those and
     * every AI feature answers "busy" until somebody restarts the process, with nothing in the log
     * to say why. The retry policy cannot help: a hang is not a failure, so nothing is retried.
     *
     * <p>A customizer rather than {@code spring.http.client.*} properties, so the numbers sit
     * beside the reasons and {@code TheCoachDoesNotHangTest} can build the same factory and read
     * them back. Spring AI's {@code OpenAiChatAutoConfiguration} takes Boot's
     * {@code RestClient.Builder} through an {@code ObjectProvider}, and Boot applies every
     * {@code RestClientCustomizer} to that builder; Strava builds its own and is untouched.
     */
    @Bean
    RestClientCustomizer aiHttpTimeouts() {
        return builder -> builder.requestFactory(aiRequestFactory());
    }

    /** The factory the customizer installs, reachable without a context so a test can inspect it. */
    static JdkClientHttpRequestFactory aiRequestFactory() {
        // The JDK factory has no connect-timeout setter: that knob lives on the HttpClient.
        HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
        requests.setReadTimeout(READ_TIMEOUT);
        return requests;
    }

    /**
     * Builds the client the coach talks through.
     *
     * <p>The reviewed tool catalogue is attached here, once, so no caller can accidentally offer
     * the model a different set of capabilities. In particular the application may contain methods
     * for editing or resolving notes, but only {@link AiCoachToolCatalog} is exposed to the model.
     *
     * <p>The model arrives through an {@link ObjectProvider} rather than as a direct parameter
     * guarded by {@code @ConditionalOnBean}. That annotation is only reliable inside
     * auto-configuration classes; here it was evaluated while user configuration was being
     * processed, before Spring AI had registered the model, so it always saw nothing and this bean
     * was never created. A valid API key and a healthy {@code OpenAiChatModel} in the context still
     * produced a coach that answered "not available right now" — see {@link CoachClient}. An
     * ObjectProvider is resolved when this method runs, by which point every bean definition
     * exists, so the answer is simply correct.
     *
     * <p>Two clients over the same model: one with the tools, one without. See
     * {@link CoachClient#withoutTools()} for why a one-shot analysis should not be offered a tool
     * catalogue it can spend money exploring.
     */
    @Bean
    CoachClient coachClient(ObjectProvider<ChatModel> chatModel, AiCoachToolCatalog toolCatalog) {
        ChatModel model = chatModel.getIfAvailable();
        if (model == null) {
            return new CoachClient(null, null);
        }
        return new CoachClient(
                ChatClient.builder(model).defaultTools(toolCatalog).build(),
                ChatClient.builder(model).build());
    }
}
