package app.koraei.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The weekly target, drawn across the volume chart.
 *
 * <p>The bars say how the weeks compare with each other. The line says whether they were enough, which
 * is the question the athlete actually has — and until now they answered it by reading a percentage
 * underneath and doing the comparison themselves.
 *
 * <p>Two things have to hold for the line to be worth drawing, and both are what this pins: it must
 * land inside the chart even for an athlete who has never reached the goal, and it must not appear at
 * all when the yardstick is not a goal. The fallback yardstick is the median of the athlete's own weeks
 * — a line labelled "target" across that would be a goal nobody set.
 */
class TargetLineTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path DASHBOARD = Path.of("src/main/resources/templates/dashboard/index.html");

    /** A chart of total bars, scaled the way {@code DashboardService} scales them. */
    private static DashboardSummary totals(double targetKm, boolean fromTarget, double... weekKm) {
        double scale = fromTarget ? targetKm : 0;
        for (double km : weekKm) {
            scale = Math.max(scale, km);
        }
        List<DashboardSummary.WeeklyVolumePoint> weeks = new java.util.ArrayList<>();
        for (double km : weekKm) {
            weeks.add(new DashboardSummary.WeeklyVolumePoint(
                    "01/01", km, 3600, 3, scale > 0 ? km * 100.0 / scale : 0,
                    (int) Math.round(km * 100 / targetKm), List.of()));
        }
        return new DashboardSummary(0, 0, null, weeks,
                new DashboardSummary.VolumeBasis(targetKm, fromTarget), List.of(), List.of(), null);
    }

    /**
     * The line sits where the target is, in the chart's own scale.
     *
     * <p>40 km target, best week 50 km: the top of the chart is 50, so the target is at 80% of it.
     */
    @Test
    @DisplayName("the line lands at the target's height in the chart's scale")
    void theLineIsWhereTheTargetIs() {
        assertThat(totals(40, true, 20, 50, 35).volumeTargetLineClass()).isEqualTo("line-80");
    }

    /**
     * And it is still on the chart for an athlete who has never got there.
     *
     * <p>This is the case that matters, and the one a naive implementation gets wrong: scaled to the
     * busiest week alone, a target nobody reached is above the top of the chart. The scale includes the
     * target, so the line is the top and every bar is honestly short of it.
     */
    @Test
    @DisplayName("a target never reached is the top of the chart, not off it")
    void anUnreachedTargetIsStillDrawn() {
        DashboardSummary summary = totals(40, true, 10, 22, 18);

        assertThat(summary.volumeTargetLineClass()).isEqualTo("line-100");
        // And the bars are drawn against it: 22 of 40 is a bar just over half height.
        assertThat(summary.weeklyVolumes().get(1).heightClass()).isEqualTo("bar-55");
    }

    /** Nothing to draw when the yardstick is the athlete's usual week rather than a goal. */
    @Test
    @DisplayName("no line when the basis is the athlete's median, not a declared target")
    void noLineWithoutATarget() {
        assertThat(totals(40, false, 20, 50).volumeTargetLineClass()).isNull();
        assertThat(totals(0, true, 20, 50).volumeTargetLineClass()).isNull();
    }

    /**
     * On the per-discipline chart the bars are already percentages of their own targets, so the line is
     * simply where 100% falls.
     */
    @Test
    @DisplayName("the per-discipline line is where 100% of target falls")
    void theDisciplineLineIsAtFullTarget() {
        // A discipline at 125% of its target, drawn at full height: the chart's top is 125%, so the
        // target is at 80% of the height. The same arithmetic the service does, from the other end.
        DashboardSummary.DisciplineBar bar =
                new DashboardSummary.DisciplineBar("RUNNING", true, 50, 4, 125, 100, 1);
        DashboardSummary summary = new DashboardSummary(0, 0, null,
                List.of(new DashboardSummary.WeeklyVolumePoint("01/01", 50, 3600, 4, 100, 125,
                        List.of(bar))),
                new DashboardSummary.VolumeBasis(0, false), List.of(), List.of(), null);

        assertThat(summary.disciplineTargetLineClass()).isEqualTo("line-80");
    }

    /** And none when no discipline has declared a target, which is also when no percentage is shown. */
    @Test
    @DisplayName("no per-discipline line when no discipline has a target")
    void noDisciplineLineWithoutTargets() {
        DashboardSummary.DisciplineBar bar =
                new DashboardSummary.DisciplineBar("RUNNING", true, 50, 4, null, 0, 1);
        DashboardSummary summary = new DashboardSummary(0, 0, null,
                List.of(new DashboardSummary.WeeklyVolumePoint("01/01", 50, 3600, 4, 0, null,
                        List.of(bar))),
                new DashboardSummary.VolumeBasis(0, false), List.of(), List.of(), null);

        assertThat(summary.disciplineTargetLineClass()).isNull();
    }

    /**
     * The line is drawn behind the bars, and by a class rather than a style attribute.
     *
     * <p>Behind, because a bar that clears the target should cover the line — that is what makes it read
     * as a threshold rather than as a fence. By a class, because the Content-Security-Policy allows no
     * inline styles: a chart drawn with {@code style="height: 80%"} does not render at all.
     */
    @Test
    @DisplayName("the line is a class, drawn behind the bars, in its own height steps")
    void theLineIsDrawnWithinTheCsp() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);

        assertThat(css).contains(".volume-bar .volume-fill { position: relative; z-index: 1; }");
        int rule = css.indexOf(".volume-target {");
        assertThat(rule).isGreaterThan(0);
        assertThat(css.substring(rule, css.indexOf('}', rule)))
                .contains("position: absolute")
                .contains("bottom: 0")
                .contains("border-top: 1px dashed");
        // Its own steps: the bar-N classes set a width as well, which would shrink the line.
        assertThat(css).contains(".line-0 { height: 0; }").contains(".line-100 { height: 100%; }");

        assertThat(Files.readString(DASHBOARD, StandardCharsets.UTF_8))
                .as("both charts draw it, each from its own class")
                .contains("${summary.disciplineTargetLineClass()}")
                .contains("${summary.volumeTargetLineClass()}");
    }
}
