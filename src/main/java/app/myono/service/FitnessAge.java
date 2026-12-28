package app.myono.service;

import app.myono.model.Sex;

/**
 * The aerobic fitness of an athlete from one run, against people of their sex and age (28/12, «Il tuo 2026»).
 *
 * <p>The oxygen a run asks for is the formula of Daniels and Gilbert (1979); the people are the treadmill tests of the FRIEND
 * registry (Kaminsky, Mayo Clinic Proceedings 2015), measured in the United States. An easy run says less than the athlete is
 * worth, never more: so a result under the middle of their age is not told, because it may only be an easy run.
 */
public final class FitnessAge {

    /** Outside these ages the registry has too few people for a rank. */
    static final int YOUNGEST = 18;
    static final int OLDEST = 69;

    /** The least fitness age told: under it the middle of the registry does not go. */
    static final int FLOOR = 20;

    /** Shorter than this a run is not aerobic enough for the formula, and longer than a marathon it is not made for. */
    static final double SHORTEST_METRES = 4_950;
    static final double LONGEST_METRES = 43_500;

    /** Nobody runs over this: a distance or a time is wrong. */
    private static final double HIGHEST = 85;

    /** The middle of each decade of the registry: 20-29, 30-39 and so on. */
    private static final int FIRST_MIDDLE = 25;

    private static final double[] MEN_MEDIAN = {48.0, 42.4, 37.8, 32.6, 28.2, 24.4};
    private static final double[] WOMEN_MEDIAN = {37.6, 30.2, 26.7, 23.4, 20.0, 18.3};
    private static final double[] MEN_75 = {55.2, 49.2, 45.0, 39.7, 34.5};
    private static final double[] WOMEN_75 = {44.7, 36.1, 32.4, 27.6, 23.8};
    private static final double[] MEN_90 = {61.8, 56.5, 52.1, 45.6, 40.3};
    private static final double[] WOMEN_90 = {51.3, 41.4, 38.4, 32.0, 27.0};

    /**
     * @param years the age whose middle person has this fitness, never over the athlete's own
     * @param betterThan the share of people of the same sex and age with less, 50 to 90
     */
    public record Result(int years, int betterThan) {
    }

    private FitnessAge() {
    }

    /** The oxygen the run is worth, in ml per kilo per minute; zero for one the formula does not hold for. */
    public static double oxygenOf(double metres, int seconds) {
        if (metres < SHORTEST_METRES || metres > LONGEST_METRES || seconds <= 0) {
            return 0;
        }
        double minutes = seconds / 60.0;
        double speed = metres / minutes;
        double asked = -4.60 + 0.182258 * speed + 0.000104 * speed * speed;
        double held = 0.8 + 0.1894393 * Math.exp(-0.012778 * minutes) + 0.2989558 * Math.exp(-0.1932605 * minutes);
        double oxygen = asked / held;
        return oxygen > HIGHEST ? 0 : Math.max(0, oxygen);
    }

    /** What the fitness says, or null: the sex or the age is not there, or the run is under the middle of their age. */
    public static Result of(double oxygen, Integer age, Sex sex) {
        if (sex == null || age == null || age < YOUNGEST || age > OLDEST) {
            return null;
        }
        boolean woman = sex == Sex.FEMALE;
        double median = at(woman ? WOMEN_MEDIAN : MEN_MEDIAN, age);
        if (oxygen < median) {
            return null;
        }
        double upper = at(woman ? WOMEN_75 : MEN_75, age);
        double top = at(woman ? WOMEN_90 : MEN_90, age);
        double share = oxygen < upper ? 50 + 25 * (oxygen - median) / (upper - median)
                : Math.min(90, 75 + 15 * (oxygen - upper) / (top - upper));
        return new Result(Math.min(age, yearsOf(oxygen, woman ? WOMEN_MEDIAN : MEN_MEDIAN)), (int) share);
    }

    /** The value at an age, on the line between the middles of two decades; before the first and after the last it stays. */
    private static double at(double[] decades, int age) {
        double place = Math.clamp((age - FIRST_MIDDLE) / 10.0, 0, decades.length - 1);
        int before = Math.min((int) place, decades.length - 2);
        return decades[before] + (decades[before + 1] - decades[before]) * (place - before);
    }

    private static int yearsOf(double oxygen, double[] medians) {
        int decade = 0;
        while (decade < medians.length - 2 && oxygen < medians[decade + 1]) {
            decade++;
        }
        double years = FIRST_MIDDLE + 10 * (decade + (medians[decade] - oxygen) / (medians[decade] - medians[decade + 1]));
        return Math.max(FLOOR, (int) Math.round(years));
    }
}
