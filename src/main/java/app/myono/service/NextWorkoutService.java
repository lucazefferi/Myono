package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.NextWorkout;
import app.myono.model.SportType;
import app.myono.repository.WeekProgressRepository;

/**
 * What the athlete still owes their own week, and which schedule has gone cold.
 *
 * <p>The dashboard answered "what did I do", "how is the month going" and "what have I eaten". It
 * did not answer <b>what do I do now</b>, which is the question somebody opens a training app to
 * ask — so they read four cards of figures and decided for themselves, which is the one job a coach
 * exists to do.
 *
 * <p><b>Arithmetic, not a completion.</b> Everything here is a subtraction over rows the application
 * already stores: what the athlete declared on their profile, minus what they have recorded since
 * Monday. Asking a model to do that would be slower, less reliable and billed. The coach's own
 * sentence still appears under the cards below, where it belongs and where it can read the athlete's
 * notes; this card states facts, and a fact cannot contradict a dislocated collarbone.
 *
 * <p>No new table and no new column. Every input already existed:
 *
 * <ul>
 *   <li>{@code user_disciplines} — what they said they would do in a week
 *   <li>{@code activities} — what they have actually done since their Monday
 *   <li>{@code training_plans} and {@code workout_sessions} — which schedule is idle, and for how long
 *   <li>the acute:chronic ratio the dashboard already computes — whether the honest answer is "rest"
 * </ul>
 */
@Service
public class NextWorkoutService {

    /**
     * Above this ratio of the week's load to the usual week, the next session is no session.
     *
     * <p>The same 1.5 the dashboard already warns at, deliberately: two different thresholds for
     * "you are doing too much" would be two different opinions in one application, and the athlete
     * would see the ring say one thing and this card say another.
     */
    private static final double REST_ABOVE_RATIO = 1.5;

    /**
     * A schedule is "waiting" once this many days have passed since it was last run.
     *
     * <p>Four, so a schedule done on Monday is not nagging by Wednesday. Somebody training a split
     * three times a week comes back to each session every four or five days, and anything shorter
     * would mark a schedule idle while they are in the middle of using it properly.
     */
    private static final int IDLE_AFTER_DAYS = 4;

    private final WeekProgressRepository week;
    private final UserService users;
    private final AthleteClock clock;

    public NextWorkoutService(WeekProgressRepository week, UserService users, AthleteClock clock) {
        this.week = week;
        this.users = users;
        this.clock = clock;
    }

    /**
     * What is left of this week.
     *
     * @param acuteChronicRatio the dashboard's own figure, or null when there is not enough history
     */
    public NextWorkout forAthlete(UUID userId, Double acuteChronicRatio) {
        boolean restAdvised = acuteChronicRatio != null && acuteChronicRatio > REST_ABOVE_RATIO;

        Map<SportType, WeekProgressRepository.WeekTotals> done =
                week.since(userId, startOfWeek(userId), clock.zoneOf(userId));

        List<NextWorkout.Gap> gaps = new ArrayList<>();
        boolean hasTargets = false;
        // Come per la percentuale della home: i bersagli di questa settimana, non quelli di adesso.
        // Questa riga dice cosa manca per chiudere una settimana gia' cominciata, e alzarne uno a
        // meta' settimana la allungherebbe all'indietro.
        List<AthleteDiscipline> declared = users.disciplinesForWeek(userId, startOfWeekDate(userId));
        java.util.Set<SportType> named = java.util.EnumSet.noneOf(SportType.class);
        declared.stream().filter(AthleteDiscipline::hasTarget).forEach(discipline -> named.add(discipline.sport()));
        for (AthleteDiscipline discipline : declared) {
            if (!discipline.hasTarget()) {
                // Declaring a sport without a number is a normal thing to do, and inventing a
                // target for them would be putting words in their mouth on the front page.
                continue;
            }
            // Counted whether or not it produces a gap: it is what tells "the week is met" apart
            // from "there is no week here", and an empty gap list alone cannot.
            hasTargets = true;
            // Il trail per la corsa e il trekking per la camminata, quando il gemello non ha un obiettivo suo (16/10): la
            // stessa regola della home (WeekTotals.forTarget).
            gapFor(discipline, WeekProgressRepository.WeekTotals.forTarget(done, discipline.sport(), named))
                    .ifPresent(gaps::add);
        }

        return new NextWorkout(gaps, hasTargets, idlePlan(userId), restAdvised);
    }


    /**
     * The shortfall for one discipline, or empty when the week is already met.
     *
     * <p>Distance sports are measured in kilometres and the rest in sessions, which is not a choice
     * made here: it is {@link SportType#isDistanceBased()}, the same rule that decided which column
     * the athlete filled in. A swimmer counted in sessions on this card and kilometres on the goals
     * page would be one application disagreeing with itself.
     */
    private java.util.Optional<NextWorkout.Gap> gapFor(
            AthleteDiscipline discipline, WeekProgressRepository.WeekTotals totals) {

        double doneKm = totals == null ? 0 : totals.distanceMeters() / 1000.0;
        int doneSessions = totals == null ? 0 : totals.days();

        if (discipline.sport().isDistanceBased() && discipline.weeklyKm() != null) {
            BigDecimal left = discipline.weeklyKm()
                    .subtract(BigDecimal.valueOf(doneKm))
                    .setScale(1, RoundingMode.HALF_UP);
            // A tenth of a kilometre short is met. Rounding a GPS track to the metre and then
            // telling somebody they owe 200 m is the kind of pedantry that makes a card ignorable.
            return left.compareTo(BigDecimal.valueOf(0.5)) > 0
                    ? java.util.Optional.of(new NextWorkout.Gap(discipline.sport(), left, null))
                    : java.util.Optional.empty();
        }

        if (discipline.weeklySessions() != null) {
            int left = discipline.weeklySessions() - doneSessions;
            return left > 0
                    ? java.util.Optional.of(new NextWorkout.Gap(discipline.sport(), null, left))
                    : java.util.Optional.empty();
        }

        return java.util.Optional.empty();
    }

    /**
     * The schedule that has gone longest without being run, when it has been long enough to mention.
     *
     * <p>One, never a list. An athlete with four schedules does not want all four on the dashboard;
     * they want the one they have been avoiding. A schedule never run at all always qualifies —
     * that is somebody who built it and never pressed the button, and it is the most useful nudge
     * this card can give.
     */
    private NextWorkout.PlanDue idlePlan(UUID userId) {
        List<WeekProgressRepository.IdlePlan> plans = week.idlePlans(userId, 1);
        if (plans.isEmpty()) {
            return null;
        }
        WeekProgressRepository.IdlePlan oldest = plans.get(0);
        if (oldest.lastRun() == null) {
            return new NextWorkout.PlanDue(oldest.name(), null);
        }
        long days = Duration.between(oldest.lastRun(), Instant.now()).toDays();
        return days >= IDLE_AFTER_DAYS
                ? new NextWorkout.PlanDue(oldest.name(), (int) days)
                : null;
    }

    /**
     * Midnight on the athlete's own Monday.
     *
     * <p>Their zone, not the server's, for the same reason the daily cap and the energy tile use it:
     * in Rome the server's Monday starts at one or two in the morning, so a Sunday evening run would
     * be counted against the week that had not begun yet.
     */
    private Instant startOfWeek(UUID userId) {
        return startOfWeekDate(userId).atStartOfDay(clock.zoneOf(userId)).toInstant();
    }

    /** Lo stesso lunedi', come data: e' la chiave con cui si cercano i bersagli di questa settimana. */
    private LocalDate startOfWeekDate(UUID userId) {
        return clock.today(userId).with(DayOfWeek.MONDAY);
    }
}
