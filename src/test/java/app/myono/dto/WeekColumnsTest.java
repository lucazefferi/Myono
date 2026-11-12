package app.myono.dto;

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
        assertThat(WeekColumns.of(MONDAY, MONDAY.plusDays(3), java.util.Set.of()).states())
                .containsExactly("past", "past", "past", "today", "future", "future", "future");
        assertThat(WeekColumns.of(MONDAY, MONDAY, java.util.Set.of()).states()).as("il lunedì: niente di passato")
                .containsExactly("today", "future", "future", "future", "future", "future", "future");
        assertThat(WeekColumns.of(MONDAY, MONDAY.plusDays(6), java.util.Set.of()).states()).as("la domenica")
                .containsExactly("past", "past", "past", "past", "past", "past", "today");
    }

    /**
     * L'archetto (07/11, Luca: «nei pallini equivalente a giorni in cui è stato fatto o sarà previsto un allenamento, voglio che
     * fai un piccolo archetto sotto»): i giorni fatti e quelli in programma sì, il riposo e la seduta saltata no.
     */
    @Test
    @DisplayName("l'archetto sui giorni fatti e in programma, non sul riposo né sul saltato")
    void theArcIsOnTheTrainingDays() {
        var week = new WeekAtAGlance(java.util.List.of(
                day(0, WeekAtAGlance.State.DONE), day(1, WeekAtAGlance.State.REST), day(2, WeekAtAGlance.State.MISSED),
                day(3, WeekAtAGlance.State.DONE), day(4, WeekAtAGlance.State.AHEAD), day(5, WeekAtAGlance.State.REST),
                day(6, WeekAtAGlance.State.AHEAD)), null);
        WeekColumns columns = WeekColumns.of(MONDAY, MONDAY.plusDays(4), WeekColumns.trainingDaysOf(week));
        assertThat(columns.training()).containsExactly(true, false, false, true, true, false, true);
        assertThat(columns.trainedOn(4)).isTrue();
        assertThat(columns.trainedOn(7)).as("fuori dalla settimana").isFalse();
        assertThat(WeekColumns.trainingDaysOf(null)).as("senza la settimana, nessun archetto").isEmpty();
    }

    private static WeekAtAGlance.Day day(int fromMonday, WeekAtAGlance.State state) {
        return new WeekAtAGlance.Day(MONDAY.plusDays(fromMonday), java.util.List.of(), state, java.util.List.of(), java.util.List.of());
    }
}
