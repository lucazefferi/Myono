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
 * One bar per discipline, side by side, in the athlete's colours.
 *
 * <p>Asked for as running beside lifting instead of a single total, and the one decision it forced is
 * what the height of a bar means. Running is counted in kilometres and lifting is not; 14 km drawn
 * beside 90 minutes is a chart about nothing, which is why this card used to show one sport at a
 * time. What every discipline has is a target, so a bar's height is <b>its own percentage of its own
 * weekly target</b> and the absolute figure goes underneath in the unit the athlete recognises.
 *
 * <p>What is pinned here is everything that would be silently wrong rather than visibly broken: a
 * colour that moves between two weeks, a bar drawn against a denominator nobody set, and the split
 * appearing for an athlete with one discipline — for whom it would draw the same chart twice.
 */
class DisciplineBarsTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/DashboardService.java");
    private static final Path STYLESHEET = Path.of("src/main/resources/static/css/app.css");

    /**
     * A single discipline keeps the palette colour the athlete chose.
     *
     * <p>Asked for in those words. {@code vol-accent} carries no colour of its own — the base bar
     * gradient already derives from {@code --accent} — so this is the class that means "leave it
     * alone", and the test exists because a future variant list is exactly where somebody would
     * start numbering from zero and paint every athlete's chart fluo pink.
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
     * Heights are classes, not style attributes.
     *
     * <p>The Content-Security-Policy is {@code style-src 'self'}, which drops a style attribute
     * silently — a chart written that way renders every bar at zero and nothing in the log says why.
     */
    @Test
    @DisplayName("a bar's height is a class in 5% steps, clamped to the chart")
    void theHeightIsAClass() {
        assertThat(bar(0).heightClass()).isEqualTo("bar-0");
        assertThat(bar(93).heightClass()).isEqualTo("bar-95");
        assertThat(bar(32).heightClass()).isEqualTo("bar-30");
        assertThat(bar(100).heightClass()).isEqualTo("bar-100");
        assertThat(bar(180).heightClass())
                .as("over the tallest bar is not a thing, but clamping beats an undefined class")
                .isEqualTo("bar-100");
        assertThat(bar(-4).heightClass()).isEqualTo("bar-0");
    }

    /**
     * A discipline with no target gets no percentage, and the template asks before printing one.
     *
     * <p>The alternative is a figure measured against a denominator we invented, which is the same
     * fault as the volume total measuring a walk against a running goal.
     */
    @Test
    @DisplayName("with no target declared there is no percentage to show")
    void noTargetMeansNoPercentage() {
        assertThat(bar("STRENGTH", 2).hasTarget()).isTrue();
        assertThat(new DisciplineBar("STRENGTH", false, 0, 2, null, 0, 2).hasTarget()).isFalse();
    }

    /**
     * The percentage is against the discipline's own target, in its own unit.
     *
     * <p>Kilometres where a distance target exists, sessions where the target is a count. Both
     * arithmetics live in the service, so they are read from the source: pinning them keeps a future
     * simplification from measuring gym sessions against a running distance.
     */
    @Test
    @DisplayName("distance disciplines count kilometres, session disciplines count sessions")
    void eachDisciplineIsMeasuredInItsOwnUnit() throws IOException {
        String service = read(SERVICE);

        assertThat(service)
                .as("metres to kilometres, then against the weekly kilometre target")
                .contains("week.distanceMeters() / 10.0 / discipline.weeklyKm().doubleValue()");
        assertThat(service)
                // In days with a session, not rows: two walks on one Monday are one day of the
                // target, as on the week's percentage beside it (scan, giro 3, S-167).
                .as("and a discipline counted in sessions is measured in days with a session")
                .contains("week.days() * 100.0 / discipline.weeklySessions()");
    }

    /**
     * Bars are scaled against the tallest on the whole chart, not the tallest in their own week.
     *
     * <p>Per-week scaling would put the biggest bar of every week at full height, so a week at 60%
     * of target and a week at 120% would be drawn identically — and comparing weeks is the only
     * reason this card is a chart rather than a number.
     *
     * <p>The yardstick is now the tallest bar <em>or the target, whichever is higher</em>. Two things
     * follow, and both are improvements the target line made necessary: the line is drawn at 100% and
     * has to be somewhere the chart can show it, and a bar's height stops meaning "compared with my
     * best week" and starts meaning "compared with what I said I would do", which is the same thing
     * the percentage underneath it has always meant.
     */
    @Test
    @DisplayName("the whole chart shares one yardstick, and the target is part of it")
    void everyWeekIsScaledAgainstTheSameTallestBar() throws IOException {
        assertThat(read(SERVICE))
                .contains("double tallest = standing.values().stream()")
                .contains("double scale = Math.max(tallest, 100);")
                .contains("double height = percent == null ? 0 : percent * 100.0 / scale;");
    }

    /**
     * An athlete with one discipline is not split.
     *
     * <p>Splitting it would draw the total bar again beside nothing, and the request was to compare
     * disciplines with each other. The empty list is also what turns off the legend and brings back
     * the "against your weekly target of 15 km" line, so this one condition governs three parts of
     * the card.
     */
    @Test
    @DisplayName("fewer than two disciplines means no split, no legend, and the total bars stay")
    void oneDisciplineIsNotSplit() throws IOException {
        assertThat(read(SERVICE)).contains("if (declared.size() < 2) {");

        DashboardSummary.WeeklyVolumePoint total = week(List.of());
        assertThat(total.isSplitByDiscipline()).isFalse();
        assertThat(week(List.of(bar("RUNNING", 1))).isSplitByDiscipline()).isTrue();
    }

    /**
     * A split chart draws fewer weeks, because the figures have to fit under the bars.
     *
     * <p>Measured on a 390px phone: nine weeks of two disciplines is eighteen bars, about 38 pixels
     * a column, and the browser breaks "14 km" in half. Five weeks is 66 pixels a column and still
     * the month of trend the card is for. The unsplit chart is untouched — one bar a week fits nine
     * of them perfectly well.
     */
    @Test
    @DisplayName("a split chart draws the last five weeks, an unsplit one draws them all")
    void aSplitChartIsShorter() {
        List<DashboardSummary.WeeklyVolumePoint> nineSplit = nine(List.of(bar("RUNNING", 1)));
        List<DashboardSummary.WeeklyVolumePoint> nineTotals = nine(List.of());

        assertThat(summaryWith(nineSplit).volumeChartWeeks()).hasSize(5);
        assertThat(summaryWith(nineTotals).volumeChartWeeks()).hasSize(9);
        assertThat(summaryWith(nineSplit).volumeChartWeeks())
                .as("the most recent five, so the newest week is still the last bar")
                .containsExactlyElementsOf(nineSplit.subList(4, 9));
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
        return new DisciplineBar(sportId, true, 14.0, 2, 93, 100, colourIndex);
    }

    private static DisciplineBar bar(double percentOfMax) {
        return new DisciplineBar("RUNNING", true, 14.0, 2, 93, percentOfMax, 1);
    }

    private static DashboardSummary.WeeklyVolumePoint week(List<DisciplineBar> disciplines) {
        return new DashboardSummary.WeeklyVolumePoint("01/01", 14, 2, 100, 93, disciplines);
    }

    private static List<DashboardSummary.WeeklyVolumePoint> nine(List<DisciplineBar> disciplines) {
        List<DashboardSummary.WeeklyVolumePoint> weeks = new java.util.ArrayList<>();
        for (int i = 0; i < 9; i++) {
            weeks.add(new DashboardSummary.WeeklyVolumePoint(
                    "0" + (i + 1) + "/01", 14, 2, 100, 93, disciplines));
        }
        return List.copyOf(weeks);
    }

    /** Only the volume chart is populated: nothing else on the summary is under test here. */
    private static DashboardSummary summaryWith(List<DashboardSummary.WeeklyVolumePoint> weeks) {
        return new DashboardSummary(0, null, weeks, null, List.of(), List.of(), null);
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
