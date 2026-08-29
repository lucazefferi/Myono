package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The progression rule, stated as tables of loads and read straight back.
 *
 * <p>The athlete described the behaviour with a cadence: "nelle ultime volte sono salito di carico
 * in media ogni tot, perciò questa deve consigliarmi di salire". So the tests are cadences: a
 * history that is due an increase, one that just had one and is not, a stall, and the cases where
 * there is not enough to say anything.
 */
class LoadProgressionTest {

    private final LoadProgression progression = new LoadProgression();
    private final UUID bench = UUID.randomUUID();

    /** One exercise's load history, oldest first, as the per-session maps the service builds. */
    private List<Map<UUID, BigDecimal>> history(String... loads) {
        List<Map<UUID, BigDecimal>> sessions = new ArrayList<>();
        for (String load : loads) {
            sessions.add(Map.of(bench, new BigDecimal(load)));
        }
        return sessions;
    }

    @Test
    @DisplayName("due an increase: it has been as long since the last one as the athlete's cadence")
    void dueWhenTheCadenceSaysSo() {
        // Up every ~2 sessions, and two sessions since the last rise: due.
        var due = progression.suggestions(history("50", "50", "52.5", "52.5", "55", "55", "55"));
        assertThat(due).containsKey(bench);
        assertThat(due.get(bench)).isEqualByComparingTo("2.5");
    }

    @Test
    @DisplayName("not due: the load only just went up")
    void notDueRightAfterAnIncrease() {
        // The last session is itself the increase — nothing owed yet.
        var due = progression.suggestions(history("50", "50", "52.5", "52.5", "55"));
        assertThat(due).doesNotContainKey(bench);
    }

    @Test
    @DisplayName("a genuine stall is nudged, even though it never once went up")
    void stallIsNudged() {
        var due = progression.suggestions(history("40", "40", "40", "40"));
        assertThat(due).containsKey(bench);
        assertThat(due.get(bench)).isEqualByComparingTo(LoadProgression.DEFAULT_STEP);
    }

    @Test
    @DisplayName("too little history says nothing")
    void tooLittleHistory() {
        assertThat(progression.suggestions(history("50", "52.5"))).isEmpty();
    }

    @Test
    @DisplayName("the suggested step is the athlete's own habitual jump")
    void stepIsTheHabitualJump() {
        // Jumps of 5 kg each time; overdue after four flat sessions since the last.
        var due = progression.suggestions(history("60", "65", "70", "70", "70", "70", "70"));
        assertThat(due.get(bench)).isEqualByComparingTo("5");
    }

    @Test
    @DisplayName("a history that only ever went down is left alone")
    void decliningHistoryIsNotPushed() {
        assertThat(progression.suggestions(history("60", "57.5", "55", "52.5"))).isEmpty();
    }

    @Test
    @DisplayName("an exercise absent from some sessions is judged on the sessions it appears in")
    void gapsAreIgnored() {
        UUID squat = UUID.randomUUID();
        List<Map<UUID, BigDecimal>> sessions = new ArrayList<>();
        sessions.add(Map.of(bench, new BigDecimal("50")));
        sessions.add(Map.of(squat, new BigDecimal("80")));            // bench not trained
        sessions.add(Map.of(bench, new BigDecimal("50"), squat, new BigDecimal("80")));
        sessions.add(Map.of(bench, new BigDecimal("50")));
        sessions.add(Map.of(bench, new BigDecimal("50")));
        var due = progression.suggestions(sessions);
        // Bench: 50 four times → stalled → nudged. Squat: only two data points → nothing.
        assertThat(due).containsKey(bench).doesNotContainKey(squat);
    }
}
