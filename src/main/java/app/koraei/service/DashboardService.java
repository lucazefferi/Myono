package app.koraei.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.ActivityFilter;
import app.koraei.dto.AthleteDiscipline;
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
    private final AthleteClock clock;

    public DashboardService(ActivityQueryRepository activities,
            UserDisciplineRepository disciplines, AthleteClock clock) {
        this.activities = activities;
        this.disciplines = disciplines;
        this.clock = clock;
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

        // One zone for the whole card: the weeks are grouped in it and the labels are printed in
        // it. Read once rather than per row - it is a profile lookup, and the bars would otherwise
        // do one each.
        ZoneId weekZone = clock.zoneOf(userId);
        // Only the sports the athlete set a kilometre target for. The bar is compared against that
        // target, so anything else in it is a figure measured against a yardstick it does not
        // belong to - which is how 14 km of running plus a 1.5 km walk came to read 16 against a
        // 12 km running goal.
        List<String> countedSports = disciplines.findFor(userId).stream()
                .filter(discipline -> discipline.weeklyKm() != null)
                .map(discipline -> discipline.sport().id())
                .toList();
        var weeks = activities.weeklyVolumes(userId, VOLUME_WEEKS, weekZone, countedSports);
        // Bars are scaled against the busiest week shown, so the shape reads the same whether the
        // athlete covers 10 km or 100 km a week.
        double busiestWeekMeters = weeks.stream()
                .mapToDouble(ActivityQueryRepository.WeeklyVolume::distanceMeters)
                .max()
                .orElse(0);

        DashboardSummary.VolumeBasis basis = volumeBasis(userId, weeks);

        List<DashboardSummary.WeeklyVolumePoint> volumes = weeks.stream()
                .map(week -> new DashboardSummary.WeeklyVolumePoint(
                        // In the athlete's zone, like the grouping that produced it. Printed in
                        // UTC, a week starting at Rome's Monday midnight rendered as the Sunday.
                        WEEK_LABEL.format(week.weekStart().atZone(weekZone)),
                        week.distanceMeters() / 1000.0,
                        week.durationSeconds(),
                        week.sessions(),
                        busiestWeekMeters > 0 ? week.distanceMeters() * 100.0 / busiestWeekMeters : 0,
                        basis.exists()
                                ? (int) Math.round(week.distanceMeters() / 10.0 / basis.weeklyKm())
                                : null))
                .toList();

        var recent = activities.findPage(userId, ActivityFilter.none(), RECENT_ACTIVITIES, 0);

        return new DashboardSummary(acute, chronic, ratio, volumes, basis, recent,
                plannedWeek(userId));
    }

    /**
     * This week against the week the athlete said they would have.
     *
     * <p>The reason this exists is a number an athlete rejected, correctly. The acute:chronic ratio
     * divides the last seven days by the average of the last twenty-eight, which is a sound measure
     * until the last twenty-eight are nearly empty. Coming back from an injury layoff, two easy runs
     * divided by almost nothing read as <b>162% of your usual week</b>, with a readiness of 10 and a
     * warning to ease off — discouraging precisely the return it should have supported.
     *
     * <p>Their disciplines page already said what a normal week is: three gym sessions and three
     * runs. Two out of six is 33%. No history required, and it is the answer they would give
     * themselves.
     *
     * <p>Counted in sessions, because sessions are the unit the target is written in. Only in the
     * sports they declared: a bike ride is training, but it is not progress against a plan that
     * does not mention cycling, and letting it count would make the percentage unfalsifiable.
     *
     * <p>From the athlete's own Monday, because a weekly target resets weekly. That does mean
     * Monday morning reads 0%, which is true — the week has not happened yet.
     */
    private DashboardSummary.PlannedWeek plannedWeek(UUID userId) {
        var declared = disciplines.findFor(userId).stream().filter(AthleteDiscipline::hasTarget)
                .toList();
        if (declared.isEmpty()) {
            return DashboardSummary.PlannedWeek.none();
        }

        ZoneId zone = clock.zoneOf(userId);
        LocalDate monday = LocalDate.now(zone).with(DayOfWeek.MONDAY);
        var doneBySport = activities.weekTotalsBySportSince(
                userId, monday.atStartOfDay(zone).toInstant());

        List<DashboardSummary.DisciplineProgress> rows = new ArrayList<>();
        for (AthleteDiscipline discipline : declared) {
            var done = doneBySport.get(discipline.sport().id());
            // Sessions when they named a number of them, kilometres when they named a distance.
            // Both when they named both, because a runner who says "three runs, fifteen kilometres"
            // has said two things and the tile used to keep only one of them - the sessions, so the
            // distance vanished, and for a runner with no session count the whole sport did.
            if (discipline.weeklySessions() != null && discipline.weeklySessions() > 0) {
                rows.add(new DashboardSummary.DisciplineProgress(
                        discipline.sport(), DashboardSummary.DisciplineProgress.Unit.SESSIONS,
                        done == null ? 0 : done.sessions(), discipline.weeklySessions()));
            }
            if (discipline.weeklyKm() != null && discipline.weeklyKm().signum() > 0) {
                rows.add(new DashboardSummary.DisciplineProgress(
                        discipline.sport(), DashboardSummary.DisciplineProgress.Unit.KILOMETRES,
                        done == null ? 0 : done.distanceMeters() / 1000.0,
                        discipline.weeklyKm().doubleValue()));
            }
        }
        return new DashboardSummary.PlannedWeek(rows);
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
