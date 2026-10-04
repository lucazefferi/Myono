package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.repository.AiCallRepository;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.service.AiBudgetGuard;
import app.hybrx.service.AiMetrics;
import app.hybrx.util.IdGenerator;
import app.hybrx.util.RateLimiter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/**
 * <b>Dopo ogni azione dell'AI, quanti token ha usato, a schermo</b> (04/10, Luca: <i>«ad ogni azione compiuta
 * da ai devi mostrare quanti token sono stati consumati a schermo»</i> - per tutti, «a scopo di debug per
 * ora»). Un posto solo per ogni superficie, che legge quello che la richiesta ha speso e lo porta per la
 * strada della risposta: uno scambio HTMX nell'intestazione {@code HX-Trigger}, con le due righe già scritte
 * nella lingua dell'atleta; un redirect nel flash; una pagina intera nel modello. Spento con
 * {@code APP_AI_SHOW_TOKENS=false}, e niente quando l'azione non ha chiamato il modello.
 */
class AiTokensOnScreenTest {

    private static final AiBudgetGuard.Tokens SPENT = new AiBudgetGuard.Tokens(1_610, 230);

    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/chat/messages");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void reset() {
        AiBudgetGuard.stopCountingTokens();
        LocaleContextHolder.resetLocaleContext();
    }

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return messages;
    }

    /**
     * La richiesta comincia ({@code preHandle} apre il conto) e spende questi token, passando dalla porta
     * vera ({@code recordSpend}).
     */
    private void spent(AiBudgetGuard.Tokens tokens) {
        new AiTokensOnScreen(true, messages()).preHandle(request, response, null);
        request.setAttribute(DispatcherServlet.OUTPUT_FLASH_MAP_ATTRIBUTE, new FlashMap());
        AiBudgetGuard guard = new AiBudgetGuard(mock(AiCallRepository.class), new RateLimiter(), new IdGenerator(),
                new AiMetrics(new SimpleMeterRegistry()), null, mock(UserAccountRepository.class),
                "", 100, 10, 10, 10, 10, 10, 10, 1000, 20, 0, 30);
        guard.recordSpend(UUID.randomUUID(), new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))),
                ChatResponseMetadata.builder().usage(new DefaultUsage(tokens.input(), tokens.output())).model("m").build()));
    }

    private JsonNode trigger() throws Exception {
        String header = response.getHeader("HX-Trigger");
        assertThat(header).as("un'intestazione e' ASCII: «·» e gli accenti viaggiano come \\u").isNotNull()
                .matches("\\p{ASCII}*");
        return new ObjectMapper().readTree(header).get("hybrxTokens");
    }

    @Test
    @DisplayName("uno scambio HTMX: le due righe in italiano nell'intestazione HX-Trigger")
    void anHtmxSwapCarriesItInTheTrigger() throws Exception {
        spent(SPENT);
        request.addHeader("HX-Request", "true");
        LocaleContextHolder.setLocale(Locale.ITALIAN);

        new AiTokensOnScreen(true, messages()).postHandle(request, response, null,
                new ModelAndView("fragments/chat-messages :: threadRefresh"));

        JsonNode tokens = trigger();
        assertThat(tokens.get("total").asText()).isEqualTo("Questa azione: 1.840 token");
        assertThat(tokens.get("split").asText()).isEqualTo("1.610 in · 230 out");
    }

    @Test
    @DisplayName("in inglese il plurale dal pacchetto: «1 token», «1,840 tokens»")
    void englishCountsWithAChoice() throws Exception {
        spent(SPENT);
        request.addHeader("HX-Request", "true");
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        AiTokensOnScreen screen = new AiTokensOnScreen(true, messages());

        screen.postHandle(request, response, null, new ModelAndView("x :: y"));

        assertThat(trigger().get("total").asText()).isEqualTo("This action: 1,840 tokens");
        assertThat(new ObjectMapper().readTree(screen.trigger(new AiBudgetGuard.Tokens(1, 0)))
                .get("hybrxTokens").get("total").asText()).isEqualTo("This action: 1 token");
    }

    @Test
    @DisplayName("un redirect lo porta nel flash, una pagina intera nel modello")
    void aRedirectAndAWholePage() {
        spent(SPENT);
        new AiTokensOnScreen(true, messages()).postHandle(request, response, null, new ModelAndView("redirect:/diet"));
        FlashMap flash = (FlashMap) request.getAttribute(DispatcherServlet.OUTPUT_FLASH_MAP_ATTRIBUTE);
        assertThat((java.util.Map<String, Object>) flash).containsEntry(AiTokensOnScreen.SPENT, SPENT);

        ModelAndView page = new ModelAndView("training/weekly");
        new AiTokensOnScreen(true, messages()).postHandle(request, new MockHttpServletResponse(), null, page);
        assertThat(page.getModel()).containsEntry(AiTokensOnScreen.SPENT, SPENT);
    }

    @Test
    @DisplayName("spento, o senza una chiamata al modello, niente")
    void offOrNothingSpent() {
        request.addHeader("HX-Request", "true");
        AiTokensOnScreen screen = new AiTokensOnScreen(true, messages());
        screen.preHandle(request, response, null);
        screen.postHandle(request, response, null, new ModelAndView("x :: y"));
        assertThat(response.getHeader("HX-Trigger")).as("nessuna chiamata").isNull();

        spent(SPENT);
        new AiTokensOnScreen(false, messages()).postHandle(request, response, null, new ModelAndView("x :: y"));
        assertThat(response.getHeader("HX-Trigger")).as("spento").isNull();
    }

    @Test
    @DisplayName("un HX-Trigger che il gestore ha già messo non si sovrascrive")
    void aTriggerAlreadySetStays() {
        spent(SPENT);
        request.addHeader("HX-Request", "true");
        response.setHeader("HX-Trigger", "{\"other\":true}");

        new AiTokensOnScreen(true, messages()).postHandle(request, response, null, new ModelAndView("x :: y"));

        assertThat(response.getHeader("HX-Trigger")).isEqualTo("{\"other\":true}");
    }

    @Test
    @DisplayName("finita la richiesta il conto si chiude: il thread torna al pool senza il suo numero")
    void theCountEndsWithTheRequest() {
        spent(SPENT);
        assertThat(AiBudgetGuard.tokensCounted()).isEqualTo(SPENT);

        new AiTokensOnScreen(true, messages()).afterCompletion(request, response, null, null);

        assertThat(AiBudgetGuard.tokensCounted()).isEqualTo(AiBudgetGuard.Tokens.NONE);
    }

    /**
     * Il legame fra i due file, sui due lati: il server manda l'evento {@code hybrxTokens} e la pagina ha il
     * vassoio {@code #ai-tokens}; lo script ascolta quell'evento e scrive in quel vassoio.
     */
    @Test
    @DisplayName("l'evento e il vassoio hanno lo stesso nome nel server, nel layout e nello script")
    void theEventAndTheTrayMatch() throws Exception {
        String script = Files.readString(Path.of("src/main/resources/static/js/app.js"));
        String tray = Files.readString(Path.of("src/main/resources/templates/fragments/ai-tokens.html"));
        String layout = Files.readString(Path.of("src/main/resources/templates/layout.html"));

        assertThat(script).contains("document.addEventListener('" + AiTokensOnScreen.EVENT + "'")
                .contains("document.getElementById('ai-tokens')");
        assertThat(tray).contains("th:fragment=\"tray\"").contains("id=\"ai-tokens\"")
                .contains("${" + AiTokensOnScreen.SPENT + " != null}");
        assertThat(layout).contains("~{fragments/ai-tokens :: tray}");
    }
}
