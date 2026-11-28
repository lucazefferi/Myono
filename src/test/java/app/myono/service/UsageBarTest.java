package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.UsageBar;
import app.myono.model.PlanInForce;

/**
 * La barra di consumo, una sola per tutti (28/11, DECISIONI 2026-11-28: «un unica barra di consumo per tutti gli utenti,
 * stile Claude, che ti dice anche tra quante ore ripristina l'uso del coach»). Prende il posto dei due misuratori degli admin
 * (le domande e i commenti, {@code AllowanceBarsTest} fino al 28/11): la spesa in dollari della settimana sulla sua parte
 * del tetto al mese, e quando si ripristina.
 *
 * <p>Il mese dal 10 novembre al 10 dicembre, oggi venerdì 20: la settimana dal 17 al 23, che si rinnova martedì 24.
 */
class UsageBarTest {

    private static final LocalDate ORIGIN = LocalDate.of(2026, 11, 10);
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 20);
    /** Le 20:40 di Roma di venerdì 20: alla mezzanotte mancano 3 ore e 20 minuti. */
    private static final Instant NOW = Instant.parse("2026-11-20T19:40:00Z");

    private static AiBudgetGuard.Allowance allowance(PlanInForce plan, MonthlySpend.Stop spend, String spent,
            boolean tokensLeft, LocalDate backDay) {
        MonthlySpend.Standing standing = new MonthlySpend.Standing(RenewalMonth.containing(ORIGIN, TODAY), TODAY, spend,
                null, null, false, 0, 0, 0, null, new BigDecimal(spent), new BigDecimal("0.70"), backDay, null);
        return new AiBudgetGuard.Allowance(3, 15, 10, 16, plan == PlanInForce.UNLIMITED, standing, plan, tokensLeft);
    }

    private static AiBudgetGuard.Allowance allowance(PlanInForce plan, MonthlySpend.Stop spend, String spent,
            boolean tokensLeft) {
        return allowance(plan, spend, spent, tokensLeft, null);
    }

    /**
     * Chi ha speso oggi la parte di più giorni non torna a mezzanotte (revisione del 28/11): la riga dice il giorno, e non
     * un conto di ore che a mezzanotte ricomincerebbe.
     */
    @Test
    @DisplayName("spesa oggi la parte di più giorni: la riga dice il giorno in cui torna, non le ore")
    void aBigDayComesBackLater() {
        UsageBar bar = allowance(PlanInForce.PRO, MonthlySpend.Stop.SPEND_DAY_REACHED, "0.55", true,
                LocalDate.of(2026, 11, 22)).usage(NOW);
        assertThat(bar.reset()).isEqualTo("DAYS");
        assertThat(bar.day()).isEqualTo(LocalDate.of(2026, 11, 22));
        assertThat(bar.resetKey()).isEqualTo("ai.usage.reset.DAYS");
        assertThat(bar.dayPattern()).isEqualTo("EEEE d");

        UsageBar tomorrow = allowance(PlanInForce.PRO, MonthlySpend.Stop.SPEND_DAY_REACHED, "0.45", true,
                LocalDate.of(2026, 11, 21)).usage(NOW);
        assertThat(tomorrow.reset()).as("domani: il conto delle ore").isEqualTo("TODAY");
    }

    @Test
    @DisplayName("la barra si riempie con quello che è speso della settimana, a passi di cinque, e il colore avvisa")
    void theBarFillsWithTheWeek() {
        UsageBar quarter = allowance(PlanInForce.PRO, null, "0.175", true).usage(NOW);
        assertThat(quarter.percent()).isEqualTo(25);
        assertThat(quarter.level()).as("un quarto: quieta").isEmpty();
        assertThat(allowance(PlanInForce.PRO, null, "0.50", true).usage(NOW).level()).isEqualTo("ai-left-fill--low");
        assertThat(allowance(PlanInForce.PRO, null, "0.66", true).usage(NOW).level()).isEqualTo("ai-left-fill--spent");
        assertThat(allowance(PlanInForce.PRO, null, "0.99", true).usage(NOW).percent())
                .as("oltre la parte, piena e non oltre").isEqualTo(100);
    }

    @Test
    @DisplayName("sotto la barra: quando si rinnova la settimana, o fra quanto si ripristina la parte di oggi")
    void theLineSaysWhenItComesBack() {
        UsageBar open = allowance(PlanInForce.PRO, null, "0.10", true).usage(NOW);
        assertThat(open.reset()).isEqualTo("RENEWS");
        assertThat(open.day()).as("la settimana dal 17 si rinnova il 24").isEqualTo(LocalDate.of(2026, 11, 24));

        UsageBar today = allowance(PlanInForce.PRO, MonthlySpend.Stop.SPEND_DAY_REACHED, "0.30", true).usage(NOW);
        assertThat(today.reset()).isEqualTo("TODAY");
        assertThat(today.hours()).isEqualTo(3);
        assertThat(today.minutes()).isEqualTo(20);
        assertThat(today.level()).as("fermo: rosso anche a metà settimana").isEqualTo("ai-left-fill--spent");

        UsageBar week = allowance(PlanInForce.PRO, MonthlySpend.Stop.SPEND_WEEK_REACHED, "0.70", true).usage(NOW);
        assertThat(week.reset()).isEqualTo("WEEK");
        assertThat(week.day()).isEqualTo(LocalDate.of(2026, 11, 24));

        assertThat(allowance(PlanInForce.PRO, MonthlySpend.Stop.SPEND_MONTH_REACHED, "0.70", true).usage(NOW).day())
                .as("il mese si rinnova il 10 dicembre").isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(allowance(PlanInForce.PRO, null, "0.20", false).usage(NOW).reset())
                .as("il tetto in token del giorno: fra qualche ora").isEqualTo("SOON");
    }

    @Test
    @DisplayName("«Senza limiti» non ha una barra: non c'è niente da misurare")
    void theUnlimitedHaveNoBar() {
        assertThat(allowance(PlanInForce.UNLIMITED, null, "0.10", true).usage(NOW)).isNull();
        assertThat(new AiBudgetGuard.Allowance(3, 15, 10, 16, false, null, PlanInForce.PRO, true).usage(NOW))
                .as("un piano senza il mese").isNull();
    }
}
