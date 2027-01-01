package app.myono.service;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.RaceAnswer;
import app.myono.model.Experience;
import app.myono.model.RaceDistance;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Whether a race can be had by its day (01/01, Davide: «no incrementi folli per raggiungere per forza target, avvisare se non è
 * possibile»). Two sums, both in Java: the long run that a tenth more each loading week leads to, and the time that months of
 * training take off the one they are worth now. Nothing is said where nothing is known: a pace guessed from the years is not
 * enough to tell somebody that their time is too much.
 *
 * @param target    the time they want, in seconds, or null
 * @param now       about what they are worth now over that distance, or null when no pace is known
 * @param reachable the time the months there are lead to, or null without a target or a pace
 * @param longest   the longest run there is time for, in kilometres, or null where the distance is not weighed
 * @param needed    the long run this distance asks for
 * @param enoughOn  the first Sunday by which it is not too much, or null when nothing is, or when it is too far to promise
 */
public record RaceOutlook(Integer target, Integer now, Integer reachable, Integer longest, Integer needed, LocalDate enoughOn) {

    /** Nothing to say of the race. */
    public static final RaceOutlook NONE = new RaceOutlook(null, null, null, null, null, null);

    /** The share of a week's kilometres its long run starts from. */
    private static final double LONG_SHARE = 0.4;
    /** A long run nobody is below. */
    private static final double LEAST_LONG = 3;
    /** Three weeks of four grow, the fourth is a deload. */
    private static final double LOADING = 0.75;
    /** Days in a month, for the rate of a month. */
    private static final double MONTH = 30.4;
    /** Further than this no date is promised. */
    private static final int MOST_DAYS = 731;

    /**
     * A time as it was typed: «1:45» for a half is an hour and three quarters, not a hundred seconds. Null when no reading of it
     * is a time of this race.
     */
    public static Integer timeOf(String typed, RaceAnswer race) {
        Integer read = Durations.secondsFrom(typed);
        if (read == null) {
            return null;
        }
        double km = race.kilometres() != null ? race.kilometres().doubleValue() : race.sport() == SportType.HYROX ? 15 : 10;
        return java.util.stream.Stream.of(read, read * 60).filter(one -> one / km >= FASTEST && one / km <= SLOWEST).findFirst().orElse(null);
    }

    /** Seconds a kilometre: below it is no runner's pace, above it is no race. */
    private static final int FASTEST = 130;
    private static final int SLOWEST = 1500;

    public boolean tooFar() {
        return longest != null && longest < needed;
    }

    public boolean tooFast() {
        return !tooFar() && target != null && reachable != null && target < reachable;
    }

    public boolean tooMuch() {
        return tooFar() || tooFast();
    }

    /**
     * @param race     what was said of it
     * @param weeklyKm the kilometres a week they start from
     * @param on       its day
     */
    public static RaceOutlook of(RaceAnswer race, List<AthleteDiscipline> mine, BigDecimal weeklyKm, LocalDate today, LocalDate on) {
        if (on == null || !on.isAfter(today)) {
            return NONE;
        }
        long days = ChronoUnit.DAYS.between(today, on);
        boolean runs = race.sport() == SportType.RUNNING || race.sport() == SportType.TRAIL;
        Integer needed = runs && race.kilometres() != null ? longFor(race) : null;
        Integer longest = needed == null || weeklyKm == null ? null : longestBy(weeklyKm.doubleValue(), days, needed);
        if (longest != null && longest < needed) {
            return new RaceOutlook(race.targetS(), null, null, longest, needed, sunday(today, daysToRun(weeklyKm.doubleValue(), needed)));
        }
        Integer target = race.targetS();
        Integer now = target == null ? null : nowOver(race, mine);
        if (now == null) {
            return new RaceOutlook(target, null, null, longest, needed, null);
        }
        double rate = aMonth(PlanFromAnswers.yearsOf(race.sport() == SportType.HYROX ? SportType.HYROX : SportType.RUNNING, mine));
        int reachable = (int) Math.ceil(now * Math.pow(1 - rate, days / MONTH));
        LocalDate enough = target >= reachable ? null
                : sunday(today, Math.ceil(Math.log(target / (double) now) / Math.log(1 - rate) * MONTH));
        return new RaceOutlook(target, now, reachable, longest, needed, enough);
    }

    /** How much of a time a month of training takes off: who has just started improves more than who has run for years. */
    static double aMonth(Experience years) {
        return years == null ? 0.02 : switch (years) {
            case JUST_STARTED, UNDER_A_YEAR -> 0.03;
            case ONE_TO_TWO -> 0.02;
            case TWO_TO_FOUR -> 0.015;
            case OVER_FIVE -> 0.01;
        };
    }

    /** What their known pace is worth over this race; a trail is its own climb, and is not guessed. */
    private static Integer nowOver(RaceAnswer race, List<AthleteDiscipline> mine) {
        if (race.sport() == SportType.HYROX) {
            return mine.stream().filter(row -> row.sport() == SportType.HYROX && row.level() != null).map(row -> row.level().hyroxFull())
                    .filter(java.util.Objects::nonNull).findFirst().orElse(null);
        }
        Integer flat = ScheduleTemplates.flatPaceOf(mine);
        if (race.sport() != SportType.RUNNING || flat == null || race.kilometres() == null) {
            return null;
        }
        double km = race.kilometres().doubleValue();
        RaceGoal goal = race.goal();
        // The two races with a block of their own have the race pace their block is written on.
        return goal != null && goal.isEndurance() ? (int) Math.round(ProgrammeWriter.racePace(goal, flat) * km)
                : (int) Math.round(flat * Math.pow(km, AthleteDiscipline.Level.RIEGEL));
    }

    /** The long run a distance asks for: all but of a 5 km, two thirds of a longer one, and a hundred metres up are a kilometre. */
    static int longFor(RaceAnswer race) {
        double km = race.kilometres().doubleValue()
                + (race.sport() == SportType.TRAIL && race.climb() != null ? race.climb() / 100d : 0);
        return (int) Math.round(Math.min(32, km <= 5 ? km * 0.8 : km * 2 / 3));
    }

    private static int longestBy(double weeklyKm, long days, int needed) {
        double weeks = Math.max(0, days / 7d - taper(needed));
        return (int) Math.round(startingLong(weeklyKm) * Math.pow(ProgrammeWriter.LONG_GROWTH, weeks * LOADING));
    }

    private static double daysToRun(double weeklyKm, int needed) {
        return Math.ceil((Math.log(needed / startingLong(weeklyKm)) / Math.log(ProgrammeWriter.LONG_GROWTH) / LOADING + taper(needed)) * 7);
    }

    private static double startingLong(double weeklyKm) {
        return Math.max(LEAST_LONG, weeklyKm * LONG_SHARE);
    }

    private static int taper(int needed) {
        return needed > 16 ? 2 : 1;
    }

    private static LocalDate sunday(LocalDate today, double days) {
        return days > MOST_DAYS - 7 ? null
                : today.plusDays((long) days).with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY));
    }

    /** The longest of the distances with one tap there is time for, when it is shorter than the race; or null. */
    public static RaceDistance shorterThan(RaceAnswer race, RaceOutlook said) {
        RaceDistance best = null;
        for (RaceDistance one : RaceDistance.values()) {
            if (one.km() != null && race.sport() == SportType.RUNNING && one.km().compareTo(race.kilometres()) < 0
                    && longFor(race.is(SportType.RUNNING, null, one, null, null, null)) <= said.longest()) {
                best = one;
            }
        }
        return best;
    }
}
