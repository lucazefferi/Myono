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
import app.koraei.repository.UserDisciplineRepository;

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

    /** How many sessions the per-session chart draws, and how far back it looks for the sport. */
    private static final int SESSION_BARS = 8;
    private static final int SESSION_BAR_DAYS = 90;

    private final ActivityQueryRepository activities;
    private final UserDisciplineRepository disciplines;

    public DashboardService(ActivityQueryRepository activities,
            UserDisciplineRepository disciplines) {
        this.activities = activities;
        this.disciplines = disciplines;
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

        DashboardSummary.VolumeBasis basis = volumeBasis(userId, weeks);

        List<DashboardSummary.WeeklyVolumePoint> volumes = weeks.stream()
                .map(week -> new DashboardSummary.WeeklyVolumePoint(
                        WEEK_LABEL.format(week.weekStart().atZone(ZoneOffset.UTC)),
                        week.distanceMeters() / 1000.0,
                        week.durationSeconds(),
                        week.sessions(),
                        busiestWeekMeters > 0 ? week.distanceMeters() * 100.0 / busiestWeekMeters : 0,
                        basis.exists()
                                ? (int) Math.round(week.distanceMeters() / 10.0 / basis.weeklyKm())
                                : null))
                .toList();

        var recent = activities.findPage(userId, ActivityFilter.none(), RECENT_ACTIVITIES, 0);

        return new DashboardSummary(acute, chronic, ratio, volumes, basis, recent);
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

    /**
     * What this athlete's weeks are measured against.
     *
     * <p>Their declared weekly distance target when they set one — that is what they are aiming at,
     * so it is the honest denominator for "how did this week go". Only the distance sports carry
     * one; a target of three gym sessions is not kilometres and cannot be added to any.
     *
     * <p>Otherwise the median of their completed weeks. The median rather than the mean because one
     * enormous week or one week off would drag an average enough to make every other week's
     * percentage wrong, and the current week is excluded because it is still happening — comparing
     * Tuesday against a full week says nothing useful.
     *
     * @return a basis, possibly with a zero distance when there is neither a target nor a history
     */
    private DashboardSummary.VolumeBasis volumeBasis(
            UUID userId, List<ActivityQueryRepository.WeeklyVolume> weeks) {

        double declared = disciplines.findFor(userId).stream()
                .filter(discipline -> discipline.weeklyKm() != null)
                .mapToDouble(discipline -> discipline.weeklyKm().doubleValue())
                .sum();
        if (declared > 0) {
            return new DashboardSummary.VolumeBasis(declared, true);
        }

        double[] completed = weeks.stream()
                .limit(Math.max(0, weeks.size() - 1))
                .mapToDouble(week -> week.distanceMeters() / 1000.0)
                .sorted()
                .toArray();
        if (completed.length == 0) {
            return new DashboardSummary.VolumeBasis(0, false);
        }
        double median = completed.length % 2 == 1
                ? completed[completed.length / 2]
                : (completed[completed.length / 2 - 1] + completed[completed.length / 2]) / 2;
        return new DashboardSummary.VolumeBasis(median, false);
    }

    /**
     * The last handful of sessions in the athlete's main sport, as bars.
     *
     * <p>Reuses {@link DashboardSummary.WeeklyVolumePoint} because the two charts are drawn by the
     * same markup and differ only in what one bar means. It carries no effort percentage: a target
     * is a weekly quantity and dividing it by a session would be a number with no meaning.
     *
     * <p>Not part of the cached summary: it is one indexed query, and keeping it out means the
     * summary's shape does not change for a view most visits never open.
     */
    public List<DashboardSummary.WeeklyVolumePoint> recentSessionVolumes(UUID userId) {
        var sessions = activities.recentSessionDistances(userId, SESSION_BARS, SESSION_BAR_DAYS);
        double furthest = sessions.stream()
                .mapToDouble(ActivityQueryRepository.SessionDistance::distanceMeters)
                .max().orElse(0);
        // Newest first from the database so the LIMIT lands on the right end; drawn oldest first,
        // like the weekly chart beside it, so time runs the same way in both.
        List<DashboardSummary.WeeklyVolumePoint> bars = new java.util.ArrayList<>();
        for (var session : sessions) {
            bars.add(0, new DashboardSummary.WeeklyVolumePoint(
                    WEEK_LABEL.format(session.startedAt().atZone(ZoneOffset.UTC)),
                    session.distanceMeters() / 1000.0,
                    0,
                    1,
                    furthest > 0 ? session.distanceMeters() * 100.0 / furthest : 0,
                    null));
        }
        return bars;
    }

}
