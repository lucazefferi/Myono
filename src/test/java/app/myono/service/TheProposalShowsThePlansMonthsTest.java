package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Fin dove arrivano i mesi della proposta di un piano (29/11). Luca, con un piano di otto settimane: «mi fa vedere solo il
 * mese di novembre» - i mesi arrivavano all'ultima seduta scritta, e le altre non c'erano perché i giorni erano già occupati.
 * E la revisione: le settimane di un piano si contano dal lunedì della prima, non dal giorno d'inizio, o un mese in più vuoto
 * entrava nella proposta.
 */
class TheProposalShowsThePlansMonthsTest {

    private static final LocalDate THURSDAY = LocalDate.of(2026, 11, 26);

    @Test
    @DisplayName("fino alla fine delle settimane chieste anche se l'unica seduta scritta è nella prima")
    void toTheEndOfTheWeeks() {
        assertThat(PlanProposals.lastDay(LocalDate.of(2026, 11, 29), null, 8, List.of(LocalDate.of(2026, 11, 30))))
                .isEqualTo(LocalDate.of(2027, 1, 17));
    }

    @Test
    @DisplayName("un piano che parte di giovedì finisce la domenica della sua ultima settimana, non sei giorni dopo")
    void theWeeksStartOnMonday() {
        assertThat(PlanProposals.lastDay(THURSDAY, null, 10, List.of())).isEqualTo(LocalDate.of(2027, 1, 31));
    }

    @Test
    @DisplayName("con una gara la fine è la gara; e un'ultima seduta oltre la fine allunga fino a lei")
    void theRaceOrTheLastSession() {
        LocalDate race = LocalDate.of(2027, 1, 23);
        assertThat(PlanProposals.lastDay(THURSDAY, race, 9, List.of())).isEqualTo(race);
        assertThat(PlanProposals.lastDay(THURSDAY, null, 1, List.of(LocalDate.of(2026, 12, 12))))
                .isEqualTo(LocalDate.of(2026, 12, 12));
        assertThat(PlanProposals.lastDay(THURSDAY, null, 0, List.of())).isEqualTo(THURSDAY);
    }
}
