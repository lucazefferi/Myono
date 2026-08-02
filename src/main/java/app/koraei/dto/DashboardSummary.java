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
        VolumeBasis volumeBasis,
        List<ActivitySummary> recentActivities) {

    /**
     * What a week's volume is being measured against, so the chart can say "82%" and mean it.
     *
     * <p>Kilometres alone do not tell an athlete whether a week was good. Eighty is a light week
     * for one person and a personal best for another, and neither of them can read that off a bar
     * labelled "80 km".
     *
     * <p>Two possible yardsticks and both are the athlete's own. Their declared weekly target, when
     * they have set one on the profile — that is what they are aiming at, so it is the right
     * denominator. Otherwise the median of their completed weeks, which is what they actually do.
     *
     * <p>What there is not, deliberately, is a "percentage of your potential". This application has
     * no measurement of anybody's potential; inventing one would be the same class of number as
     * the calorie figures it refuses to make up, dressed as sports science.
     *
     * @param weeklyKm the denominator
     * @param fromTarget true when it is the athlete's declared target, false when it is their usual
     */
    public record VolumeBasis(double weeklyKm, boolean fromTarget) {

        /** Whether there is anything to measure against at all. */
        public boolean exists() {
            return weeklyKm > 0;
        }
    }

    /**
     * A single 0-100 figure for "how ready does your training load suggest you are?".
     *
     * <p>Derived from the acute:chronic ratio — the last 7 days of load against the athlete's usual
     * week — which is the one recovery signal this MVP can compute from uploaded files alone.
     * Sports science treats roughly 0.8–1.3 as the range where training matches what the body has
     * adapted to, and above about 1.5 as where injuries start to cluster.
     *
     * <p>Below that range the score stays at 100, and that is a deliberate correction. The first
     * version treated "trained less than usual" as reduced readiness, so an athlete who had rested
     * all week — ratio 0.00 — was told 64/100, "caution". That is backwards: someone who has not
     * trained is the most ready to train, not the least. The curve now only falls in the direction
     * that actually costs readiness, which is accumulating fatigue faster than the body adapts.
     *
     * <p>Resting for a long time does have a cost, but it is lost fitness, not lost readiness.
     * That is a different message, and {@link #readinessLabel()} carries it rather than hiding it
     * inside this number.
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
        // Anything at or below the top of the adapted range is full readiness: rested and
        // well-matched weeks are both states in which an athlete can train hard.
        if (acuteChronicRatio <= ADAPTED_MAX) {
            return 100;
        }
        // Past it the score falls steeply, so that the conventional warning line (1.5) lands
        // clearly inside "caution" rather than still reading as "ready".
        double score = 100 - (acuteChronicRatio - ADAPTED_MAX) * FALL_PER_UNIT_OVER;
        return (int) Math.round(Math.max(10, Math.min(100, score)));
    }

    /**
     * This week's load as a percentage of the athlete's usual week.
     *
     * <p>The same acute:chronic ratio, in a unit people already own. The tiles used to print "249
     * punti carico" beside "279 punti carico" and a third tile reading "0,88 rapporto", and the
     * athlete's verdict was that it was not understandable - which is fair, because a load point is
     * an arbitrary quantity. 249 means nothing. Neither does 279. Only their relationship does, and
     * that is what this returns: <b>88% of your usual week</b>, which needs no explaining.
     *
     * <p>The raw figures are not discarded, they are demoted - they live inside the "?" beside the
     * heading, where whoever wants to check the arithmetic can find them and nobody else has to
     * read them.
     *
     * <p>Percent rather than the 0.88 the ratio already was, because a decimal below one reads as a
     * fraction of something and invites the question "of what". A percentage carries its own
     * denominator in the way people are used to.
     *
     * @return the percentage, or null when there is not enough history for a usual week
     */
    public Integer loadPercentOfUsual() {
        return acuteChronicRatio == null ? null : (int) Math.round(acuteChronicRatio * 100);
    }

    /** Top of the range where load matches what the body has adapted to. */
    private static final double ADAPTED_MAX = 1.3;

    /**
     * How fast the score falls once past {@link #ADAPTED_MAX}. Chosen so that 1.5 — the ratio at
     * which {@link #isLoadSpiking()} raises a warning — scores 70, i.e. "caution" and not "ready".
     * The two signals must not contradict each other on screen.
     */
    private static final double FALL_PER_UNIT_OVER = 150;

    /**
     * A one-word reading of the state, for the label under the ring.
     *
     * <p>{@code rested} is its own state rather than a high {@code ready}: a week with no training
     * at all deserves to be named, because "Ready 100" over an empty week invites a hard session
     * from someone who may be coming back from illness or injury, and says nothing about the
     * fitness a long gap costs.
     *
     * @return an i18n key suffix: {@code rested}, {@code ready}, {@code caution}, {@code easeOff}
     *     or {@code unknown}
     */
    public String readinessLabel() {
        Integer score = readiness();
        if (score == null) {
            return "unknown";
        }
        if (acuteLoad <= 0) {
            return "rested";
        }
        if (score >= 75) {
            return "ready";
        }
        return score >= 45 ? "caution" : "easeOff";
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
            String weekLabel, double distanceKm, int durationSeconds, int sessions,
            double percentOfMax, Integer percentOfBasis) {

        /**
         * The effort figure the bar is labelled with, or null when there is nothing to compare to.
         *
         * <p>The bar's height still comes from {@link #percentOfMax} — scaled against the busiest
         * week on screen, so the shape of a training block reads the same whatever the numbers are,
         * and a week over target is visibly over rather than clipped at the top.
         */
        public boolean hasEffort() {
            return percentOfBasis != null;
        }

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
