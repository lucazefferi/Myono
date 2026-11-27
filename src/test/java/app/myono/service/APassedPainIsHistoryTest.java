package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.dto.DailyCheckInView;
import app.myono.model.BodyArea;
import app.myono.repository.PainReportRepository;

/**
 * Un dolore detto passato è storia per ogni coach (27/11, V256).
 *
 * <p>Segnalato così: alle 16:31 del 26/11 il quadro dei dolori dice «ho tolto il dolore (polpaccio, lato destro)», e alle 08:05
 * del 27/11 il buongiorno parla ancora della «tensione al polpaccio destro sotto sforzo». «Passato» cancellava la riga e non
 * restava niente; il check-up del giorno prima arrivava al modello come un istante UTC, accanto a «CHECK-UP TODAY: no»; e il
 * riassunto della notte riassume i messaggi più vecchi, di prima di quell'ora.
 */
class APassedPainIsHistoryTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate FRIDAY = LocalDate.of(2026, 11, 27);
    private static final Instant PASSED = Instant.parse("2026-11-26T15:31:00Z");

    @Test
    @DisplayName("ogni coach legge il dolore passato con quando, detto da Java, e la regola che quello scritto prima è storia")
    void theCoachesReadWhenItPassed() {
        StringBuilder text = new StringBuilder();
        OpenInjuries.appendPassed(text, List.of(new PainReportRepository.Passed(BodyArea.CALF, BodyArea.Side.RIGHT, PASSED)),
                FRIDAY, ROME);

        assertThat(text.toString()).contains("PAINS THEY SAID HAVE PASSED").contains("- calf, right: passed yesterday at 16:31")
                .contains("written BEFORE that time are history").contains("never change a session for it");
        StringBuilder none = new StringBuilder();
        OpenInjuries.appendPassed(none, List.of(), FRIDAY, ROME);
        assertThat(none).isEmpty();
    }

    @Test
    @DisplayName("il check-up dice quando è stato fatto, «ieri alle 21:40», e che non è di oggi")
    void theCheckUpSaysItsAge() {
        DailyCheckInView yesterday = new DailyCheckInView(FRIDAY.minusDays(1), 3, 3, 3, 3, 3, java.util.Set.of(),
                "tensione al polpaccio destro sotto sforzo", Instant.parse("2026-11-26T20:40:00Z"));

        String block = new CoachPrompt().dailyCheckIn(yesterday, new AthleteNow(ROME, FRIDAY, LocalTime.of(8, 5)));

        assertThat(block).contains("- Updated: yesterday at 21:40 - not today's").doesNotContain("2026-11-26T20:40:00Z");
        assertThat(WhenSaid.of(Instant.parse("2026-11-27T06:40:00Z"), FRIDAY, ROME)).isEqualTo("today at 07:40");
        assertThat(WhenSaid.of(Instant.parse("2026-11-24T06:40:00Z"), FRIDAY, ROME)).isEqualTo("3 days ago at 07:40");
    }

    @Test
    @DisplayName("il riassunto della notte perde la frase che dice attuale un dolore passato dopo i messaggi, e tiene il resto")
    void theNightSummaryDoesNotBringItBack() {
        List<PainReportRepository.Passed> calf = List.of(
                new PainReportRepository.Passed(BodyArea.CALF, BodyArea.Side.RIGHT, PASSED));

        assertThat(ChatCompactionService.withoutPassedPains("Riferisce tensione al polpaccio destro sotto sforzo. "
                + "Preferisce che le sedute che non può fare vengano annullate.", calf))
                .isEqualTo("Preferisce che le sedute che non può fare vengano annullate.");
        assertThat(ChatCompactionService.withoutPassedPains("Il dolore al polpaccio destro è passato. Corre al mattino.", calf))
                .as("detto passato, la frase resta").contains("è passato");
        assertThat(ChatCompactionService.withoutPassedPains("Fastidio al polpaccio destro.", calf)).isEqualTo("NOTHING");
        assertThat(ChatCompactionService.withoutPassedPains("Fastidio al ginocchio destro.", calf))
                .as("un'altra zona").isEqualTo("Fastidio al ginocchio destro.");
    }
}
