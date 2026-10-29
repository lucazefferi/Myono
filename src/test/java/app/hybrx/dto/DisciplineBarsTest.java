package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DashboardSummary.DisciplineBar;

/**
 * The athlete's disciplines in their colours, for the legend.
 *
 * <p>They were the bars of the weekly volume chart, one per discipline side by side; the chart left the
 * home on 28/09, and on 03/10 its heights and percentages left too, with the tests that pinned them.
 *
 * <p>What is pinned here is what would be silently wrong rather than visibly broken: a colour that moves
 * between two weeks, and the split appearing for an athlete with one discipline.
 */
class DisciplineBarsTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/DashboardService.java");
    private static final Path STYLESHEET = Path.of("src/main/resources/static/css/app.css");

    /**
     * A single discipline keeps the palette colour the athlete chose.
     *
     * <p>Asked for in those words. {@code vol-accent} is the class that means "leave it alone", and the
     * test exists because a future variant list is exactly where somebody would start numbering from
     * zero and paint every athlete's colours fluo pink.
     */
    @Test
    @DisplayName("one discipline is drawn in the athlete's own accent, several in fluo variants")
    void theColourClassFollowsThePalette() {
        assertThat(bar("RUNNING", 0).colourClass()).isEqualTo("vol-accent");
        assertThat(bar("RUNNING", 1).colourClass()).isEqualTo("vol-c1");
        assertThat(bar("STRENGTH", 7).colourClass()).isEqualTo("vol-c7");
    }

    /** And every variant the code can produce is a colour the stylesheet actually defines. */
    @Test
    @DisplayName("every colour class the code emits exists in the stylesheet")
    void everyVariantIsDefined() throws IOException {
        String css = Files.readString(STYLESHEET, StandardCharsets.UTF_8);

        for (int variant = 1; variant <= 7; variant++) {
            assertThat(css)
                    .as("the class for discipline number " + variant)
                    .contains(".vol-c" + variant + " {");
        }
        assertThat(read(SERVICE))
                .as("and the code never numbers past them: the index wraps at the last variant")
                .contains("(i % COLOUR_VARIANTS) + 1")
                .contains("private static final int COLOUR_VARIANTS = 7;");
    }

    /**
     * An athlete with one discipline is not split.
     *
     * <p>There is nothing to tell apart, and the empty list is what turns off this half of the legend.
     */
    @Test
    @DisplayName("fewer than two disciplines means no split and no legend")
    void oneDisciplineIsNotSplit() throws IOException {
        assertThat(read(SERVICE)).contains("if (declared.size() < 2) {");

        DashboardSummary.WeeklyVolumePoint total = week(List.of());
        assertThat(total.isSplitByDiscipline()).isFalse();
        assertThat(week(List.of(bar("RUNNING", 1))).isSplitByDiscipline()).isTrue();
    }

    /**
     * The legend is taken from a week rather than assembled a second time.
     *
     * <p>The query builds a grid of every week crossed with every discipline, so any week carries the
     * full set in the same order — and the order is what ties a colour to a name. Deriving it twice
     * would be two places for that order to drift apart, and the symptom would be a legend calling
     * the pink bar lifting.
     */
    @Test
    @DisplayName("the legend names the disciplines in the same order the bars are drawn")
    void theLegendComesFromTheBars() {
        List<DisciplineBar> both = List.of(bar("RUNNING", 1), bar("STRENGTH", 2));

        assertThat(summaryWith(nine(both)).disciplineLegend()).containsExactlyElementsOf(both);
        assertThat(summaryWith(nine(List.of())).disciplineLegend())
                .as("nothing to tell apart, so nothing is drawn")
                .isEmpty();
    }

    /** The message key and the CSS suffix are the same lower-cased sport id, on purpose. */
    @Test
    @DisplayName("the discipline's name is looked up by its own id")
    void theMessageKeyFollowsTheSportId() {
        assertThat(bar("RUNNING", 1).messageSuffix()).isEqualTo("running");
        assertThat(bar("STRENGTH", 2).messageSuffix()).isEqualTo("strength");
    }

    // ---------- fixtures ----------

    private static DisciplineBar bar(String sportId, int colourIndex) {
        return new DisciplineBar(sportId, colourIndex);
    }

    private static DashboardSummary.WeeklyVolumePoint week(List<DisciplineBar> disciplines) {
        return new DashboardSummary.WeeklyVolumePoint("01/01", 14, 2, disciplines);
    }

    private static List<DashboardSummary.WeeklyVolumePoint> nine(List<DisciplineBar> disciplines) {
        List<DashboardSummary.WeeklyVolumePoint> weeks = new java.util.ArrayList<>();
        for (int i = 0; i < 9; i++) {
            weeks.add(new DashboardSummary.WeeklyVolumePoint(
                    "0" + (i + 1) + "/01", 14, 2, disciplines));
        }
        return List.copyOf(weeks);
    }

    /** Only the weeks are populated: nothing else on the summary is under test here. */
    private static DashboardSummary summaryWith(List<DashboardSummary.WeeklyVolumePoint> weeks) {
        return new DashboardSummary(0, null, weeks, List.of(), List.of(), null, app.hybrx.dto.ConditionToday.none());
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
