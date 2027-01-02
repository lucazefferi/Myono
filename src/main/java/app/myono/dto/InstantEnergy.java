package app.myono.dto;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

import app.myono.service.AthleteClock;
import app.myono.service.RestingMetabolism;

/**
 * «Energia istantanea» on the Home (30/12, Davide): how much energy there is now, from what was eaten. Yesterday and today
 * together, eaten against burned, as a share of a day's burning.
 *
 * <p><b>What was eaten in excess yesterday is not energy for today</b> (02/01, Davide, at 0 kcal eaten and 858 burned with the dial
 * on «hai energia da spendere»): yesterday only takes away, when it closed in deficit.
 *
 * <p><b>Missing meals never read as yellow or red</b>: Davide logs them hours later. A day with no meals is left out of the
 * sum, and a poor reading turns into the question «Hai mangiato?» once six waking hours went by without a meal logged.
 *
 * @param state which of the four faces
 * @param angle the needle, in degrees from straight up; null when there is nothing to say
 */
public record InstantEnergy(State state, Integer angle) {

    /** Davide's three colours, and the question asked instead of them. */
    public enum State {
        READY, LOW, EMPTY, UNKNOWN;

        /** The class of its colour. */
        public String look() {
            return "is-" + key();
        }

        /** The end of its message keys. */
        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * One tick of the dial.
     *
     * @param angle in degrees from straight up
     * @param major one every sixty degrees, longer
     * @param lit   up to the needle, as a charge fills
     */
    public record Tick(int angle, boolean major, boolean lit) {
    }

    /** Missing calories, as a share of a day's burning: green under the first, red from the second. */
    static final double LOW_FROM = .20;
    static final double EMPTY_FROM = .40;

    /** This long without a meal logged, by day, and a poor reading may only be a meal not written yet. */
    static final Duration SILENCE = Duration.ofHours(6);
    private static final int ASKS_FROM_HOUR = 10;

    /** Either end of the scale, where red ends (yellow ends straight up), and the light behind the needle: in degrees. */
    private static final int END = 120;
    private static final int RED_ENDS = -60;
    private static final int TRAIL = 56;
    private static final int TICK_EVERY = 6;

    /** The share of a day's burning between the edge of red and the bottom of the scale. The top is what was burned, eaten. */
    private static final double RED_SPANS = .40;

    /** The centre of the drawing, in a box of 128 by 96. */
    private static final int CENTRE_X = 64;
    private static final int CENTRE_Y = 63;

    /**
     * @param today        today's meals
     * @param before       yesterday's meals, or null
     * @param burnedNow    today's calories, from the phone or the workouts
     * @param burnedBefore yesterday's
     * @return null without a weight and without a device: there is no burning to set the meals against
     */
    public static InstantEnergy of(NutritionDay today, NutritionHistoryDay before, DailyEnergy burnedNow,
            DailyEnergy burnedBefore, AthleteProfile profile, ZonedDateTime now) {
        ZonedDateTime began = AthleteClock.dayOfEatingAt(now).atTime(AthleteClock.DAY_OF_EATING_BEGINS).atZone(now.getZone());
        double gone = Math.min(1, Duration.between(began, now).toMinutes() / 1440.0);
        Double resting = RestingMetabolism.kcalPerDay(profile);
        int aDay = burned(burnedBefore, resting, 1);
        if (aDay <= 0) {
            return null;
        }
        boolean onYesterday = before != null && !before.isEmpty();
        if (today.entries().isEmpty() && !onYesterday) {
            return new InstantEnergy(State.UNKNOWN, null);
        }
        int balance = today.totalKcal() - burned(burnedNow, resting, gone) + (onYesterday ? Math.min(0, before.kcal() - aDay) : 0);
        double missing = -balance / (double) aDay;
        State state = missing < LOW_FROM ? State.READY : missing < EMPTY_FROM ? State.LOW : State.EMPTY;
        return state != State.READY && silent(today, now) ? new InstantEnergy(State.UNKNOWN, null)
                : new InstantEnergy(state, angle(missing));
    }

    /**
     * What a day burned so far: the active calories, and the resting ones of the device or of the formula, whichever is more -
     * a phone not opened since noon has only half a day of them.
     */
    private static int burned(DailyEnergy energy, Double resting, double gone) {
        int measured = energy.wholeDay() ? energy.basalKcal() : 0;
        if (measured == 0 && resting == null) {
            return 0;
        }
        double formula = resting == null ? 0
                : resting * gone * (energy.wholeDay() ? 1 : RestingMetabolism.DAILY_LIFE_FACTOR);
        return energy.trainedKcal() + (int) Math.round(Math.max(measured, formula));
    }

    private static boolean silent(NutritionDay today, ZonedDateTime now) {
        if (now.getHour() < ASKS_FROM_HOUR) {
            return false;
        }
        NutritionDay.Entry last = today.newestEntry();
        return last == null || last.loggedAt() == null
                || Duration.between(last.loggedAt(), now.toInstant()).compareTo(SILENCE) >= 0;
    }

    /** Full as soon as nothing is missing (30/12, Davide: «dovrebbe essere al massimo»): until then it took a fifth more. */
    private static int angle(double missing) {
        double at = missing < LOW_FROM ? (LOW_FROM - missing) / LOW_FROM * END
                : missing < EMPTY_FROM ? (missing - LOW_FROM) / (EMPTY_FROM - LOW_FROM) * RED_ENDS
                : RED_ENDS - (missing - EMPTY_FROM) / RED_SPANS * (END + RED_ENDS);
        return (int) Math.round(Math.max(-END, Math.min(END, at)));
    }

    public List<Tick> ticks() {
        return IntStream.rangeClosed(-END / TICK_EVERY, END / TICK_EVERY).map(i -> i * TICK_EVERY)
                .mapToObj(at -> new Tick(at, at % 60 == 0, angle != null && at <= angle)).toList();
    }

    /** The light the needle leaves behind it; null when it has not moved. */
    public Trail sweep() {
        return trail(39.25);
    }

    /** The bright edge of that light. */
    public Trail edge() {
        return trail(47);
    }

    /**
     * An arc and the two ends of its gradient, dark to lit: from the server, the CSP lets no style be written.
     */
    public record Trail(String path, String x1, String y1, String x2, String y2) {
    }

    private Trail trail(double radius) {
        if (angle == null || angle <= -END) {
            return null;
        }
        int from = Math.max(-END, angle - TRAIL);
        String r = number(radius);
        String x1 = number(CENTRE_X + radius * Math.sin(Math.toRadians(from)));
        String y1 = number(CENTRE_Y - radius * Math.cos(Math.toRadians(from)));
        String x2 = number(CENTRE_X + radius * Math.sin(Math.toRadians(angle)));
        String y2 = number(CENTRE_Y - radius * Math.cos(Math.toRadians(angle)));
        return new Trail("M" + x1 + " " + y1 + "A" + r + " " + r + " 0 0 1 " + x2 + " " + y2, x1, y1, x2, y2);
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
