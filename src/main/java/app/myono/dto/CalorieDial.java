package app.myono.dto;

import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

/**
 * The dial beside the net calories (28/12, Davide: «un piccolo contatorino con una lancetta tipo contachilometri»): what was
 * eaten against what the body burned so far, resting and active. Even is straight up, deficit is left, surplus is right.
 *
 * <p>Drawn only when a device sums the whole day, resting included ({@link #of}): both sides are measured, or there is no dial.
 *
 * @param eatenKcal  eaten since the day of eating began
 * @param basalKcal  the resting calories the device counted so far
 * @param activeKcal the active calories of the day
 */
public record CalorieDial(int eatenKcal, int basalKcal, int activeKcal) {

    /** The balance at either end of the scale. */
    private static final int FULL_SCALE_KCAL = 1000;

    /** Either end of the scale, in degrees from straight up. */
    private static final int END = 120;

    private static final int TICK_EVERY = 6;

    /** Green up to 200 kcal, red from 750, and the colours blend in between; in degrees. */
    private static final int GREEN_TO = 24;
    private static final int RED_FROM = 90;

    /** From green to red: one class each in the sheet, {@code is-0} to {@code is-8}. */
    private static final int SHADES = 8;

    /** The ticks around even, always lit: where the needle is aimed. */
    private static final int AIM = 30;

    /** Closer than this to zero, the day is even. */
    private static final int EVEN_KCAL = 100;

    /** The centre of the drawing, in a box of 128 by 96. */
    private static final int CENTRE_X = 64;
    private static final int CENTRE_Y = 63;

    /**
     * One tick.
     *
     * @param angle in degrees from straight up
     * @param major one every sixty degrees, longer
     * @param look  the class of its colour when lit, {@code is-off} when not
     */
    public record Tick(int angle, boolean major, String look) {
    }

    /** The dial of today, or null when no device sums the day with its resting calories: the card then stays as it was. */
    public static CalorieDial of(int eatenKcal, DailyEnergy energy) {
        return energy.wholeDay() && energy.basalKcal() > 0
                ? new CalorieDial(eatenKcal, energy.basalKcal(), energy.trainedKcal()) : null;
    }

    /** Eaten minus burned: negative is a deficit. */
    public int balanceKcal() {
        return eatenKcal - basalKcal - activeKcal;
    }

    /** The balance as it is written in the middle, with its sign. */
    public String figure() {
        int kcal = balanceKcal();
        return kcal == 0 ? "0" : (kcal > 0 ? "+" : "\u2212") + Math.abs(kcal);
    }

    /** {@code deficit}, {@code even} or {@code surplus}: the end of the message keys. */
    public String side() {
        return Math.abs(balanceKcal()) < EVEN_KCAL ? "even" : balanceKcal() < 0 ? "deficit" : "surplus";
    }

    /** The needle, in degrees from straight up; past the end of the scale it stops there. */
    public int angle() {
        long degrees = Math.round((double) balanceKcal() * END / FULL_SCALE_KCAL);
        return (int) Math.max(-END, Math.min(END, degrees));
    }

    /** The colour where the needle is. */
    public String look() {
        return shade(angle());
    }

    public List<Tick> ticks() {
        return IntStream.rangeClosed(-END / TICK_EVERY, END / TICK_EVERY).map(i -> i * TICK_EVERY)
                .mapToObj(at -> new Tick(at, at % 60 == 0, lit(at) ? shade(at) : "is-off")).toList();
    }

    /** The light the needle leaves behind it, from even: the middle line of a band. Null when the needle has not moved. */
    public String sweep() {
        return arc(39.25);
    }

    /** The bright edge of that light. */
    public String trail() {
        return arc(47);
    }

    /** Where the light is brightest: the needle, on the middle of the band. */
    public String endX() {
        return number(x(39.25, angle()));
    }

    public String endY() {
        return number(y(39.25, angle()));
    }

    private boolean lit(int at) {
        int needle = angle();
        return Math.abs(at) <= AIM || (needle < 0 ? at < 0 && at >= needle : at > 0 && at <= needle);
    }

    private static String shade(int at) {
        double along = (double) (Math.abs(at) - GREEN_TO) / (RED_FROM - GREEN_TO);
        return "is-" + Math.round(Math.max(0, Math.min(1, along)) * SHADES);
    }

    private String arc(double radius) {
        int to = angle();
        if (to == 0) {
            return null;
        }
        String r = number(radius);
        return "M" + CENTRE_X + " " + number(CENTRE_Y - radius) + "A" + r + " " + r + " 0 0 " + (to > 0 ? 1 : 0) + " "
                + number(x(radius, to)) + " " + number(y(radius, to));
    }

    private static double x(double radius, int degrees) {
        return CENTRE_X + radius * Math.sin(Math.toRadians(degrees));
    }

    private static double y(double radius, int degrees) {
        return CENTRE_Y - radius * Math.cos(Math.toRadians(degrees));
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
