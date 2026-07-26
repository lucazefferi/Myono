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
    }
}
