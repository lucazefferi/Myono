package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import app.myono.model.WeightEntry;

/**
 * What the scale supports saying about an athlete, before a word of it is written.
 *
 * <p>Reported, and correctly: <i>"i coach non stanno più imparando dall'utente, il sistema non crea
 * più note ai automatiche"</i>. The nightly job had exactly one source of evidence —
 * {@link HabitEvidence}, which reads planned-session adherence and running volume — so an athlete
 * who weighs in every morning, checks in every evening and logs every meal could never produce a
 * single observation. Not because the coach chose to stay quiet, but because there was nothing in
 * the code that could look at any of it. Silence by construction reads exactly like a broken
 * feature, and here it was one.
 *
 * <p>This is the weight half. Same shape as the training half and the same doctrine behind it: the
 * counting happens here, in Java, against rows the athlete typed; the model is handed finished
 * sentences and may only rephrase one. A model asked "what do you make of these weights" invents a
 * habit every time it is asked, which is the fault {@link HabitEvidence} exists to document.
 *
 * <p><b>Weeks, not readings.</b> Weight moves half a kilogram between breakfast and dinner, so any
 * rule written over consecutive readings measures hydration. Weekly averages are compared instead,
 * and only whole ones the athlete actually stood on the scale during — a week with no reading is a
 * week with no evidence, not a flat week.
 */
final class WeightEvidence {

    /**
     * Weeks of weighing needed before a direction is called a direction.
     *
     * <p>Three, one fewer than the running-volume trend needs, because a weight is measured rather
     * than accumulated: three weekly averages already contain a dozen readings for somebody who
     * weighs in most mornings, where three weeks of running contain three numbers.
     */
    static final int MIN_WEEKS = 3;

    /**
     * How far the average has to have travelled end to end to be a change and not a fortnight.
     *
     * <p>Eight hundred grammes. Below that it is within the noise of when you weighed and what you
     * had drunk, and a coach that announces a trend from four hundred grammes is a coach the
     * athlete stops believing.
     */
    private static final BigDecimal MIN_MOVE_KG = new BigDecimal("0.8");

    /** Close enough to a target weight to say they are at it rather than heading for it. */
    private static final BigDecimal AT_TARGET_KG = new BigDecimal("0.5");

    private WeightEvidence() {
    }

    /**
     * The facts the readings support, in plain sentences, or nothing at all.
     *
     * @param readings  every weigh-in in the window, in any order
     * @param today     the athlete's own today, so "last week" means their week
     * @param targetKg  the weight they said they were aiming for, or null if they never said
     */
    static List<HabitFact> of(List<WeightEntry> readings, LocalDate today, BigDecimal targetKg) {
        if (readings == null || readings.isEmpty() || today == null) {
            return List.of();
        }

        BigDecimal[] total = new BigDecimal[MIN_WEEKS];
        int[] count = new int[MIN_WEEKS];
        WeightEntry latest = null;
        for (WeightEntry reading : readings) {
            if (latest == null || reading.getWeighedOn().isAfter(latest.getWeighedOn())) {
                latest = reading;
            }
            long daysAgo = ChronoUnit.DAYS.between(reading.getWeighedOn(), today);
            if (daysAgo < 0) {
                continue;
            }
            int weeksAgo = (int) (daysAgo / 7);
            if (weeksAgo >= MIN_WEEKS) {
                continue;
            }
            total[weeksAgo] = total[weeksAgo] == null
                    ? reading.getWeightKg() : total[weeksAgo].add(reading.getWeightKg());
            count[weeksAgo]++;
        }

        // Oldest first, and every week has to have been stood on. A gap in the middle turns a
        // three-week comparison into a comparison of two weeks a month apart, which is a different
        // claim than the one the sentence would make.
        List<BigDecimal> weekly = new ArrayList<>(MIN_WEEKS);
        for (int weeksAgo = MIN_WEEKS - 1; weeksAgo >= 0; weeksAgo--) {
            if (count[weeksAgo] == 0) {
                return List.of();
            }
            weekly.add(total[weeksAgo].divide(BigDecimal.valueOf(count[weeksAgo]), 2,
                    RoundingMode.HALF_UP));
        }

        List<HabitFact> facts = new ArrayList<>();
        Direction direction = directionOf(weekly);
        if (direction != Direction.NONE) {
            BigDecimal moved = weekly.get(weekly.size() - 1).subtract(weekly.get(0)).abs()
                    .setScale(1, RoundingMode.HALF_UP);
            facts.add((direction == Direction.FALLING
                    ? HabitFact.of("weight.falling", "habit.weight.falling")
                    : HabitFact.of("weight.rising", "habit.weight.rising"))
                    .withDetail("habit.detail.weight.trend", moved, MIN_WEEKS));
        }
        HabitFact target = targetFact(latest.getWeightKg(), targetKg, direction);
        if (target != null) {
            facts.add(target);
        }
        return List.copyOf(facts);
    }

    /**
     * Which way the weekly averages have gone. Three answers, so an enum: until 13/11 a {@code Boolean} with null for
     * the third (SpotBugs NP_BOOLEAN_RETURN_NULL), which every caller had to remember to check.
     */
    enum Direction { FALLING, RISING, NONE }

    /**
     * Which way the weekly averages have gone, or {@link Direction#NONE} when they have not gone one way.
     *
     * <p>Every step in the same direction <em>and</em> enough movement end to end, both conditions,
     * for the reason the running trend needs both: three weeks that creep down by a hundred grammes
     * each are monotonic and mean nothing.
     *
     */
    private static Direction directionOf(List<BigDecimal> weekly) {
        boolean rising = true;
        boolean falling = true;
        for (int i = 1; i < weekly.size(); i++) {
            rising &= weekly.get(i).compareTo(weekly.get(i - 1)) > 0;
            falling &= weekly.get(i).compareTo(weekly.get(i - 1)) < 0;
        }
        BigDecimal moved = weekly.get(weekly.size() - 1).subtract(weekly.get(0)).abs();
        if (moved.compareTo(MIN_MOVE_KG) < 0) {
            return Direction.NONE;
        }
        return rising ? Direction.RISING : falling ? Direction.FALLING : Direction.NONE;
    }

    /**
     * Where they are against the weight they said they wanted, when they said one.
     *
     * <p>The fact worth having is not the gap — that is a number, and a number written into a
     * memory is quoted as current for months — but whether the last few weeks have been going the
     * way they said they wanted. That still reads properly in May; the gap itself travels beside the
     * fact as its detail, recounted every night (03/10).
     */
    private static HabitFact targetFact(BigDecimal now, BigDecimal targetKg, Direction direction) {
        if (targetKg == null) {
            return null;
        }
        BigDecimal gap = now.subtract(targetKg);
        BigDecimal away = gap.abs().setScale(1, RoundingMode.HALF_UP);
        BigDecimal target = targetKg.setScale(1, RoundingMode.HALF_UP);
        if (gap.abs().compareTo(AT_TARGET_KG) <= 0) {
            return HabitFact.of("weight.at-target", "habit.weight.atTarget")
                    .withDetail("habit.detail.weight.target", away, target);
        }
        if (direction == Direction.NONE) {
            return null;
        }
        boolean wantsToLose = gap.signum() > 0;
        return (wantsToLose == (direction == Direction.FALLING)
                ? HabitFact.of("weight.towards-target", "habit.weight.towards")
                : HabitFact.of("weight.away-from-target", "habit.weight.away"))
                .withDetail("habit.detail.weight.target", away, target);
    }
}
