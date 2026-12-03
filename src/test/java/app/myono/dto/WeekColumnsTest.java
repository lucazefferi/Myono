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
        assertThat(WeekColumns.of(MONDAY, MONDAY.plusDays(3), null).states())
                .containsExactly("past", "past", "past", "today", "future", "future", "future");
        assertThat(WeekColumns.of(MONDAY, MONDAY, null).states()).as("il lunedì: niente di passato")
                .containsExactly("today", "future", "future", "future", "future", "future", "future");
        assertThat(WeekColumns.of(MONDAY, MONDAY.plusDays(6), null).states()).as("la domenica")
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
        WeekColumns columns = WeekColumns.of(MONDAY, MONDAY.plusDays(4), week);
        assertThat(columns.training()).containsExactly(true, false, false, true, true, false, true);
        assertThat(columns.trainedOn(4)).as("un giorno senza disciplina tiene l'archetto").isTrue();
        assertThat(columns.trainedOn(7)).as("fuori dalla settimana").isFalse();
        assertThat(WeekColumns.of(MONDAY, MONDAY, null).training()).as("senza la settimana, nessun archetto")
                .containsOnly(false);
    }

    /**
     * La sagoma (03/12, Luca: «Quelle dove ci sono allenamenti in programma, anziché esserci il bagliore sotto, c'è dentro
     * l'icona dell'attività programmata. E quelle saltate diventano icone grigie barrate»): la prima disciplina del giorno,
     * fatta, in programma o saltata, al posto dell'archetto; il riposo resta la pillola di prima.
     */
    @Test
    @DisplayName("la sagoma della disciplina al posto dell'archetto, e il saltato segnato")
    void theDisciplineIsInThePill() {
        var week = new WeekAtAGlance(java.util.List.of(
                day(0, WeekAtAGlance.State.DONE, "running"), day(1, WeekAtAGlance.State.MISSED, "strength"),
                day(2, WeekAtAGlance.State.REST), day(3, WeekAtAGlance.State.AHEAD, "strength", "walking"),
                day(4, WeekAtAGlance.State.AHEAD, "chess"), day(5, WeekAtAGlance.State.REST),
                day(6, WeekAtAGlance.State.AHEAD)), null);
        WeekColumns columns = WeekColumns.of(MONDAY, MONDAY.plusDays(2), week);
        assertThat(java.util.stream.IntStream.range(0, 7).mapToObj(columns::iconOn).toList())
                .containsExactly("sport-running", "sport-strength", null, "sport-strength", "session", null, null);
        assertThat(java.util.stream.IntStream.range(0, 7).mapToObj(columns::missedOn).toList())
                .containsExactly(false, true, false, false, false, false, false);
        assertThat(java.util.stream.IntStream.range(0, 7).mapToObj(columns::trainedOn).toList())
                .as("l'archetto solo dove la sagoma non c'è").containsExactly(false, false, false, false, false, false, true);
    }

    private static WeekAtAGlance.Day day(int fromMonday, WeekAtAGlance.State state, String... sports) {
        return new WeekAtAGlance.Day(MONDAY.plusDays(fromMonday), java.util.Arrays.stream(sports)
                .map(name -> new WeekAtAGlance.Sport(name, state == WeekAtAGlance.State.MISSED, state == WeekAtAGlance.State.DONE))
                .toList(), state, java.util.List.of(), java.util.List.of());
    }
}
