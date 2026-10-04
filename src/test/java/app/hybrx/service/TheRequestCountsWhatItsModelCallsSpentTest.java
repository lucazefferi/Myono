package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import app.hybrx.repository.AiCallRepository;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.util.IdGenerator;
import app.hybrx.util.RateLimiter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/**
 * <b>Una richiesta sa quanti token hanno speso le sue chiamate al modello</b> (04/10, Luca: <i>«ad ogni
 * azione compiuta da ai devi mostrare quanti token sono stati consumati a schermo»</i>, «a scopo di debug
 * per ora»). Il registro {@code ai_calls} li ha tutti, ma nessuna riga dice di quale azione era: la somma la
 * tiene il thread della richiesta (aperta e chiusa dall'intercettore), e la scrive {@code recordSpend} - il punto da cui passa ogni chiamata, la risposta, il
 * secondo controllo, una riscrittura. Fuori da una richiesta (il lavoro dopo la risposta, su un altro thread)
 * non c'è niente da sommare, e non si rompe niente.
 */
class TheRequestCountsWhatItsModelCallsSpentTest {

    private final AiBudgetGuard guard = new AiBudgetGuard(
            mock(AiCallRepository.class), new RateLimiter(), new IdGenerator(),
            new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(), mock(UserAccountRepository.class),
            "", 100, 10, 10, 10, 10, 10, 10, 1000, 20, 0, 30);

    @AfterEach
    void noRequest() {
        AiBudgetGuard.stopCountingTokens();
    }

    /** Come fa l'intercettore all'inizio di una richiesta. */
    private static void inARequest() {
        AiBudgetGuard.startCountingTokens();
    }

    private static ChatResponse answered(int prompt, int completion) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))),
                ChatResponseMetadata.builder().usage(new DefaultUsage(prompt, completion)).model("m").build());
    }

    @Test
    @DisplayName("la risposta, il secondo controllo e i giri interrotti si sommano sulla richiesta")
    void everyCallOfTheRequestAddsUp() {
        inARequest();

        guard.recordSpend(UUID.randomUUID(), answered(1_600, 230));
        guard.recordSpend(UUID.randomUUID(), answered(410, 1));
        guard.recordRounds(UUID.randomUUID(), 900, 40);

        assertThat(AiBudgetGuard.tokensCounted()).isEqualTo(new AiBudgetGuard.Tokens(2_910, 271));
        assertThat(AiBudgetGuard.tokensCounted().total()).isEqualTo(3_181);
    }

    @Test
    @DisplayName("anche una chiamata senza riga nel registro: i token sono spesi lo stesso")
    void aCallWithNoRowStillCounts() {
        inARequest();

        guard.recordSpend(null, answered(500, 20));

        assertThat(AiBudgetGuard.tokensCounted()).isEqualTo(new AiBudgetGuard.Tokens(500, 20));
    }

    @Test
    @DisplayName("quello che una richiesta aveva già speso si toglie: un'azione conta da quando comincia")
    void anActionCountsFromWhereItStarts() {
        inARequest();
        guard.recordSpend(UUID.randomUUID(), answered(100, 10));
        AiBudgetGuard.Tokens before = AiBudgetGuard.tokensCounted();

        guard.recordSpend(UUID.randomUUID(), answered(1_000, 50));

        assertThat(AiBudgetGuard.tokensCounted().minus(before)).isEqualTo(new AiBudgetGuard.Tokens(1_000, 50));
    }

    @Test
    @DisplayName("fuori da una richiesta - un altro thread, la notte - niente si somma e niente si rompe")
    void outsideARequestNothingIsCounted() throws Exception {
        inARequest();
        guard.recordSpend(UUID.randomUUID(), answered(1_000, 50));

        AiBudgetGuard.Tokens elsewhere = CompletableFuture.supplyAsync(() -> {
            guard.recordSpend(UUID.randomUUID(), answered(7_000, 300));
            return AiBudgetGuard.tokensCounted();
        }).get();

        assertThat(elsewhere).isEqualTo(AiBudgetGuard.Tokens.NONE);
        assertThat(AiBudgetGuard.tokensCounted()).as("e la richiesta non prende i suoi")
                .isEqualTo(new AiBudgetGuard.Tokens(1_000, 50));
    }
}
