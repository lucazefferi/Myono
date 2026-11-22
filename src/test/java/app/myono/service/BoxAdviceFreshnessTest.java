package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.event.ActivityImportedEvent;
import app.myono.event.ActivityLapsWritten;
import app.myono.model.DashboardBox;

/**
 * What a new workout makes out of date.
 *
 * <p>The complaint behind this was that the coach's advice went on describing the situation before
 * the workout: a run landed, the athlete opened the dashboard, and the load tile's sentence was
 * still the one written that morning against a different week.
 *
 * <p>It was true, and it was a deliberate choice that had stopped being right. The listener named
 * two boxes out of four, on the reasoning that a rolling seven-day figure barely moves for one run.
 * Two things changed underneath that reasoning: the load tile shows this week against the usual
 * week rather than an eight-week average, so it moves a great deal per session, and every box is
 * now handed the same seven days of training before its own figures, so a workout changes the input
 * to all of them at once.
 */
class BoxAdviceFreshnessTest {

    private final DashboardCommentService advice = mock(DashboardCommentService.class);
    private final BoxAdviceFreshness freshness = new BoxAdviceFreshness(advice);
    private final UUID athlete = UUID.randomUUID();

    @SuppressWarnings("unchecked")
    private List<DashboardBox> invalidatedByAWorkout() {
        freshness.onActivityImported(new ActivityImportedEvent(athlete, UUID.randomUUID()));

        ArgumentCaptor<DashboardBox[]> boxes = ArgumentCaptor.forClass(DashboardBox[].class);
        verify(advice).markStale(eq(athlete), boxes.capture());
        return List.of(boxes.getValue());
    }

    @Test
    @DisplayName("a workout invalidates every box the page writes on its own")
    void everythingTheDashboardWritesUnasked() {
        assertThat(invalidatedByAWorkout())
                .containsExactlyInAnyOrder(
                        DashboardBox.LOAD,
                        DashboardBox.VOLUME,
                        DashboardBox.LAST_SESSION,
                        DashboardBox.PLANS);
    }

    /**
     * The load tile is the one this was reported about. It reads "this week is at 162% of your
     * usual week", which one more session can carry to 190% — the fastest-moving figure on the
     * page, and the one that was refreshing once a day.
     */
    @Test
    @DisplayName("the load tile is included, because it is what moves most per session")
    void theLoadTileIsIncluded() {
        assertThat(invalidatedByAWorkout()).contains(DashboardBox.LOAD);
    }

    /**
     * The eating card is still left out, and the reason has changed.
     *
     * <p>It used to be left out because it could not act on the flag: it wrote nothing until the
     * athlete pressed "close the day", so marking it set a column nothing read. It writes on its own
     * now — the morning advice — which means marking it <em>would</em> work, and that is exactly why
     * it must not be marked. A workout would silently spend a completion rewriting the day's eating
     * advice, twice over on a day with two sessions, without anybody asking.
     *
     * <p>So this assertion has gone from "it cannot" to "we choose not to", and the test is worth
     * more than it was: nothing in the code stops somebody adding it now, and this is what would
     * object.
     */
    @Test
    @DisplayName("the eating card is not rewritten by a workout, though it now could be")
    void nutritionIsNotRewrittenByAWorkout() {
        assertThat(invalidatedByAWorkout()).doesNotContain(DashboardBox.NUTRITION);
        assertThat(DashboardBox.NUTRITION.writesUnprompted())
                .as("it does write on its own, so leaving it out is a decision about cost")
                .isTrue();
        assertThat(DashboardBox.NUTRITION.isAskable())
                .as("and the athlete has a button for it, which is the cheap way to get the same thing")
                .isTrue();
    }

    /**
     * No box that would spend a completion on its own is marked by a workout.
     *
     * <p>This assertion used to read "every box marked stale is one that acts on being marked", and it
     * was never quite true: VOLUME and PLANS are {@code Refresh.NEVER}, so marking them sets a column
     * that nothing consults. It passed because it was written in terms of a method that happened to be
     * false for them as well. Harmless, and left as it is rather than quietly widened here — but worth
     * saying out loud, because two of the four names in that array do nothing.
     *
     * <p>What is worth asserting is the property that costs money if it breaks: the one box with a
     * button of its own is not on the list, so training never triggers an unrequested rewrite of the
     * day's eating advice.
     */
    @Test
    @DisplayName("no box a workout marks is one the athlete would rather ask for themselves")
    void nothingAskableIsMarked() {
        assertThat(invalidatedByAWorkout())
                .allSatisfy(box -> assertThat(box.isAskable())
                        .as("%s has its own button; marking it spends a completion unasked", box)
                        .isFalse());
    }

    /**
     * I giri arrivati dopo, da uno screenshot o dal telefono (22/11): l'impronta guarda id, inizio e durata, che non si
     * muovono, e il commento che chiedeva gli screenshot restava lì anche dopo averli caricati. Solo l'ultima sessione: gli
     * altri riquadri i giri non li leggono, e riscriverli costerebbe senza cambiare niente.
     */
    @Test
    @DisplayName("i giri arrivati su un allenamento fanno riscrivere il commento dell'ultima sessione, e solo quello")
    @SuppressWarnings("unchecked")
    void lapsMakeTheLastSessionStale() {
        freshness.onLapsWritten(new ActivityLapsWritten(athlete, UUID.randomUUID()));

        ArgumentCaptor<DashboardBox[]> boxes = ArgumentCaptor.forClass(DashboardBox[].class);
        verify(advice).markStale(eq(athlete), boxes.capture());
        assertThat(List.of(boxes.getValue())).containsExactly(DashboardBox.LAST_SESSION);
    }
}
