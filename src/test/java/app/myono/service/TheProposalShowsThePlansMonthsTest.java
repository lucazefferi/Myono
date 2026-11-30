package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Fin dove arrivano i mesi della proposta di un piano (29/11). Luca, con un piano di otto settimane: «mi fa vedere solo il
 * mese di novembre» - i mesi arrivavano all'ultima seduta scritta, e le altre non c'erano perché i giorni erano già occupati.
 * La fine di un piano è la sua data di fine ({@code raceOn}), che c'è per ogni tipo di piano.
 */
class TheProposalShowsThePlansMonthsTest {

    private static final LocalDate ENDS = LocalDate.of(2027, 1, 17);

    @Test
    @DisplayName("fino alla fine del piano anche se l'unica seduta scritta è nella prima settimana")
    void toTheEndOfThePlan() {
        assertThat(PlanProposals.lastDay(ENDS, List.of(LocalDate.of(2026, 11, 30)))).isEqualTo(ENDS);
        assertThat(PlanProposals.lastDay(ENDS, List.of())).isEqualTo(ENDS);
    }

    @Test
    @DisplayName("i mesi vanno dal primo all'ultimo, tutti (29/11: fino ad allora al più tre), con un tetto di difesa")
    void everyMonthOfThePlan() {
        assertThat(PlanProposals.monthsOf(LocalDate.of(2026, 11, 29), LocalDate.of(2027, 6, 3)))
                .hasSize(8).startsWith(java.time.YearMonth.of(2026, 11)).endsWith(java.time.YearMonth.of(2027, 6));
        assertThat(PlanProposals.monthsOf(LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 29)))
                .containsExactly(java.time.YearMonth.of(2026, 11));
        assertThat(PlanProposals.monthsOf(LocalDate.of(2026, 1, 1), LocalDate.of(2030, 1, 1)))
                .as("oltre il tetto i mesi non si disegnano").hasSize(PlanProposals.MOST_MONTHS);
        assertThat(PlanProposals.laterThanTheMost(LocalDate.of(2026, 11, 29), LocalDate.of(2027, 6, 3))).isZero();
        assertThat(PlanProposals.laterThanTheMost(LocalDate.of(2026, 11, 29), LocalDate.of(2028, 11, 28)))
                .as("una gara a due anni: 25 mesi, 11 oltre i 14").isEqualTo(11);
    }

    @Test
    @DisplayName("un'ultima seduta oltre la fine allunga fino a lei")
    void orTheLastSession() {
        assertThat(PlanProposals.lastDay(ENDS, List.of(LocalDate.of(2026, 12, 1), LocalDate.of(2027, 2, 3))))
                .isEqualTo(LocalDate.of(2027, 2, 3));
    }
}
