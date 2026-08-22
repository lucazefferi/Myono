package app.koraei.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The reading of the week, and the rule that keeps it honest in both directions.
 *
 * <p>The card this replaces had one register — what is missing — so a week going well produced a
 * complaint or nothing at all. Davide: <i>"non deve solo essere negativo e dire cosa manca ma anche
 * cose tipo 'sei a buon punto per completare la settimana programmata'"</i>. Five verdicts, and the
 * encouraging ones are the common ones.
 *
 * <p>The narrow one is "behind", and it is narrow on purpose: it means what is left cannot fit in the
 * days that remain, not merely that something was missed. Somebody who skipped Tuesday and has three
 * free days is not behind — they have a session to move — and telling them otherwise on a Wednesday
 * is the failure this whole area was reported for.
 */
class WeekAtAGlanceTest {

    private static WeekAtAGlance week(int done, int planned, int missed, int remaining, int daysLeft) {
        return new WeekAtAGlance(List.of(), done, planned, missed, remaining, daysLeft);
    }

    @Test
    @DisplayName("nothing planned is its own answer, not a complaint")
    void nothingPlanned() {
        assertThat(week(0, 0, 0, 0, 5).verdict())
                .isEqualTo(WeekAtAGlance.Verdict.NOTHING_PLANNED);
        assertThat(week(0, 0, 0, 0, 5).isEmpty()).isTrue();
    }

    @Test
    @DisplayName("every session done is a finished week")
    void complete() {
        assertThat(week(4, 4, 0, 0, 2).verdict()).isEqualTo(WeekAtAGlance.Verdict.COMPLETE);
    }

    /** The common case, and the one the old card had no words for. */
    @Test
    @DisplayName("some done, the rest still ahead: on track")
    void onTrack() {
        assertThat(week(2, 5, 0, 3, 4).verdict()).isEqualTo(WeekAtAGlance.Verdict.ON_TRACK);
    }

    /**
     * Davide's own Thursday: Monday run, Tuesday weights, Wednesday rest, Thursday's run skipped, and
     * Saturday and Sunday still to come.
     */
    @Test
    @DisplayName("a missed session with room left is recoverable, not behind")
    void recoverable() {
        WeekAtAGlance thursday = week(2, 5, 1, 2, 4);

        assertThat(thursday.verdict()).isEqualTo(WeekAtAGlance.Verdict.RECOVERABLE);
        assertThat(thursday.verdictKey()).isEqualTo("week.verdict.recoverable");
    }

    /** And behind means the arithmetic does not fit, which is the only thing it may mean. */
    @Test
    @DisplayName("behind is more sessions than days, and nothing else")
    void behind() {
        assertThat(week(1, 5, 0, 4, 2).verdict()).isEqualTo(WeekAtAGlance.Verdict.BEHIND);
        assertThat(week(1, 5, 0, 2, 2).verdict())
                .as("exactly enough days is not behind")
                .isEqualTo(WeekAtAGlance.Verdict.ON_TRACK);
    }

    /**
     * A day carries one mark, and knows where it is in the week.
     *
     * <p>One mark, not one per session: reported on the first version, which stacked a badge for
     * every activity and drew a Wednesday with two gym rows as two separate marks.
     */
    @Test
    @DisplayName("a column has a single state and names each discipline once")
    void theColumnsKnowWhereTheyAre() {
        LocalDate thursday = LocalDate.of(2026, 8, 20);
        WeekAtAGlance.Day monday = new WeekAtAGlance.Day(LocalDate.of(2026, 8, 17),
                List.of(new WeekAtAGlance.Sport("running", false),
                        new WeekAtAGlance.Sport("strength", false)),
                WeekAtAGlance.State.DONE);
        WeekAtAGlance.Day wednesday = new WeekAtAGlance.Day(LocalDate.of(2026, 8, 19),
                List.of(), WeekAtAGlance.State.REST);

        assertThat(monday.isPast(thursday)).isTrue();
        assertThat(monday.isDone()).isTrue();
        assertThat(monday.isRest()).isFalse();
        assertThat(monday.sports().stream().map(WeekAtAGlance.Sport::name))
                .containsExactly("running", "strength");
        assertThat(monday.stateClass()).isEqualTo("day-done");
        assertThat(wednesday.isRest()).isTrue();
        assertThat(new WeekAtAGlance.Day(thursday, List.of(), WeekAtAGlance.State.AHEAD)
                .isToday(thursday)).isTrue();
    }

    /**
     * The sentence counts the plan, and only the plan.
     *
     * <p>Reported as "Sei a buon punto: 7 sedute su 3", which is what counting every workout against
     * a plan of three produces. Both figures in one sentence have to be about the same thing.
     */
    @Test
    @DisplayName("a week with more workouts than planned sessions still reads sensibly")
    void theSentenceCountsThePlan() {
        WeekAtAGlance busy = week(7, 3, 0, 1, 1);

        assertThat(busy.doneOfPlan()).isEqualTo(3);
        assertThat(busy.done()).as("the raw count is still there for anything that wants it")
                .isEqualTo(7);
    }

    /**
     * Il venerdi' di Davide, che e' il motivo per cui una disciplina porta il proprio esito.
     *
     * <p>Aveva in programma la corsa, non l'ha fatta, e ha fatto palestra e camminata. Tutte e tre
     * le cose sono vere, e il giorno e' un giorno in cui si e' allenato: la spunta ci va, ed e' una
     * sola - quella regola non cambia, la colonna e' larga quaranta pixel. Ma sotto la spunta
     * stavano tre nomi indistinguibili, e uno dei tre non era successo: <i>"mi spunta la corsa anche
     * come fatta, quando non l'ho fatta"</i>.
     *
     * <p>Quello che il giorno deve poter dire e' esattamente questo: sono stato in palestra e a
     * camminare, e la corsa no.
     */
    @Test
    @DisplayName("un giorno allenato dice anche quale disciplina non e' successa")
    void aTrainedDayStillNamesWhatWasMissed() {
        WeekAtAGlance.Day friday = new WeekAtAGlance.Day(LocalDate.of(2026, 8, 21),
                List.of(new WeekAtAGlance.Sport("running", true),
                        new WeekAtAGlance.Sport("strength", false),
                        new WeekAtAGlance.Sport("walking", false)),
                WeekAtAGlance.State.DONE);

        assertThat(friday.isDone()).as("si e' allenato, quindi il giorno prende la spunta").isTrue();
        assertThat(friday.sports().stream().filter(WeekAtAGlance.Sport::missed)
                        .map(WeekAtAGlance.Sport::name))
                .as("e solo la corsa porta la riga rossa")
                .containsExactly("running");
    }
}
