package app.koraei.service;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.ActivityFilter;
import app.koraei.dto.DashboardSummary;
import app.koraei.repository.ActivityQueryRepository;

/**
 * Builds the dashboard figures (RF-09).
 *
 * <p>Cached for fifteen minutes per athlete. What is cached is a handful of computed numbers, not
 * entities: recomputing them is pure arithmetic over the database, so a stale or missing cache is
 * only ever a matter of speed, never of correctness. The entry is also dropped the moment an
 * import completes, so new data shows up immediately rather than up to fifteen minutes later.
 */
@Service
public class DashboardService {

    /** Weeks of history in the volume chart (spec RF-09). */
    private static final int VOLUME_WEEKS = 8;

    /** Recent sessions listed under the widgets. */
    private static final int RECENT_ACTIVITIES = 5;

    private static final DateTimeFormatter WEEK_LABEL = DateTimeFormatter.ofPattern("dd/MM");

    private final ActivityQueryRepository activities;

    public DashboardService(ActivityQueryRepository activities) {
        this.activities = activities;
    }

    /**
     * @param userId the athlete, always resolved server-side; it is also the cache key, which is
     *     what keeps one athlete's dashboard from ever being served to another
     */
    @Cacheable(value = "dashboardSummary", key = "#userId")
    @Transactional(readOnly = true)
    public DashboardSummary summaryFor(UUID userId) {
        double acute = activities.trainingLoadOverLastDays(userId, 7);
        double chronicTotal = activities.trainingLoadOverLastDays(userId, 28);
        // Chronic load is a weekly average, so the two numbers are directly comparable.
        double chronic = chronicTotal / 4.0;

        // Without a baseline the ratio is meaningless rather than zero - a first week of training
        // is not "infinitely" harder than nothing.
        Double ratio = chronic > 0 ? acute / chronic : null;

        var weeks = activities.weeklyVolumes(userId, VOLUME_WEEKS);
        // Bars are scaled against the busiest week shown, so the shape reads the same whether the
        // athlete covers 10 km or 100 km a week.
        double busiestWeekMeters = weeks.stream()
                .mapToDouble(ActivityQueryRepository.WeeklyVolume::distanceMeters)
                .max()
                .orElse(0);

        List<DashboardSummary.WeeklyVolumePoint> volumes = weeks.stream()
                .map(week -> new DashboardSummary.WeeklyVolumePoint(
                        WEEK_LABEL.format(week.weekStart().atZone(ZoneOffset.UTC)),
                        week.distanceMeters() / 1000.0,
                        week.durationSeconds(),
                        week.sessions(),
                        busiestWeekMeters > 0 ? week.distanceMeters() * 100.0 / busiestWeekMeters : 0))
                .toList();

        var recent = activities.findPage(userId, ActivityFilter.none(), RECENT_ACTIVITIES, 0);

        return new DashboardSummary(acute, chronic, ratio, volumes, recent);
    }

    /**
     * Drops an athlete's cached figures.
     *
     * <p>Called when their data changes - a completed import, a deleted activity - so the next
     * page load recomputes instead of showing numbers that no longer match the database.
     */
    @CacheEvict(value = "dashboardSummary", key = "#userId")
    public void invalidate(UUID userId) {
        // The annotation does the work; the empty body is the clearest way to express it.
    }
}
