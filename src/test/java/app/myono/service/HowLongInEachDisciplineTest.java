package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DisciplineChoice;
import app.myono.dto.GoalsForm;
import app.myono.model.AthleteGoal;
import app.myono.model.Experience;
import app.myono.model.SportType;

/**
 * 16/12, Luca: «appena iniziato, meno di un anno, 1-2 anni, 2/4 anni, più di 5 anni», «cinque fasce 5 livelli», and the
 * running test from the band: «esordiente e principiante 2,5 k corsa, gli altri 5k».
 */
class HowLongInEachDisciplineTest {

    @Test
    @DisplayName("gli anni detti prima della domanda cadono nella loro fascia")
    void theYearsFallInTheirBand() {
        assertThat(Experience.fromYears(null)).isNull();
        assertThat(Experience.fromYears(0)).isEqualTo(Experience.UNDER_A_YEAR);
        assertThat(Experience.fromYears(2)).isEqualTo(Experience.ONE_TO_TWO);
        assertThat(Experience.fromYears(3)).isEqualTo(Experience.TWO_TO_FOUR);
        assertThat(Experience.fromYears(4)).isEqualTo(Experience.TWO_TO_FOUR);
        assertThat(Experience.fromYears(12)).isEqualTo(Experience.OVER_FIVE);
        assertThat(Experience.fromForm("OVER_FIVE")).isEqualTo(Experience.OVER_FIVE);
        assertThat(Experience.fromForm("ten")).isNull();
    }

    @Test
    @DisplayName("il test di corsa: 2,5 km per esordiente e principiante, 5 per gli altri; senza fascia lo dice la settimana")
    void theTestFollowsTheBand() {
        assertThat(PlanWriter.runTestKm(Experience.JUST_STARTED, BigDecimal.valueOf(40))).isEqualByComparingTo("2.5");
        assertThat(PlanWriter.runTestKm(Experience.UNDER_A_YEAR, null)).isEqualByComparingTo("2.5");
        assertThat(PlanWriter.runTestKm(Experience.ONE_TO_TWO, BigDecimal.valueOf(5))).isEqualByComparingTo("5");
        assertThat(PlanWriter.runTestKm(Experience.OVER_FIVE, null)).isEqualByComparingTo("5");
        assertThat(PlanWriter.runTestKm(null, BigDecimal.valueOf(10))).isEqualByComparingTo("2.5");
        assertThat(PlanWriter.runTestKm(null, BigDecimal.valueOf(20))).isEqualByComparingTo("5");
    }

    @Test
    @DisplayName("la fascia scelta nella tendina arriva alla disciplina, con gli anni che le regole di prima leggono")
    void theBandReachesTheDiscipline() {
        DisciplineChoice running = new DisciplineChoice(SportType.RUNNING);
        running.setSelected(true);
        running.setExperience("TWO_TO_FOUR");

        assertThat(running.toDiscipline().level().band()).isEqualTo(Experience.TWO_TO_FOUR);
        assertThat(running.toDiscipline().level().yearsTraining()).isEqualTo(3);
    }

    @Test
    @DisplayName("«Allenarmi» spento toglie ogni disciplina, anche quella scritta a mano; «Gestire il peso» spento il peso")
    void aPartSwitchedOffTakesItsAnswers() {
        DisciplineChoice running = new DisciplineChoice(SportType.RUNNING);
        running.setSelected(true);
        DisciplineChoice own = new DisciplineChoice(SportType.OTHER);
        own.setSelected(true);
        own.setSportName("Calcio");
        GoalsForm form = new GoalsForm();
        form.setDisciplines(new java.util.ArrayList<>(List.of(running, own)));
        form.setGoals(new java.util.ArrayList<>(List.of(new GoalsForm.Row(AthleteGoal.WEIGHT_LOSS, true))));
        form.setTargetWeightKg(BigDecimal.valueOf(72));
        form.setTraining(false);
        form.setWeight(false);

        form.dropTheSwitchedOff();

        assertThat(form.selectedDisciplines()).isEmpty();
        assertThat(form.selected()).doesNotContain(AthleteGoal.WEIGHT_LOSS);
        assertThat(form.getTargetWeightKg()).isNull();
    }
}
