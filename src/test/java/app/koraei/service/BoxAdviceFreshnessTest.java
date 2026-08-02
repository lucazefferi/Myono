package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.koraei.event.ActivityImportedEvent;
import app.koraei.model.DashboardBox;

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
     * Not an omission. The nutrition card is written only when the athlete presses "close the day",
     * and {@code BoxAdvice.needsRewriting} answers false for it whatever the flag says — so marking
     * it would write a column nothing reads.
     */
    @Test
    @DisplayName("the nutrition card is left alone, because its button is what writes it")
    void nutritionWaitsForItsButton() {
        assertThat(invalidatedByAWorkout()).doesNotContain(DashboardBox.NUTRITION);
        assertThat(DashboardBox.NUTRITION.isOnRequest()).isTrue();
    }

    /**
     * Every box named here has to actually honour the flag. {@code DAILY} and {@code WEEKLY} check
     * it alongside their own clock; a box that quietly disregarded it would be marked, look
     * refreshed in the database, and go on printing yesterday's sentence.
     */
    @Test
    @DisplayName("every box marked stale is one that acts on being marked")
    void theyAllActOnTheFlag() {
        assertThat(invalidatedByAWorkout())
                .allSatisfy(box -> assertThat(box.isOnRequest())
                        .as("%s ignores staleness, so marking it does nothing", box)
                        .isFalse());
    }
}
