package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le pillole di «Questa settimana» (Luca, 05/11, sul mock: «tutti i giorni passati color dettaglio, giorno attuale color accento»,
 * «Togli i pallini che sono brutti», «I giorni passati tutti alti uguali solo il giorno attuale più alto»): sette, una per giorno
 * da lunedì - i passati, oggi, i futuri. Dal 04/11 al 05/11 l'accento era dei giorni con un allenamento fatto, e oggi era nel
 * dettaglio.
 */
class WeekColumnsTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    @Test
    @DisplayName("sette giorni: prima di oggi passati, oggi, dopo futuri")
    void sevenDays() {
        assertThat(WeekColumns.of(MONDAY, MONDAY.plusDays(3)).states())
                .containsExactly("past", "past", "past", "today", "future", "future", "future");
        assertThat(WeekColumns.of(MONDAY, MONDAY).states()).as("il lunedì: niente di passato")
                .containsExactly("today", "future", "future", "future", "future", "future", "future");
        assertThat(WeekColumns.of(MONDAY, MONDAY.plusDays(6)).states()).as("la domenica")
                .containsExactly("past", "past", "past", "past", "past", "past", "today");
    }
}
