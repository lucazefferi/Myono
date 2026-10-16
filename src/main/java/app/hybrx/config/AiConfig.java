package app.hybrx.config;

import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryProperties;
import org.springframework.retry.RetryContext;
import org.springframework.retry.backoff.ExponentialBackOffPolicy;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;

import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.tool.execution.ToolExecutionExceptionProcessor;
import org.springframework.ai.tool.resolution.ToolCallbackResolver;
import org.springframework.beans.factory.annotation.Value;

import app.hybrx.service.BoundedToolRounds;
import app.hybrx.service.CoachClient;
import app.hybrx.service.UnnamedMedicines;
import app.hybrx.service.AiCoachToolCatalog;

/**
 * Wires the coach's model client (spec §9.2).
 *
 * <p>Without an API key there is no chat model, and so no client. The application still starts and
 * every other feature works — the chat simply reports the coach unavailable. That matters for local
 * development, for tests, and for the day a key is rotated badly.
 */
@Configuration
// The retry properties as a bean of their own, and not only through Spring AI's auto-configuration:
// the retry template below reads them, and a context without that auto-configuration still starts.
@org.springframework.boot.context.properties.EnableConfigurationProperties(SpringAiRetryProperties.class)
public class AiConfig {

    /** How long to wait for api.openai.com to accept the connection at all. */
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /**
     * How long to wait for bytes once connected. Sixty seconds fits the longest answer this
     * application asks for - {@code DietVisionService} at six thousand tokens - with room, and it
     * is the number that decides how long a hung provider can hold one of the twenty call permits:
     * once, because a timeout is not retried ({@link #modelRetries}). It was, and the sixty seconds
     * were a hundred and twenty-one, measured (scan S-134).
     */
    static final Duration READ_TIMEOUT = Duration.ofSeconds(60);

    /**
     * Lo stesso, per una chiamata che ragiona (DA-FARE §34, 16/10): a {@code medium} il modello pensa prima di scrivere, e
     * una domanda della chat con due giri di strumenti può passare il minuto. Il doppio, e non di più: è anche quanto una
     * chiamata appesa tiene uno dei venti permessi.
     */
    static final Duration REASONING_READ_TIMEOUT = Duration.ofSeconds(120);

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

    /**
     * The retries of every call to the model: Spring AI's, minus the read timeout.
     *
     * <p>Spring AI retries {@code TransientAiException} and {@code ResourceAccessException}, and a
     * read timeout is the second: a hung provider held a call permit and the athlete for two full
     * timeouts, a hundred and twenty-one seconds measured, during exactly the incident in which
     * permits run out (scan S-134). A hang does not end by asking again. What a second attempt can
     * fix - a 503, a 429, a connection refused - is still retried, with the same attempts and back-off
     * as {@code spring.ai.retry.*}; this bean takes the place of the auto-configured one, which backs
     * off when one exists.
     */
    @Bean
    RetryTemplate retryTemplate(SpringAiRetryProperties properties) {
        return modelRetries(properties);
    }

    static RetryTemplate modelRetries(SpringAiRetryProperties properties) {
        SimpleRetryPolicy policy = new SimpleRetryPolicy(properties.getMaxAttempts(),
                Map.of(TransientAiException.class, true, ResourceAccessException.class, true), true) {
            @Override
            public boolean canRetry(RetryContext context) {
                return !isReadTimeout(context.getLastThrowable()) && super.canRetry(context);
            }
        };
        ExponentialBackOffPolicy backOff = new ExponentialBackOffPolicy();
        backOff.setInitialInterval(properties.getBackoff().getInitialInterval().toMillis());
        backOff.setMultiplier(properties.getBackoff().getMultiplier());
        backOff.setMaxInterval(properties.getBackoff().getMaxInterval().toMillis());
        RetryTemplate retries = new RetryTemplate();
        retries.setRetryPolicy(policy);
        retries.setBackOffPolicy(backOff);
        return retries;
    }

    /** A timeout waiting for the answer, anywhere in the chain; a connect timeout is not one. */
    private static boolean isReadTimeout(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if ((cause instanceof HttpTimeoutException && !(cause instanceof HttpConnectTimeoutException))
                    || cause instanceof SocketTimeoutException) {
                return true;
            }
        }
        return false;
    }

    /** The factory the customizer installs, reachable without a context so a test can inspect it. */
    static JdkClientHttpRequestFactory aiRequestFactory() {
        return aiRequestFactory(READ_TIMEOUT);
    }

    static JdkClientHttpRequestFactory aiRequestFactory(Duration readTimeout) {
        // The JDK factory has no connect-timeout setter: that knob lives on the HttpClient.
        HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(client);
        requests.setReadTimeout(readTimeout);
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
     *
     * <p>The model goes through {@link ModelParameters} first, so that both clients ask it in the
     * parameters it accepts: {@code gpt-6-luna} wants them otherwise than {@code gpt-4.1-mini}.
     */
    @Bean
    CoachClient coachClient(ObjectProvider<ChatModel> chatModel, AiCoachToolCatalog toolCatalog,
            BoundedToolRounds toolRounds, SpringAiRetryProperties retryProperties,
            ObjectProvider<com.fasterxml.jackson.databind.ObjectMapper> json,
            @Value("${app.ai.reasoning:none}") String reasoning,
            @Value("${spring.ai.openai.api-key:}") String apiKey,
            @Value("${spring.ai.openai.base-url:https://api.openai.com}") String baseUrl) {
        ChatModel model = ModelParameters.fitted(chatModel.getIfAvailable(),
                responses(reasoning, apiKey, baseUrl, toolRounds, retryProperties, json.getIfAvailable()));
        if (model == null) {
            return new CoachClient(null, null);
        }
        // The athlete's words reach every call with their medicines unnamed (scan S-104): here, on
        // the two clients, so that no surface has to remember it.
        return new CoachClient(
                ChatClient.builder(model).defaultTools(toolCatalog)
                        .defaultAdvisors(new UnnamedMedicines()).build(),
                ChatClient.builder(model).defaultAdvisors(new UnnamedMedicines()).build());
    }

    /**
     * La strada della Responses API per le chiamate che ragionano (DA-FARE §34, 16/10), o null quando il ragionamento è
     * spento o manca la chiave: la stessa chiave e lo stesso indirizzo del modello, l'attesa più lunga
     * ({@link #REASONING_READ_TIMEOUT}), gli stessi ritentativi e lo stesso giro di strumenti con il suo tetto.
     */
    static ModelParameters.Reasoning responses(String effort, String apiKey, String baseUrl,
            BoundedToolRounds toolRounds, SpringAiRetryProperties retryProperties,
            com.fasterxml.jackson.databind.ObjectMapper json) {
        String level = effort == null ? "" : effort.strip().toLowerCase(java.util.Locale.ROOT);
        if (!ModelParameters.EFFORTS.contains(level) || apiKey == null || apiKey.isBlank()) {
            return null;
        }
        org.springframework.web.client.RestClient http = org.springframework.web.client.RestClient.builder()
                .requestFactory(aiRequestFactory(REASONING_READ_TIMEOUT))
                .baseUrl(baseUrl)
                .defaultHeader(org.springframework.http.HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .build();
        return new ModelParameters.Reasoning(level, http, modelRetries(retryProperties), toolRounds,
                json != null ? json : new com.fasterxml.jackson.databind.ObjectMapper());
    }

    /**
     * The loop that executes the model's tool calls, with a ceiling on how many rounds one turn may
     * ask for. See {@link BoundedToolRounds} for the two things the framework's own loop does not do.
     *
     * <p>Declaring this bean is what puts it in the path: Spring AI's {@code ToolCallingManager}
     * is auto-configured only when the context has none, so one of ours takes its place everywhere
     * - the chat client, and any other model call that ever gains tools. The delegate is built from
     * the same collaborators the auto-configuration would have given its own, so nothing about
     * resolution, error handling or observation changes; only the ceiling and the counting are
     * added. Each is optional so that a slice test holding nothing but this configuration still
     * starts.
     */
    @Bean
    BoundedToolRounds toolCallingManager(
            ObjectProvider<ToolCallbackResolver> resolvers,
            ObjectProvider<ToolExecutionExceptionProcessor> exceptions,
            ObjectProvider<ObservationRegistry> observations,
            @Value("${app.ai.max-tool-rounds:5}") int maxRounds) {
        var delegate = ToolCallingManager.builder();
        resolvers.ifAvailable(delegate::toolCallbackResolver);
        exceptions.ifAvailable(delegate::toolExecutionExceptionProcessor);
        observations.ifAvailable(delegate::observationRegistry);
        return new BoundedToolRounds(delegate.build(), maxRounds);
    }
}
