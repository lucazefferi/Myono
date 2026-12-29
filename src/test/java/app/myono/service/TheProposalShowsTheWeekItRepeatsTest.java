package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlanWeekView;

/**
 * «Ecco la tua settimana» (28/12) shows one week of the plan, and it has to be the one it repeats. The first week is often cut by
 * the day the athlete starts, and has the test in it: in the old proposal a card said «Giovedì» because the test had taken its
 * Monday in week one, and fell on Monday in all the others.
 */
class TheProposalShowsTheWeekItRepeatsTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 28);
    private static final Set<LocalDate> NO_TESTS = Set.of();

    /** A week of the plan with sessions on these days after its Monday. */
    private static PlanWeekView week(int number, int... days) {
        List<PlanWeekView.Row> rows = new ArrayList<>();
        for (int day : days) {
            rows.add(new PlanWeekView.Row(UUID.randomUUID(), null, "running", "running", "Corsa facile", null, false, false, null,
                    null, null, MONDAY.plusWeeks(number - 1L).plusDays(day)));
        }
        return new PlanWeekView(number, 6, 1, null, null, rows);
    }

    @Test
    @DisplayName("la prima settimana intera senza il test: né quella tagliata dalla partenza, né uno scarico")
    void theFirstWholeOrdinaryWeek() {
        List<PlanWeekView> weeks = List.of(week(1, 0, 3, 6), week(2, 0, 2, 6), week(3, 0, 2, 6).lighter(true), week(4, 0, 2, 6), week(5, 0, 2, 6));
        assertThat(PlanProposals.typicalWeek(weeks, MONDAY.plusDays(3), NO_TESTS).number())
                .as("il piano parte di giovedì: la prima non è intera").isEqualTo(2);
        assertThat(PlanProposals.typicalWeek(weeks, MONDAY, NO_TESTS).number()).as("parte di lunedì: è già la prima").isEqualTo(1);
        assertThat(PlanProposals.typicalWeek(weeks, MONDAY.plusDays(3), Set.of(MONDAY.plusWeeks(1))).number())
                .as("il test è nella seconda, la terza è di scarico").isEqualTo(4);
    }

    @Test
    @DisplayName("e la più piena: dove altri allenamenti hanno preso il posto, la settimana non è quella che il piano ripete")
    void notTheOneOtherWorkoutsEmptied() {
        List<PlanWeekView> weeks = List.of(week(1, 2), week(2, 2, 4), week(3, 0, 2, 4, 6), week(4, 0, 2, 4, 6));
        assertThat(PlanProposals.typicalWeek(weeks, MONDAY, NO_TESTS).number()).isEqualTo(3);
    }

    @Test
    @DisplayName("se di settimane così non ce n'è, la più piena, e alla pari la prima; senza sedute nessuna")
    void otherwiseTheFullest() {
        Set<LocalDate> everyTest = Set.of(MONDAY, MONDAY.plusWeeks(1), MONDAY.plusWeeks(2));
        assertThat(PlanProposals.typicalWeek(List.of(week(1, 0, 2), week(2, 0, 2, 4), week(3, 0, 1, 2)), MONDAY, everyTest).number())
                .isEqualTo(2);
        assertThat(PlanProposals.typicalWeek(List.of(week(1), week(2)), MONDAY, NO_TESTS)).isNull();
        assertThat(PlanProposals.typicalWeek(List.of(week(1, 2)), null, NO_TESTS).number()).as("senza un giorno d'inizio").isEqualTo(1);
    }
}
