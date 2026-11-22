package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import app.myono.repository.AiCallRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * Il tetto della piattaforma si annuncia: una riga {@code SECURITY} all'80% e una al 100%, una volta per finestra (14/11).
 *
 * <p>Fino ad allora la riga c'era solo al tetto, e una per ogni chiamata rifiutata: con il coach già spento per tutti,
 * centinaia di righe uguali in un'ora, e nessuna prima. Un allarme che arriva quando non c'è più niente da fare non è un
 * allarme, e uno ripetuto a ogni richiesta seppellisce le righe intorno.
 */
class ThePlatformCeilingWarnsOnceTest {

    private final AiCallRepository calls = mock(AiCallRepository.class);
    private final Logger security = (Logger) LoggerFactory.getLogger("SECURITY");
    private final ListAppender<ILoggingEvent> lines = new ListAppender<>();

    @BeforeEach
    void listen() {
        TestLedger.on(calls);
        lines.start();
        security.addAppender(lines);
    }

    @AfterEach
    void stop() {
        security.detachAppender(lines);
        lines.stop();
    }

    /** Cento chiamate e un milione di token al giorno per la piattaforma; per l'atleta niente che fermi prima. */
    private AiBudgetGuard guard() {
        return new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(), TestClocks.utc(),
                TestPlans.of(mock(UserAccountRepository.class), AdminAccounts.none()),
                TestCaps.same(1000, 1000, 1000, 0), TestCaps.monthly(calls),
                1000, 100, 50, 1_000_000, 30);
    }

    private List<String> warnings(String containing) {
        return lines.list.stream().filter(line -> line.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage).filter(line -> line.contains(containing)).toList();
    }

    @Test
    @DisplayName("le chiamate: una riga all'80%, una al 100%, e nessuna per i rifiuti dopo")
    void theCallsWarnOncePerThreshold() {
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString(), anyString()))
                .thenReturn(79L, 80L, 85L, 99L, 100L, 100L, 120L, 150L);
        AiBudgetGuard guard = guard();
        UUID athlete = UUID.randomUUID();

        for (int i = 0; i < 8; i++) {
            guard.reserve(athlete, "chat");
        }

        assertThat(warnings("calls past 80%")).as("una sola, alla prima volta sopra l'80%")
                .containsExactly("AI platform calls past 80% of the 24h ceiling: 80 of 100");
        assertThat(warnings("calls at the 24h ceiling")).as("una sola, e non una per ognuno dei quattro rifiuti")
                .containsExactly("AI platform calls at the 24h ceiling: 100 of 100, the coach is off for everybody");
    }

    @Test
    @DisplayName("i token: chi arriva al tetto in un colpo ha la riga del 100% sola, una volta")
    void theTokensWarnOnceToo() {
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString(), anyString())).thenReturn(0L);
        when(calls.tokensByFeatureSince(any(Instant.class), any(Instant.class)))
                .thenReturn(List.of(TestLedger.tokensOf("chat", 1_200_000, 0)));
        AiBudgetGuard guard = guard();

        for (int i = 0; i < 5; i++) {
            assertThat(guard.reserve(UUID.randomUUID(), "chat").refused()).isTrue();
        }

        assertThat(warnings("tokens")).containsExactly(
                "AI platform tokens at the 24h ceiling: 1200000 of 1000000, the coach is off for everybody");
    }

    @Test
    @DisplayName("e una nuova finestra si annuncia di nuovo")
    void aNewWindowWarnsAgain() {
        app.myono.util.OncePerWindow once = new app.myono.util.OncePerWindow(java.time.Duration.ofDays(1));
        Instant now = Instant.parse("2026-11-14T10:00:00Z");

        assertThat(once.firstSince("calls-80", now)).isTrue();
        assertThat(once.firstSince("calls-80", now.plusSeconds(3600))).isFalse();
        assertThat(once.firstSince("calls-100", now.plusSeconds(3600))).as("un'altra soglia, un'altra riga").isTrue();
        assertThat(once.firstSince("calls-80", now.plus(java.time.Duration.ofDays(1)))).isTrue();
    }
}
