package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryProperties;

import app.myono.service.BoundedToolRounds;
import app.myono.service.CoachTools;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * Il credito del fornitore finito non si chiede di nuovo, e si dice una volta (14/11, {@link ProviderCredit}).
 *
 * <p>OpenAI risponde 429 con {@code insufficient_quota} quando il credito finisce: lo stesso stato del ritmo troppo alto.
 * La strada della Responses API lo prendeva per passeggero e chiedeva una seconda volta, e nessuna riga del registro diceva
 * che il conto era vuoto: si vedeva solo il coach «non disponibile», risposta dopo risposta. Provato sulle due strade con
 * un fornitore finto vero, come {@link AHungProviderIsNotAskedTwiceTest}.
 */
class AnExhaustedCreditIsNotAskedAgainTest {

    /** Il corpo che OpenAI manda quando il credito è finito. */
    private static final String NO_CREDIT = """
            {"error":{"message":"You exceeded your current quota, please check your plan and billing details.",
             "type":"insufficient_quota","param":null,"code":"insufficient_quota"}}""";

    private final FakeProvider provider = new FakeProvider();
    private final Logger security = (Logger) LoggerFactory.getLogger("SECURITY");
    private final ListAppender<ILoggingEvent> lines = new ListAppender<>();

    @BeforeEach
    void listen() {
        lines.start();
        security.addAppender(lines);
    }

    @AfterEach
    void stop() {
        security.detachAppender(lines);
        lines.stop();
        provider.close();
    }

    private static SpringAiRetryProperties properties() {
        SpringAiRetryProperties properties = new SpringAiRetryProperties();
        properties.setMaxAttempts(2);
        properties.getBackoff().setInitialInterval(Duration.ofMillis(1));
        properties.getBackoff().setMaxInterval(Duration.ofMillis(2));
        return properties;
    }

    private List<String> creditLines() {
        return lines.list.stream().filter(line -> line.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage).filter(line -> line.contains("credito del fornitore finito"))
                .toList();
    }

    @Test
    @DisplayName("l'SDK: il 429 del credito si chiede una volta per chiamata, e la riga è una sola per finestra")
    void theSdkSaysItOnce() {
        provider.completions(round -> new FakeProvider.Reply(429, NO_CREDIT, Duration.ZERO));
        SpringAiRetryProperties retry = properties();
        ModelCallLimits limits = new ModelCallLimits(AiConfig.CONNECT_TIMEOUT, Duration.ofSeconds(5),
                retry.getMaxAttempts(), retry.getBackoff().getInitialInterval(), retry.getBackoff().getMultiplier(),
                retry.getBackoff().getMaxInterval(), new ProviderCredit());
        OpenAiChatModel model = provider.model("gpt-4.1-mini", builder -> builder.interceptor(limits));

        assertThatThrownBy(() -> model.call(new Prompt("x"))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> model.call(new Prompt("y"))).isInstanceOf(RuntimeException.class);

        assertThat(provider.completionsAsked()).as("una richiesta per chiamata, nessun secondo tentativo").hasSize(2);
        assertThat(creditLines()).as("una riga per finestra, non una per chiamata").hasSize(1);
    }

    @Test
    @DisplayName("la Responses API: il 429 del credito non si ritenta, e non si rifà dalla strada di prima")
    void theResponsesApiDoesNotRetryIt() {
        provider.responses(round -> new FakeProvider.Reply(429, NO_CREDIT, Duration.ZERO));
        BoundedToolRounds tools = new BoundedToolRounds(ToolCallingManager.builder().build(), 5);
        OpenAiChatModel openAi = provider.model("gpt-6-luna", new AiConfig().aiHttpLimits(properties()));
        ChatModel model = ModelParameters.fitted(openAi, AiConfig.responses("medium", "test-key", provider.base(), tools,
                properties(), app.myono.TestJson.mapper()));
        ChatClient client = ChatClient.builder(model).defaultAdvisors(AiConfig.toolLoop(tools)).build();

        assertThatThrownBy(() -> client.prompt().options(ChatOptions.builder().maxTokens(3000)).user("Come va?")
                .toolContext(Map.of(CoachTools.USER_ID_KEY, UUID.randomUUID(), CoachTools.TURN_KEY, UUID.randomUUID()))
                .call().chatResponse())
                .isInstanceOf(ProviderCredit.Exhausted.class);

        assertThat(provider.responsesAsked()).as("chiesto una volta, non due").hasSize(1);
        assertThat(provider.completionsAsked()).as("niente dalla strada senza ragionamento").isEmpty();
    }

    @Test
    @DisplayName("il ritentativo non ritenta il credito finito, nemmeno detto come un errore passeggero")
    void theOneRuleSaysNo() {
        assertThat(AiConfig.worthAnotherTry(new TransientAiException("Responses API 429: " + NO_CREDIT))).isFalse();
        assertThat(AiConfig.worthAnotherTry(new ProviderCredit.Exhausted("Responses API 429"))).isFalse();
        assertThat(AiConfig.worthAnotherTry(new TransientAiException("Responses API 429: rate_limit_exceeded")))
                .as("il ritmo troppo alto resta passeggero").isTrue();
        assertThat(ProviderCredit.exhausted(400, "{\"error\":{\"code\":\"billing_hard_limit_reached\"}}")).isTrue();
        assertThat(ProviderCredit.exhausted(429, "{\"error\":{\"code\":\"rate_limit_exceeded\"}}")).isFalse();
        assertThat(ProviderCredit.exhausted(200, NO_CREDIT)).as("una risposta riuscita non è un errore").isFalse();
    }
}
