package app.hybrx.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.hybrx.model.NutritionEntry;

/**
 * What the food diary supports saying about an athlete, before a word of it is written.
 *
 * <p>The nutrition half of the gap {@link WeightEvidence} opens with: meals were logged, estimated
 * and totalled every day, and none of it could ever become something the coach remembered.
 *
 * <p><b>Not logging is not skipping, and this class refuses to confuse them.</b> The obvious fact to
 * write here is "ate nothing before three in the afternoon on most days", and it is not a fact: it
 * says the athlete did not type anything, which is what happens on a busy day to somebody who ate
 * perfectly well. The application cannot tell the two apart and neither can a model, so no sentence
 * here is ever about a meal that is missing. Only days with a real day of eating logged are counted
 * at all, and what is said about them is about the food that <em>is</em> there.
 *
 * <p>That restraint is also what keeps the guard in {@link NightlyJobs#claimsSkipping} honest: it
 * refuses any observation about skipping when no line of evidence mentions something not happening,
 * and it would have to be loosened if this class started producing lines about missing meals.
 */
final class NutritionEvidence {

    /**
     * Days with a real day of eating on them before the diary says anything.
     *
     * <p>Eight over four weeks, which is two a week. Fewer than that and the days that were logged
     * are the days something was worth logging, and a pattern read off them is a pattern about
     * logging.
     */
    static final int MIN_LOGGED_DAYS = 8;

    /**
     * Entries before a day counts as a day of eating rather than a snack somebody remembered.
     *
     * <p>Two entries and enough energy to be a day. Without this the protein rule fires on everyone:
     * one yoghurt logged at eleven is, quite correctly, below anybody's daily protein target, and
     * twenty days like that would have the coach telling an athlete they undereat protein when what
     * they actually do is log one thing a day.
     */
    private static final int MIN_ENTRIES_FOR_A_DAY = 2;
    private static final int MIN_KCAL_FOR_A_DAY = 800;

    /** Below this share of the target the day counts as under it; above the other, over it. */
    private static final double UNDER = 0.85;
    private static final double OVER = 1.15;

    private NutritionEvidence() {
    }

    /**
     * The facts the diary supports, in plain sentences, or nothing at all.
     *
     * @param entries        every logged meal in the window, in any order
     * @param kcalTarget     the athlete's daily energy target, or null when the profile supports none
     * @param proteinTarget  the athlete's daily protein target, or null for the same reason
     */
    static List<String> of(List<NutritionEntry> entries, Integer kcalTarget, Integer proteinTarget) {
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }

        Map<java.time.LocalDate, List<NutritionEntry>> byDay = new HashMap<>();
        for (NutritionEntry entry : entries) {
            byDay.computeIfAbsent(entry.getLoggedOn(), day -> new ArrayList<>()).add(entry);
        }

        int loggedDays = 0;
        int underEnergy = 0;
        int overEnergy = 0;
        int proteinDays = 0;
        int underProtein = 0;
        for (List<NutritionEntry> day : byDay.values()) {
            if (day.size() < MIN_ENTRIES_FOR_A_DAY) {
                continue;
            }
            int kcal = 0;
            BigDecimal protein = BigDecimal.ZERO;
            boolean proteinKnown = true;
            for (NutritionEntry entry : day) {
                kcal += entry.getKcal() == null ? 0 : entry.getKcal();
                if (entry.getProteinG() == null) {
                    // One entry with no protein on it understates the whole day, and an understated
                    // day is exactly the sentence this class must not write. The day still counts
                    // for energy; it simply says nothing about protein.
                    proteinKnown = false;
                } else {
                    protein = protein.add(entry.getProteinG());
                }
            }
            if (kcal < MIN_KCAL_FOR_A_DAY) {
                continue;
            }
            loggedDays++;
            if (kcalTarget != null) {
                underEnergy += kcal < kcalTarget * UNDER ? 1 : 0;
                overEnergy += kcal > kcalTarget * OVER ? 1 : 0;
            }
            if (proteinKnown && proteinTarget != null) {
                proteinDays++;
                underProtein += protein.doubleValue() < proteinTarget * UNDER ? 1 : 0;
            }
        }

        if (loggedDays < MIN_LOGGED_DAYS) {
            return List.of();
        }

        List<String> facts = new ArrayList<>();
        if (proteinDays >= MIN_LOGGED_DAYS && underProtein * 3 >= proteinDays * 2) {
            facts.add(("On %d of the %d days in the last weeks where the athlete logged a full day of"
                    + " meals, the protein they logged was below their daily protein target.")
                    .formatted(underProtein, proteinDays));
        }
        if (underEnergy * 3 >= loggedDays * 2) {
            facts.add(("On %d of the %d days in the last weeks where the athlete logged a full day of"
                    + " meals, the energy they logged was below their daily energy target.")
                    .formatted(underEnergy, loggedDays));
        } else if (overEnergy * 3 >= loggedDays * 2) {
            facts.add(("On %d of the %d days in the last weeks where the athlete logged a full day of"
                    + " meals, the energy they logged was above their daily energy target.")
                    .formatted(overEnergy, loggedDays));
        }
        return List.copyOf(facts);
    }
}
