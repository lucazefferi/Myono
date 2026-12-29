package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.SetBest;

/**
 * <b>A workout is measured against what came before it</b>. Read with the others of a page, a workout of two weeks ago was
 * measured against last week's record too, and «Cosa hai allenato» on the Home did not say what its own page said: the same
 * fault as the two volumes of 23/12 («La carta mostra volume differente perché?»).
 */
class SetBestsTest {

    private static final String BENCH = "c:Bench|2kg";
    private static final Instant TWO_WEEKS_AGO = Instant.parse("2026-12-10T17:00:00Z");
    private static final Instant LAST_WEEK = Instant.parse("2026-12-17T17:00:00Z");

    private final SetBests bests = new SetBests(List.of(
            new SetBest(BENCH, Instant.parse("2026-05-01T17:00:00Z"), 120, 90),
            new SetBest(BENCH, Instant.parse("2026-11-20T17:00:00Z"), 70, 50),
            new SetBest(BENCH, TWO_WEEKS_AGO, 76, 60),
            new SetBest(BENCH, LAST_WEEK, 89, 70),
            new SetBest("c:Curl|2kg", LAST_WEEK, 20, 15)));

    @Test
    @DisplayName("il meglio fino a un allenamento: lui compreso, non quelli dopo, non oltre 180 giorni prima")
    void theBestUpToAWorkout() {
        assertThat(bests.until(TWO_WEEKS_AGO)).as("not last week's record, not the one of May").containsOnlyKeys(BENCH)
                .containsEntry(BENCH, 76.0);
        assertThat(bests.until(LAST_WEEK)).containsEntry(BENCH, 89.0).containsEntry("c:Curl|2kg", 20.0);
        assertThat(bests.until(Instant.parse("2026-06-01T17:00:00Z"))).containsEntry(BENCH, 120.0);
        assertThat(bests.until(null)).as("without a start: all of them").containsEntry(BENCH, 120.0);
        assertThat(SetBests.none().until(LAST_WEEK)).isEmpty();
    }

    @Test
    @DisplayName("il record da battere: di tutto lo storico, anche oltre 180 giorni, e mai quello dell'allenamento stesso")
    void theRecordBeforeAWorkout() {
        assertThat(bests.of(LAST_WEEK).records()).as("il primo curl non ha niente da battere").containsOnlyKeys(BENCH)
                .containsEntry(BENCH, 90.0);
        assertThat(bests.of(Instant.parse("2026-05-01T17:00:00Z")).records()).isEmpty();
        assertThat(bests.of(LAST_WEEK).best()).isEqualTo(bests.until(LAST_WEEK));
        assertThat(bests.of(null).records()).isEmpty();
    }
}
