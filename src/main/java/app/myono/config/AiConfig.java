package app.myono.config;

import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Locale;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.http.okhttp.OpenAiHttpClientBuilderCustomizer;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryProperties;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;

import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.tool.execution.ToolExecutionExceptionProcessor;
import org.springframework.ai.tool.resolution.ToolCallbackResolver;
import org.springframework.beans.factory.annotation.Value;

import app.myono.service.BoundedToolRounds;
import app.myono.service.CoachClient;
import app.myono.service.UnnamedMedicines;
import app.myono.service.AiCoachToolCatalog;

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
     * chiamata appesa tiene uno dei venti permessi. Pubblico perché è anche la misura di un completamento in volo per il
     * guardiano ({@code AiBudgetGuard.IN_FLIGHT}, un turno intero della chat).
     */
    public static final Duration REASONING_READ_TIMEOUT = Duration.ofSeconds(120);

    /**
     * Timeouts on the HTTP client the model is called through, which it had none of.
     *
     * <p>The other HTTP clients here had explicit connect and read timeouts from the start; the OpenAI one
     * was built by Spring AI with none. Security audit of September 2026 (A-4): a connection that is
     * accepted and never answered - a blackhole, a middlebox, a degraded provider - blocks
     * {@code call()} for ever, and the {@code finally} that releases the concurrency permit is never
     * reached. Twenty of those and every AI feature answers "busy" until somebody restarts the process.
     *
     * <p>Since Spring AI 2 (18/10) the model is reached through OpenAI's SDK on OkHttp, so the limits
     * are an interceptor Spring AI puts on every call ({@link ModelCallLimits}), with the retries of a
     * single request: the SDK's own retry also repeats a read timeout, and is switched off
     * ({@code spring.ai.openai.max-retries=0}). The attempts and the back-off are those of
     * {@code spring.ai.retry.*}, as they were. Scan S-134 and {@link #worthAnotherTry}.
     */
    @Bean
    OpenAiHttpClientBuilderCustomizer aiHttpLimits(SpringAiRetryProperties properties) {
        return builder -> builder.interceptor(modelCallLimits(properties, READ_TIMEOUT));
    }

    static ModelCallLimits modelCallLimits(SpringAiRetryProperties properties, Duration readTimeout) {
        return new ModelCallLimits(CONNECT_TIMEOUT, readTimeout, properties.getMaxAttempts(),
                properties.getBackoff().getInitialInterval(), properties.getBackoff().getMultiplier(),
                properties.getBackoff().getMaxInterval(), ProviderCredit.SHARED);
    }

    /**
     * The retries of the calls that reason ({@link ResponsesChatModel}, through our own client): the same rule,
     * the same attempts and back-off. Spring Framework's own retry since Spring AI 2, which left spring-retry.
     * This bean also takes the place of the auto-configured one.
     */
    @Bean
    RetryTemplate retryTemplate(SpringAiRetryProperties properties) {
        return modelRetries(properties);
    }

    static RetryTemplate modelRetries(SpringAiRetryProperties properties) {
        return new RetryTemplate(RetryPolicy.builder()
                .maxRetries(Math.max(0, properties.getMaxAttempts() - 1))
                .delay(properties.getBackoff().getInitialInterval())
                .multiplier(properties.getBackoff().getMultiplier())
                .maxDelay(properties.getBackoff().getMaxInterval())
                .predicate(AiConfig::worthAnotherTry)
                .build());
    }

    /**
     * Whether a second attempt can fix what failed: a provider error, a connection refused or dropped, a connect
     * timeout - yes; a read timeout, anywhere in the chain - no, because a hang does not end by asking again (scan
     * S-134). One rule for both roads to the model: the SDK's (an {@link java.io.IOException} from OkHttp) and ours
     * (Spring's {@link ResourceAccessException}, and {@link TransientAiException} for a 5xx or a 429). And never the
     * provider's credit run out ({@link ProviderCredit}, 14/11): it is a 429 like a rate limit, and it was retried like
     * one, but it ends when somebody tops the account up, not when somebody asks again.
     */
    static boolean worthAnotherTry(Throwable failure) {
        if (ProviderCredit.exhausted(failure)) {
            return false;
        }
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (isReadTimeout(cause)) {
                return false;
            }
        }
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof TransientAiException || cause instanceof ResourceAccessException
                    || cause instanceof ConnectException || cause instanceof java.io.IOException) {
                return true;
            }
        }
        return false;
    }

    /**
     * A timeout waiting for the answer; a connect timeout is not one. The JDK's client says it by type, OkHttp by the
     * message of its {@link SocketTimeoutException} ("Connect timed out", "failed to connect ... after 5000ms"), and
     * its call timeout is an {@link InterruptedIOException}.
     */
    private static boolean isReadTimeout(Throwable cause) {
        if (cause instanceof HttpConnectTimeoutException) {
            return false;
        }
        if (cause instanceof HttpTimeoutException) {
            return true;
        }
        if (cause instanceof SocketTimeoutException) {
            String message = cause.getMessage() == null ? "" : cause.getMessage().toLowerCase(Locale.ROOT);
            return !message.contains("connect");
        }
        return cause instanceof InterruptedIOException;
    }

    /** The request factory of our own client to the model ({@link ResponsesChatModel}), with the same limits. */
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
            ObjectProvider<tools.jackson.databind.ObjectMapper> json,
            @Value("${app.ai.reasoning:none}") String reasoning,
            @Value("${spring.ai.openai.api-key:}") String apiKey,
            @Value("${spring.ai.openai.base-url:https://api.openai.com/v1}") String baseUrl) {
        ChatModel model = ModelParameters.fitted(chatModel.getIfAvailable(),
                responses(reasoning, apiKey, baseUrl, toolRounds, retryProperties, json.getIfAvailable()));
        if (model == null) {
            return new CoachClient(null, null);
        }
        // The athlete's words reach every call with their medicines unnamed (scan S-104): here, on
        // the two clients, so that no surface has to remember it.
        // The tool loop with its ceiling (BoundedToolRounds) on both clients: since Spring AI 2 (18/10) the tools run in
        // the chat client, not in the model, and a client without its own ToolCallingAdvisor gets one with a fresh
        // manager - no ceiling, no counting.
        return new CoachClient(
                ChatClient.builder(model).defaultTools(toolCatalog)
                        .defaultAdvisors(new UnnamedMedicines(), toolLoop(toolRounds)).build(),
                ChatClient.builder(model).defaultAdvisors(new UnnamedMedicines(), toolLoop(toolRounds)).build());
    }

    /** The chat client's tool loop, run by our manager: the ceiling and the counting of {@link BoundedToolRounds}. */
    static org.springframework.ai.chat.client.advisor.ToolCallingAdvisor toolLoop(BoundedToolRounds toolRounds) {
        return org.springframework.ai.chat.client.advisor.ToolCallingAdvisor.builder().toolCallingManager(toolRounds)
                .build();
    }

    /**
     * La strada della Responses API per le chiamate che ragionano (DA-FARE §34, 16/10), o null quando il ragionamento è
     * spento o manca la chiave: la stessa chiave e lo stesso indirizzo del modello, l'attesa più lunga
     * ({@link #REASONING_READ_TIMEOUT}), gli stessi ritentativi e lo stesso giro di strumenti con il suo tetto.
     */
    static ModelParameters.Reasoning responses(String effort, String apiKey, String baseUrl,
            BoundedToolRounds toolRounds, SpringAiRetryProperties retryProperties,
            tools.jackson.databind.ObjectMapper json) {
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
                json != null ? json : tools.jackson.databind.json.JsonMapper.builder().configureForJackson2().build());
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
        if (maxRounds > BoundedToolRounds.MOST_ROUNDS) {
            // La stima di un turno in volo (AiBudgetGuard.TOOL_TURN_COMPLETIONS) conta al più questi giri: con di più i
            // tetti lascerebbero passare turni più cari di quanto prenotano (revisione del 22/11).
            throw new IllegalStateException("app.ai.max-tool-rounds is " + maxRounds + ", above "
                    + BoundedToolRounds.MOST_ROUNDS + ", the most the estimate of a chat turn in flight counts");
        }
        return new BoundedToolRounds(delegate.build(), maxRounds);
    }
}
