package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.DailyCheckIn;
import app.hybrx.model.NutritionEntry;
import app.hybrx.model.NutritionSource;
import app.hybrx.model.SorenessArea;
import app.hybrx.model.SportType;
import app.hybrx.model.WeightEntry;
import app.hybrx.service.PlannedSessionService.Adherence;

/**
 * The coach is supposed to learn about four things, and could only ever learn about one.
 *
 * <p>Reported: <i>"i coach non stanno più imparando dall'utente, il sistema non crea più note ai
 * automatiche… deve essere letteralmente un assistente ai virtuale su alimentazione allenamento
 * infortuni e stile di vita, se è troppo generico è inutile"</i>. Nothing was broken in the sense of
 * throwing: the nightly job read planned-session adherence and running volume, found no habit in
 * them, and correctly said nothing — every night, about an athlete who had weighed in, checked in
 * and logged their meals all month. Three quarters of what it was supposed to be an assistant on had
 * no reader at all.
 *
 * <p>What is pinned here is that the three new halves count before they speak, exactly like the
 * training half: a threshold each, silence below it, and a plain sentence above it that the model
 * may only rephrase. The thresholds are the guarantee — an assistant that comments on four days of
 * data is the generic one the complaint is about.
 */
class WiderEvidenceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 3);

    // ---------------------------------------------------------------- weight

    /** Three weeks down, and enough of a drop that it is not the time of day they stood on it. */
    @Test
    @DisplayName("a weight going one way for three weeks is a fact; two weeks is not")
    void aDirectionNeedsThreeWholeWeeks() {
        List<WeightEntry> falling = new ArrayList<>();
        falling.addAll(week(0, "81.0"));
        falling.addAll(week(1, "82.0"));
        falling.addAll(week(2, "83.0"));

        assertThat(WeightEvidence.of(falling, TODAY, null))
                .singleElement().asString()
                .contains("fallen in each of the last 3 weeks")
                .contains("2.0 kg");

        assertThat(WeightEvidence.of(falling.subList(0, 2), TODAY, null))
                .as("a week with no reading in it is a week with no evidence")
                .isEmpty();
    }

    /** Half a kilo across three weeks is when you weighed yourself, not what you weigh. */
    @Test
    @DisplayName("a drift smaller than eight hundred grammes is not a direction")
    void noiseIsNotATrend() {
        List<WeightEntry> barelyMoving = new ArrayList<>();
        barelyMoving.addAll(week(0, "80.7"));
        barelyMoving.addAll(week(1, "80.9"));
        barelyMoving.addAll(week(2, "81.1"));

        assertThat(WeightEvidence.of(barelyMoving, TODAY, null)).isEmpty();
    }

    /** The useful half of a target: not the gap, which is a number, but which way they are going. */
    @Test
    @DisplayName("the target says whether the weeks went towards it or away from it")
    void theTargetIsReadAsADirection() {
        List<WeightEntry> rising = new ArrayList<>();
        rising.addAll(week(0, "83.0"));
        rising.addAll(week(1, "82.0"));
        rising.addAll(week(2, "81.0"));

        assertThat(WeightEvidence.of(rising, TODAY, new BigDecimal("75.0")))
                .anyMatch(fact -> fact.contains("moving away from it"));
        assertThat(WeightEvidence.of(rising, TODAY, new BigDecimal("90.0")))
                .anyMatch(fact -> fact.contains("moving towards it"));
        assertThat(WeightEvidence.of(rising, TODAY, new BigDecimal("83.2")))
                .anyMatch(fact -> fact.contains("within half a kilogram"));
    }

    // -------------------------------------------------------------- check-up

    /** Ten check-ins before anything they say is treated as a pattern. */
    @Test
    @DisplayName("nine evenings say nothing about anybody")
    void aFortnightIsNotAPerson() {
        assertThat(CheckInEvidence.of(checkIns(9, 1, SorenessArea.CALVES))).isEmpty();
    }

    /**
     * The one thing here the athlete cannot see by scrolling their own check-ins, and the one that
     * changes what the coach prescribes: the same body part, over and over.
     */
    @Test
    @DisplayName("a body part reported on a third of the evenings is the first fact offered")
    void arecurringSorenessIsTheHeadline() {
        List<DailyCheckIn> month = new ArrayList<>();
        month.addAll(checkIns(8, 1, SorenessArea.CALVES));
        month.addAll(checkIns(12, 9, null));

        List<String> facts = CheckInEvidence.of(month);

        assertThat(facts).isNotEmpty();
        assertThat(facts.get(0))
                .contains("soreness in the calves")
                .contains("8 of the 20 days");
    }

    /** A rating has to hold across two thirds of the check-ins, and never more than three facts. */
    @Test
    @DisplayName("a bad month does not become a report on a bad month")
    void theFactsAreCapped() {
        List<DailyCheckIn> awful = new ArrayList<>();
        for (int day = 0; day < 20; day++) {
            awful.add(new DailyCheckIn(ATHLETE, TODAY.minusDays(day), 1, 5, 3, 5, 1,
                    SorenessArea.maskOf(Set.of(SorenessArea.BACK))));
        }

        assertThat(CheckInEvidence.of(awful)).hasSize(3);
    }

    // -------------------------------------------------------------- nutrition

    /**
     * Not logging is not skipping, and the diary must never be read as though it were.
     *
     * <p>One yoghurt typed in at eleven is below everybody's daily protein target. If a day like
     * that counted, the coach would tell an athlete they undereat protein when what they actually
     * do is log one thing a day.
     */
    @Test
    @DisplayName("a day with one snack in it is not a day of eating")
    void aSnackIsNotADay() {
        List<NutritionEntry> scraps = new ArrayList<>();
        for (int day = 0; day < 20; day++) {
            scraps.add(meal(TODAY.minusDays(day), 150, "8"));
        }

        assertThat(NutritionEvidence.of(scraps, 2600, 150)).isEmpty();
    }

    /** Eight full days before the diary says anything, and two thirds of them below target. */
    @Test
    @DisplayName("protein below target on most logged days is a fact; on half of them it is not")
    void proteinNeedsMostOfTheLoggedDays() {
        List<NutritionEntry> under = new ArrayList<>();
        for (int day = 0; day < 10; day++) {
            under.add(meal(TODAY.minusDays(day), 1400, "40"));
            under.add(meal(TODAY.minusDays(day), 1100, "40"));
        }

        assertThat(NutritionEvidence.of(under, 2600, 150))
                .anyMatch(fact -> fact.contains("below their daily protein target"))
                .allMatch(fact -> !fact.contains("skip"));

        List<NutritionEntry> half = new ArrayList<>(under.subList(0, 10));
        for (int day = 5; day < 10; day++) {
            half.add(meal(TODAY.minusDays(day), 1400, "90"));
            half.add(meal(TODAY.minusDays(day), 1100, "90"));
        }
        assertThat(NutritionEvidence.of(half, 2600, 150))
                .as("five days out of ten is not a habit")
                .noneMatch(fact -> fact.contains("protein"));
    }

    /** An entry with no protein on it understates the day, so the day says nothing about protein. */
    @Test
    @DisplayName("a meal logged without macros never becomes a protein shortfall")
    void anUnknownMacroIsNotAZero() {
        List<NutritionEntry> partial = new ArrayList<>();
        for (int day = 0; day < 10; day++) {
            partial.add(meal(TODAY.minusDays(day), 1400, "120"));
            partial.add(meal(TODAY.minusDays(day), 1100, null));
        }

        assertThat(NutritionEvidence.of(partial, 2600, 150))
                .noneMatch(fact -> fact.contains("protein"));
    }

    // ------------------------------------------------------------ the merge

    /**
     * The four halves join, and the one flag that gates the skipping guard does not travel with
     * them: a fact about sleep must never buy the right to say somebody skips their runs.
     */
    @Test
    @DisplayName("facts from the other halves never make the evidence cover adherence")
    void sleepDoesNotAuthoriseAClaimAboutTraining() {
        HabitEvidence training = HabitEvidence.of(
                java.util.Map.of(SportType.RUNNING, new Adherence(2, 1)), List.of());
        assertThat(training.isEmpty()).as("two sessions is below the training threshold").isTrue();

        HabitEvidence together = training.and(List.of("Slept badly on most days."));

        assertThat(together.isEmpty()).isFalse();
        assertThat(together.asPrompt()).contains("Slept badly");
        assertThat(together.coversAdherence()).isFalse();
        assertThat(NightlyJobs.claimsSkipping("tende a saltare gli allenamenti")).isTrue();
    }

    // -------------------------------------------------------------- fixtures

    /** Two readings inside the week that ended {@code weeksAgo} weeks before today. */
    private static List<WeightEntry> week(int weeksAgo, String kg) {
        return List.of(
                new WeightEntry(ATHLETE, TODAY.minusDays(7L * weeksAgo), new BigDecimal(kg)),
                new WeightEntry(ATHLETE, TODAY.minusDays(7L * weeksAgo + 3), new BigDecimal(kg)));
    }

    /** {@code howMany} consecutive check-ins ending {@code from} days ago, all rated the same. */
    private static List<DailyCheckIn> checkIns(int howMany, int from, SorenessArea sore) {
        List<DailyCheckIn> days = new ArrayList<>();
        for (int i = 0; i < howMany; i++) {
            days.add(new DailyCheckIn(ATHLETE, TODAY.minusDays(from + i), 4, 2,
                    sore == null ? 1 : 3, 2, 4,
                    sore == null ? 0 : SorenessArea.maskOf(Set.of(sore))));
        }
        return days;
    }

    private static NutritionEntry meal(LocalDate day, int kcal, String proteinG) {
        return new NutritionEntry(UUID.randomUUID(), ATHLETE, day, "pasto", "pasto", kcal, null,
                proteinG == null ? null : new BigDecimal(proteinG), null,
                NutritionSource.MANUAL, false);
    }
}
