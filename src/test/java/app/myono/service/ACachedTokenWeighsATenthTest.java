package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.repository.AiCallMoment;

/**
 * <b>Il freno giornaliero conta il consumo vero</b> (27/11). Ivan, tester, Pro: *«dopo due o tre quattro domande finisci
 * l'interazione e ti dice di aspettare un'ora»*, con 0,04 € spesi nel giorno. Il freno in token sommava pieni i token che il
 * modello rilegge dalla cache, che costano un decimo; e nei turni della chat con gli strumenti la cache dei giri dopo il primo
 * non si contava affatto. Luca: il tetto giornaliero resta; cambia come si conta.
 */
class ACachedTokenWeighsATenthTest {

    private static final Instant NOW = Instant.parse("2026-11-27T16:00:00Z");

    /** Una domanda in chat con gli strumenti come quelle di Ivan: 200 mila token, quasi tutti il contesto riletto. */
    private static AiCallMoment aLongQuestion(Instant at, long cached) {
        return new AiCallMoment(at, "chat", 200_000L, "gpt-6-luna", cached, 3_000L);
    }

    @Test
    @DisplayName("un token preso dalla cache pesa un decimo, gli altri pieni")
    void theCacheWeighsATenth() {
        assertThat(AiBudgetGuard.tokensOf(aLongQuestion(NOW, 170_000L))).isEqualTo(30_000 + 17_000);
        assertThat(AiBudgetGuard.tokensOf(aLongQuestion(NOW, 0L))).isEqualTo(200_000);
        assertThat(AiBudgetGuard.tokensOf(new AiCallMoment(NOW, "chat", 200_000L, "gpt-6-luna", null, 3_000L)))
                .as("senza il dato della cache, pieni come prima").isEqualTo(200_000);
        assertThat(AiBudgetGuard.tokensOf(aLongQuestion(NOW, 999_999L))).as("mai più cache dei token").isEqualTo(20_000);
    }

    @Test
    @DisplayName("il decimo è il prezzo vero: sul modello della chat un token in cache costa un decimo di uno pieno")
    void theTenthIsThePrice() {
        BigDecimal full = app.myono.service.AiSpendMeter.dollars("gpt-6-luna", 1_000_000, 0, 0);
        BigDecimal cached = app.myono.service.AiSpendMeter.dollars("gpt-6-luna", 1_000_000, 1_000_000, 0);
        assertThat(full.divide(cached, 0, RoundingMode.HALF_UP).longValue()).isEqualTo(AiBudgetGuard.CACHED_WEIGHT);
    }

    @Test
    @DisplayName("un turno con tre giri: la cache del primo più l'entrata che i giri dopo rimandano in testa")
    void theRoundsAfterTheFirstAreCached() {
        assertThat(new BoundedToolRounds.Spent(3, 120_000, 3_000, 30_000).cachedForTheTurn()).isEqualTo(150_000);
        assertThat(new BoundedToolRounds.Spent(0, 0, 0, 30_000).cachedForTheTurn()).isEqualTo(30_000);
        assertThat(new BoundedToolRounds.Spent(2, 80_000, 2_000, null).cachedForTheTurn()).isNull();
    }

    @Test
    @DisplayName("il caso di Ivan: sei domande lunghe in mezz'ora non vuotano più il secchio del Pro")
    void sixLongQuestionsStillLeaveRoom() {
        AllowanceBucket pro = AllowanceBucket.daily(2_500_000);
        List<AiCallMoment> six = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            six.add(aLongQuestion(NOW.minus(Duration.ofMinutes(30 - 5L * i)), 170_000L));
        }
        assertThat(pro.level(six, AiBudgetGuard::tokensOf, NOW)).as("resta posto").isGreaterThan(0);
        assertThat(pro.level(six, call -> call.tokens(), NOW)).as("contati pieni, come prima: freno").isLessThan(0);
    }
}
