package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.DashboardSummary;
import app.myono.dto.HealthSleepView;
import app.myono.dto.RecoveryPace;
import app.myono.dto.WorkoutCost;
import app.myono.repository.HealthStepsRepository.StepsAverage;
import app.myono.repository.UserAccountRepository;

/**
 * How tired Myono would say the athlete was, each morning, on the scale of the check-up: the second line of «Stanchezza
 * generale» (01/01). It is the condition at {@link #AT}, turned round: what the workouts had not given back yet, the night
 * and the steps.
 *
 * <p>The check-up is left out, or the line would follow the votes it is drawn beside; pains, injuries and meals too, which
 * are not tiredness. Worked out from what is stored, nothing is written and no model is asked.
 */
@Component
public class FatigueEstimate {

    /** The same hour every day, or an evening session would move the line by the time the page was opened. */
    static final LocalTime AT = LocalTime.of(8, 0);

    /** Two weeks without a workout are an app left closed, not two weeks of rest: those days have no estimate. */
    static final Duration SILENT_AFTER = Duration.ofDays(14);

    /** The condition never goes under 10: from there the estimate is 5. */
    private static final double WORST = 90;

    /** A defence against an importer gone mad, not the window: four workouts a day for the longest range. */
    private static final int MOST_WORKOUTS = 440;

    private static final int RECENT_DAYS = 3;
    private static final int USUAL_DAYS = 28;

    private final WorkoutCosts costs;
    private final HealthStepsService steps;
    private final UserAccountRepository accounts;
    private final AthleteClock clock;

    public FatigueEstimate(WorkoutCosts costs, HealthStepsService steps, UserAccountRepository accounts, AthleteClock clock) {
        this.costs = costs;
        this.steps = steps;
        this.accounts = accounts;
        this.clock = clock;
    }

    /**
     * The estimate of each day from {@code from} to {@code to}, in tenths (24 is 2,4): one read per source, whatever the days.
     *
     * @param nights the nights of those days, already read for the sleep chart
     */
    @Transactional(readOnly = true)
    public Map<LocalDate, Integer> tenths(UUID userId, LocalDate from, LocalDate to, List<HealthSleepView> nights) {
        ZoneId zone = clock.zoneOf(userId);
        Instant now = Instant.now();
        List<WorkoutCost> spent = costs.since(userId, from.atStartOfDay(zone).toInstant().minus(SILENT_AFTER), now, MOST_WORKOUTS);
        RecoveryPace pace = accounts.findById(userId)
                .map(one -> RecoveryPace.of(one.getBirthDate(), one.getLifestyle(), to)).orElse(RecoveryPace.usual());
        return of(from, to, zone, now, spent, pace,
                nights.stream().collect(Collectors.toMap(HealthSleepView::date, HealthSleepView::minutes, (a, b) -> a)),
                steps.between(userId, from.minusDays(USUAL_DAYS), to));
    }

    /** The same from the facts, reading nothing. */
    static Map<LocalDate, Integer> of(LocalDate from, LocalDate to, ZoneId zone, Instant now, List<WorkoutCost> spent,
            RecoveryPace pace, Map<LocalDate, Integer> nights, Map<LocalDate, Integer> walked) {
        Map<LocalDate, Integer> tenths = new TreeMap<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            Instant morning = day.atTime(AT).atZone(zone).toInstant();
            Instant at = morning.isAfter(now) ? now : morning;
            boolean trains = spent.stream().anyMatch(one -> one.end() != null && !one.end().isAfter(at)
                    && one.end().isAfter(at.minus(SILENT_AFTER)));
            Integer slept = nights.get(day);
            if (!trains && (slept == null || slept <= 0)) {
                continue;
            }
            int body = Condition.of(slept, null, day, average(walked, day, RECENT_DAYS), average(walked, day, USUAL_DAYS), 0,
                    false, null).points();
            double tired = Math.min(WORST, DashboardSummary.deficitAt(spent, pace, at) + body);
            tenths.put(day, (int) Math.round(10 + 40 * tired / WORST));
        }
        return tenths;
    }

    /** The steps of the days that ended the day before, like {@code HealthStepsService.averageForTheCondition}. */
    private static StepsAverage average(Map<LocalDate, Integer> walked, LocalDate day, int days) {
        int count = 0;
        long sum = 0;
        for (int back = 1; back <= days; back++) {
            Integer one = walked.get(day.minusDays(back));
            if (one != null) {
                count++;
                sum += one;
            }
        }
        return count == 0 ? null : new StepsAverage((int) Math.round(sum / (double) count), count);
    }
}
