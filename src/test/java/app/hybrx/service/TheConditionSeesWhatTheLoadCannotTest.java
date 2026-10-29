package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ConditionToday;
import app.hybrx.dto.ConditionToday.Reason;
import app.hybrx.dto.ConditionToday.Source;
import app.hybrx.dto.DailyCheckInView;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.dto.NutritionDay;
import app.hybrx.model.NutritionSource;
import app.hybrx.repository.HealthStepsRepository.StepsAverage;

/**
 * La condizione completa (Luca, 29/10: <i>«Condizione deve sempre considerare anche sonno, check-up, trend passi e macro
 * assunti»</i>), con i numeri approvati lo stesso giorno: {@code docs/lavoro/SETTIMANA-ADATTIVA.md} §3.0. Le righe della
 * fase B0 del piano, una per prova.
 */
class TheConditionSeesWhatTheLoadCannotTest {

    private static final LocalDate YESTERDAY = LocalDate.of(2026, 10, 28);

    private static DailyCheckInView checkUp(int sleep, int fatigue, int soreness) {
        return new DailyCheckInView(YESTERDAY.plusDays(1), sleep, fatigue, soreness, 2, 3, Set.of(), null,
                Instant.now());
    }

    private static NutritionDay ate(int kcal, int carbs, int protein) {
        var meal = new NutritionDay.Entry(UUID.randomUUID(), "pasto", kcal, BigDecimal.valueOf(carbs),
                BigDecimal.valueOf(protein), BigDecimal.TEN, NutritionSource.values()[0], false, Instant.now());
        return new NutritionDay(YESTERDAY, List.of(meal), targets());
    }

    private static NutritionDay.Targets targets() {
        return new NutritionDay.Targets(2500, 300, 150, 70, false, false);
    }

    private static ConditionToday of(Integer sleepMinutes, DailyCheckInView checkUp, StepsAverage lastThree,
            StepsAverage usual, NutritionDay yesterday, boolean trainedYesterday) {
        return Condition.of(sleepMinutes, checkUp, lastThree, usual, yesterday, trainedYesterday);
    }

    @Test
    @DisplayName("una notte da 5 h 30' toglie 10, e la qualità del check-up non si conta sopra")
    void aShortNight() {
        ConditionToday today = of(330, checkUp(1, 2, 2), null, null, null, false);

        assertThat(today.reasons()).containsExactly(Reason.SLEEP_UNDER_6);
        assertThat(today.points()).isEqualTo(10);
    }

    @Test
    @DisplayName("senza il telefono, la qualità del sonno del check-up: 2 toglie 5, 1 toglie 10")
    void theCheckUpSleepWithoutThePhone() {
        assertThat(of(null, checkUp(2, 2, 2), null, null, null, false).points()).isEqualTo(5);
        assertThat(of(null, checkUp(1, 2, 2), null, null, null, false).points()).isEqualTo(10);
        assertThat(of(null, checkUp(3, 2, 2), null, null, null, false).points()).isZero();
    }

    @Test
    @DisplayName("fatica 5 toglie 10, fatica 4 toglie 5, l'indolenzimento da 4 toglie 5")
    void fatigueAndSoreness() {
        assertThat(of(480, checkUp(4, 5, 2), null, null, null, false).reasons()).containsExactly(Reason.FATIGUE_5);
        assertThat(of(480, checkUp(4, 4, 4), null, null, null, false).reasons())
                .containsExactly(Reason.FATIGUE_4, Reason.SORENESS);
    }

    @Test
    @DisplayName("tre giorni oltre il 150% dei passi soliti e sopra 15.000: −5; sotto i 15.000 niente")
    void theStepsTrend() {
        assertThat(of(480, null, new StepsAverage(16_500, 3), new StepsAverage(10_000, 28), null, false).reasons())
                .containsExactly(Reason.STEPS_SPIKE);
        assertThat(of(480, null, new StepsAverage(14_000, 3), new StepsAverage(8_000, 28), null, false).reasons())
                .isEmpty();
    }

    @Test
    @DisplayName("ieri senza pasti: niente, e la «?» lo dice mancante")
    void noMealsYesterdayTakesNothing() {
        ConditionToday today = of(480, null, null, null, new NutritionDay(YESTERDAY, List.of(), targets()), true);

        assertThat(today.points()).isZero();
        assertThat(today.missing()).contains(Source.EATING, Source.CHECK_UP, Source.STEPS);
    }

    @Test
    @DisplayName("ieri sotto: calorie al 60%, proteine al 60%, carboidrati al 50% solo se ci si è allenati")
    void yesterdaysMacros() {
        NutritionDay low = ate(1500, 150, 90);

        assertThat(of(480, null, null, null, low, true).reasons())
                .containsExactly(Reason.KCAL_LOW, Reason.CARBS_LOW, Reason.PROTEIN_LOW);
        assertThat(of(480, null, null, null, low, false).reasons())
                .containsExactly(Reason.KCAL_LOW, Reason.PROTEIN_LOW);
        assertThat(of(480, null, null, null, ate(2400, 280, 140), true).reasons()).isEmpty();
    }

    @Test
    @DisplayName("tutto insieme non toglie oltre 30")
    void neverMoreThanThirty() {
        ConditionToday today = of(240, checkUp(1, 5, 5), new StepsAverage(20_000, 3), new StepsAverage(9_000, 28),
                ate(1000, 100, 50), true);

        assertThat(today.reasons().stream().mapToInt(Reason::points).sum()).isGreaterThan(30);
        assertThat(today.points()).isEqualTo(30);
    }

    @Test
    @DisplayName("senza telefono né check-up né pasti l'anello è il carico di oggi")
    void nothingKnownIsTheLoad() {
        ConditionToday today = of(null, null, null, null, null, false);

        assertThat(today.points()).isZero();
        assertThat(today.missing()).containsExactlyInAnyOrder(Source.values());
    }

    @Test
    @DisplayName("l'anello toglie la condizione dal carico, e non scende sotto 10")
    void theRingSubtractsIt() {
        ConditionToday ten = new ConditionToday(List.of(Reason.SLEEP_UNDER_6), Set.of());

        assertThat(rested(ten).readiness()).isEqualTo(90);
        assertThat(rested(ten).readinessParts().body()).isEqualTo(10);
        assertThat(rested(ConditionToday.none()).readiness()).isEqualTo(100);
    }

    @Test
    @DisplayName("quando il corpo toglie più della settimana e della fatica, la frase sotto lo dice")
    void theSentenceNamesTheBody() {
        ConditionToday thirty = new ConditionToday(
                List.of(Reason.SLEEP_UNDER_5, Reason.FATIGUE_5, Reason.STEPS_SPIKE), Set.of());

        assertThat(rested(thirty).readiness()).isEqualTo(70);
        assertThat(rested(thirty).readinessNote()).isEqualTo("body.good");
    }

    @Test
    @DisplayName("il coach legge cosa la condizione ha tolto e cosa non sapeva, e che è già dentro al numero")
    void theCoachReadsTheSameFigure() {
        String line = Condition.forThePrompt(new ConditionToday(List.of(Reason.SLEEP_UNDER_6, Reason.KCAL_LOW),
                Set.of(Source.CHECK_UP)));

        assertThat(line).contains("takes off 15 (at most 30)")
                .contains("slept under 6 hours last night (-10)")
                .contains("yesterday's logged calories under 70% of target (-5)")
                .contains("not known today, so it takes nothing off: check-up")
                .contains("already inside the readiness score");
    }

    /** Una settimana nella norma e niente negli ultimi tre giorni: il carico da solo direbbe 100. */
    private static DashboardSummary rested(ConditionToday condition) {
        return new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), condition);
    }
}
