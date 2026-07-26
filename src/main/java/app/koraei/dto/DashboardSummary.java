package app.koraei.dto;

import java.util.List;

/**
 * The figures shown on the dashboard (RF-09).
 *
 * @param acuteLoad      training load of the last 7 days
 * @param chronicLoad    average weekly load over the last 28 days, i.e. the athlete's usual volume
 * @param acuteChronicRatio acute divided by chronic, or null when there is not enough history
 * @param weeklyVolumes  the last weeks of training, oldest first
 * @param recentActivities the five most recent sessions
 */
public record DashboardSummary(
        double acuteLoad,
        double chronicLoad,
        Double acuteChronicRatio,
        List<WeeklyVolumePoint> weeklyVolumes,
        List<ActivitySummary> recentActivities) {

    /**
     * A single 0-100 figure for "how ready does the training load suggest you are?".
     *
     * <p>Derived from the acute:chronic ratio, which is the one recovery signal the MVP can
     * compute from uploaded files alone. Sports science treats roughly 0.8-1.3 as the range where
     * training load matches what the body has adapted to; well above it means ramping up faster
     * than adaptation, well below it means detraining.
     *
     * <p>Deliberately a rough, explainable curve rather than a precise-looking number. It is not a
     * medical assessment, and the interface says so — a real readiness score would need sleep,
     * resting heart rate and HRV, none of which this MVP collects.
     *
     * @return 0-100, or {@code null} when there is not enough history to say anything honest
     */
    public Integer readiness() {
        if (acuteChronicRatio == null) {
            return null;
        }
        double ratio = acuteChronicRatio;
        double score;
        if (ratio >= 0.8 && ratio <= 1.3) {
            score = 100;                                   // load matches recent adaptation
        } else if (ratio > 1.3) {
            score = 100 - (ratio - 1.3) * 110;             // ramping up: falls quickly
        } else {
            score = 100 - (0.8 - ratio) * 45;              // training less than usual: falls gently
        }
        return (int) Math.round(Math.max(10, Math.min(100, score)));
    }

    /**
     * A one-word reading of {@link #readiness()}, for the label inside the ring.
     *
     * @return an i18n key suffix: {@code ready}, {@code caution} or {@code rest}
     */
    public String readinessLabel() {
        Integer score = readiness();
        if (score == null) {
            return "unknown";
        }
        if (score >= 75) {
            return "ready";
        }
        return score >= 45 ? "caution" : "rest";
    }

    /**
     * How much of the ring to fill, as a stroke offset.
     *
     * <p>Computed here rather than in the template: a view should place values, not do geometry.
     *
     * @param circumference the ring's full circumference in SVG units
     */
    public double readinessDashOffset(double circumference) {
        Integer score = readiness();
        return circumference * (1 - (score == null ? 0 : score) / 100.0);
    }

    /**
     * Whether the ratio suggests the athlete is ramping up faster than their body is adapting.
     *
     * <p>Above 1.5 is the conventional warning line: training much harder this week than the
     * recent norm is when injuries tend to happen. It is a prompt to look, not a diagnosis.
     */
    public boolean isLoadSpiking() {
        return acuteChronicRatio != null && acuteChronicRatio > 1.5;
    }

    public boolean hasData() {
        return !recentActivities.isEmpty();
    }

    /**
     * One bar of the weekly volume chart.
     *
     * @param percentOfMax height relative to the tallest week on screen, 0-100. Computed here
     *     rather than in the template: a view should place values, not derive them
     */
    public record WeeklyVolumePoint(
            String weekLabel, double distanceKm, int durationSeconds, int sessions, double percentOfMax) {

        /**
         * The CSS class that gives this bar its height, e.g. {@code bar-85}.
         *
         * <p>The obvious implementation is {@code style="height:85%"} in the template, and that is
         * what this replaced — it silently did nothing. Our Content-Security-Policy is
         * {@code style-src 'self'} with no {@code 'unsafe-inline'}, and that blocks {@code style}
         * attributes just as firmly as it blocks {@code <style>} blocks, so every bar collapsed to
         * its border. The choice was to punch a hole in the policy for one chart or to stop
         * generating styles at runtime; the policy is worth more than exact bar heights.
         *
         * <p>Rounding to 5% steps keeps this to 21 classes in the stylesheet. At the size these
         * bars are drawn, 5% is under two pixels — nothing an athlete could read off the chart.
         */
        public String heightClass() {
            int clamped = (int) Math.max(0, Math.min(100, Math.round(percentOfMax)));
            return "bar-" + (Math.round(clamped / 5.0) * 5);
        }
    }
}
