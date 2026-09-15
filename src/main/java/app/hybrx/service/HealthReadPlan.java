package app.hybrx.service;

import app.hybrx.dto.HealthReadWindow;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** A seven-day foreground read has bounded cost and needs no historical/background permission. */
public final class HealthReadPlan {
    private HealthReadPlan() {}

    public static List<HealthReadWindow> windows(ZoneId zone, Instant now) {
        var today = now.atZone(zone).toLocalDate();
        var windows = new ArrayList<HealthReadWindow>();
        for (int offset = 6; offset >= 0; offset--) {
            var date = today.minusDays(offset);
            var start = date.atStartOfDay(zone).toInstant();
            var end = date.plusDays(1).atStartOfDay(zone).toInstant();
            if (end.isAfter(now)) end = now;
            if (end.isAfter(start)) windows.add(new HealthReadWindow(date, start, end));
        }
        return List.copyOf(windows);
    }
}
