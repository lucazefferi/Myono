package app.koraei.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The seven columns: what each day carried, and what became of it.
 *
 * <p><b>The verdict is not here any more.</b> This used to compute one, from its own count of rows
 * done, missed and outstanding, and that count disagreed on screen with the one the card below made
 * from the athlete's weekly targets — <i>"hai saltato qualcosa"</i> printed eight lines above <i>"la
 * settimana e' completa"</i>. A session moved from Thursday to Friday breaks a row and meets a
 * target, so only one of the two could be the verdict. It is {@code NextWorkout}'s, and its tests
 * are there.
 *
 * <p>What is left is a record of the week, and the rule that keeps a record honest: one mark per
 * day, and each discipline carrying its own outcome under it.
 */
class WeekAtAGlanceTest {

    /**
     * An empty week is seven rest columns, read off the columns themselves.
     *
     * <p>It used to be a pair of counters kept alongside them. Same condition, one fewer number that
     * could fall out of step with what is drawn.
     */
    @Test
    @DisplayName("nothing planned and nothing done is an empty week")
    void emptyIsReadOffTheColumns() {
        LocalDate monday = LocalDate.of(2026, 8, 17);
        List<WeekAtAGlance.Day> quiet = java.util.stream.IntStream.range(0, 7)
                .mapToObj(i -> new WeekAtAGlance.Day(monday.plusDays(i), List.of(),
                        WeekAtAGlance.State.REST))
                .toList();

        assertThat(new WeekAtAGlance(quiet).isEmpty()).isTrue();

        List<WeekAtAGlance.Day> withARun = new java.util.ArrayList<>(quiet);
        withARun.set(2, new WeekAtAGlance.Day(monday.plusDays(2),
                List.of(new WeekAtAGlance.Sport("running", false)), WeekAtAGlance.State.DONE));
        assertThat(new WeekAtAGlance(withARun).isEmpty()).isFalse();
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
