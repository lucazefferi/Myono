package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.model.Experience;
import app.myono.model.GymFocus;
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;
import app.myono.service.PlanWriter.Week;
import app.myono.service.PlanWriter.Workout;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A plan follows the method the guide's defaults give it (21/12, Luca: «Metodo nel piano», «stessa logica deve esserci anche
 * in palestra e in futuro negli altri sport»): Java chooses it from the level, the days and the purpose.
 */
class APlanFollowsItsMethodTest {

    private static final LocalDate MONDAY = LocalDate.of(2027, 1, 4);
    private static final List<Workout> HARD = List.of(Workout.RUN_THRESHOLD, Workout.RUN_INTERVALS, Workout.RUN_FARTLEK,
            Workout.RUN_HILLS);

    private static PlanWriter.Spec spec(PlanPurpose purpose, int perWeek, Experience band) {
        LocalDate end = MONDAY.plusWeeks(12).minusDays(2);
        return new PlanWriter.Spec(purpose, SportType.RUNNING, null, MONDAY, MONDAY, end, null, perWeek, Set.of(), Set.of(),
                new BigDecimal("30"), 300, band != null && band.isNew(), Map.of(),
                new PlanWriter.Levels(null, null, Map.of(), band));
    }

    private static Set<Workout> hardRuns(PlanWriter.Spec spec) {
        return PlanWriter.write(spec).stream().map(Week::sessions).flatMap(List::stream).map(PlanWriter.Session::workout)
                .filter(HARD::contains).collect(java.util.stream.Collectors.toSet());
    }

    @Test
    @DisplayName("an esordiente runs everything easy: no hard run in the whole plan")
    void anEsordienteRunsEasy() {
        PlanWriter.Spec spec = spec(PlanPurpose.IMPROVE_SPORT, 4, Experience.JUST_STARTED);
        assertThat(RunMethod.of(spec)).isEqualTo(RunMethod.EASY_BASE);
        assertThat(hardRuns(spec)).isEmpty();
    }

    @Test
    @DisplayName("an amatore with four runs trains polarized: intervals and hills, never threshold or fartlek")
    void anAmatoreWithFourRunsIsPolarized() {
        PlanWriter.Spec spec = spec(PlanPurpose.IMPROVE_SPORT, 4, Experience.ONE_TO_TWO);
        assertThat(RunMethod.of(spec)).isEqualTo(RunMethod.POLARIZED);
        assertThat(hardRuns(spec)).containsExactlyInAnyOrder(Workout.RUN_INTERVALS, Workout.RUN_HILLS);
    }

    @Test
    @DisplayName("back from an injury is polarized; five runs, a principiante or an expert are Daniels, as every plan before")
    void theOthersAreDaniels() {
        assertThat(RunMethod.of(spec(PlanPurpose.INJURY_RETURN, 4, Experience.OVER_FIVE))).isEqualTo(RunMethod.POLARIZED);
        assertThat(RunMethod.of(spec(PlanPurpose.IMPROVE_SPORT, 5, Experience.ONE_TO_TWO))).isEqualTo(RunMethod.DANIELS);
        assertThat(RunMethod.of(spec(PlanPurpose.IMPROVE_SPORT, 4, Experience.UNDER_A_YEAR))).isEqualTo(RunMethod.DANIELS);
        PlanWriter.Spec expert = spec(PlanPurpose.IMPROVE_SPORT, 4, Experience.OVER_FIVE);
        assertThat(RunMethod.of(expert)).isEqualTo(RunMethod.DANIELS);
        assertThat(hardRuns(expert)).contains(Workout.RUN_THRESHOLD, Workout.RUN_INTERVALS);
    }

    @Test
    @DisplayName("the runs named in the box still win over the method")
    void theBoxWins() {
        PlanWriter.Spec spec = spec(PlanPurpose.IMPROVE_SPORT, 4, Experience.ONE_TO_TWO)
                .withHardRuns(List.of(Workout.RUN_THRESHOLD, Workout.RUN_INTERVALS));
        assertThat(hardRuns(spec)).contains(Workout.RUN_THRESHOLD);
    }

    @Test
    @DisplayName("a plan that does not run has no running method")
    void noRunNoMethod() {
        LocalDate end = MONDAY.plusWeeks(8);
        assertThat(RunMethod.of(new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.SWIMMING, null, MONDAY, MONDAY,
                end, null, 3, Set.of(), Set.of(), BigDecimal.TEN, 300, false))).isNull();
    }

    @Test
    @DisplayName("the gym method follows the module's table: level, goal, time, sports and age")
    void theGymMethod() {
        Set<SportType> none = Set.of();
        assertThat(GymMethod.of(Experience.UNDER_A_YEAR, GymFocus.HYPERTROPHY, 60, none, false)).isEqualTo(GymMethod.LINEAR);
        assertThat(GymMethod.of(Experience.OVER_FIVE, GymFocus.STRENGTH, 60, none, true)).isEqualTo(GymMethod.LINEAR);
        assertThat(GymMethod.of(Experience.OVER_FIVE, GymFocus.COMING_BACK, 60, none, false)).isEqualTo(GymMethod.LINEAR);
        assertThat(GymMethod.of(Experience.TWO_TO_FOUR, GymFocus.HYPERTROPHY, 60, Set.of(SportType.RUNNING), false))
                .isEqualTo(GymMethod.CONCURRENT);
        assertThat(GymMethod.of(Experience.TWO_TO_FOUR, GymFocus.HYPERTROPHY, 45, none, false)).isEqualTo(GymMethod.SUPERSETS);
        assertThat(GymMethod.of(Experience.TWO_TO_FOUR, GymFocus.STRENGTH, 60, none, false)).isEqualTo(GymMethod.BLOCKS);
        assertThat(GymMethod.of(Experience.ONE_TO_TWO, GymFocus.STRENGTH, 60, none, false)).isEqualTo(GymMethod.UNDULATING);
        assertThat(GymMethod.of(Experience.ONE_TO_TWO, GymFocus.HYPERTROPHY, 75, none, false))
                .isEqualTo(GymMethod.UNDULATING);
    }

    @Test
    @DisplayName("weight loss asks the coach to keep the loads, not for short rests and density work")
    void weightLossKeepsTheLoads() {
        assertThat(GymFocus.FAT_LOSS.instruction()).contains("never lighter loads").doesNotContain("Short rests,")
                .contains("no short rests or density work");
    }
}
