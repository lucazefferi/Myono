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
                        DashboardBox.LAST_SESSION);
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
     * The eating card is still left out, and since 01/12 for the first reason again.
     *
     * <p>It was left out because it could not act on the flag: it wrote nothing until the athlete pressed a button. From
     * September to 01/12 it wrote the morning advice on its own, and leaving it out was a decision about cost - a workout
     * would have spent a completion rewriting the day's eating advice. Since 01/12 it is written only by its button again
     * (Davide: «Alimentazione deve essere a zero»), so marking it would set a column nothing reads.
     */
    @Test
    @DisplayName("the eating card is not rewritten by a workout: only its button writes it")
    void nutritionIsNotRewrittenByAWorkout() {
        assertThat(invalidatedByAWorkout()).doesNotContain(DashboardBox.NUTRITION);
        assertThat(DashboardBox.NUTRITION.writesUnprompted())
                .as("it does not write on its own")
                .isFalse();
        assertThat(DashboardBox.NUTRITION.isAskable())
                .as("the athlete has a button for it, the only way to get it")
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
        // The last session has a button since 01/12 and is still marked: for it the mark writes nothing - it is not written
        // unprompted - and hides the reading of the workout before (DashboardCommentService.stored).
        assertThat(invalidatedByAWorkout()).filteredOn(box -> box.writesUnprompted())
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
