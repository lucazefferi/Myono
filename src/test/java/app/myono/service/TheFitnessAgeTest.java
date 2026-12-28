package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.Sex;

/** «Il tuo 2026», 28/12: the fitness age and the rank come from one run and a published table, and a doubt says nothing. */
class TheFitnessAgeTest {

    @Test
    @DisplayName("l'ossigeno di una corsa è quello delle tabelle di Daniels: 20 minuti sui 5 km valgono 49,8")
    void theFormula() {
        assertThat(FitnessAge.oxygenOf(5000, 1200)).isCloseTo(49.8, within(.1));
        assertThat(FitnessAge.oxygenOf(10_000, 3000)).isCloseTo(40.0, within(.1));
    }

    @Test
    @DisplayName("un chilometro, un'ultramaratona, un tempo a zero e un GPS impazzito non dicono niente")
    void whatTheFormulaIsNotFor() {
        assertThat(FitnessAge.oxygenOf(1000, 200)).isZero();
        assertThat(FitnessAge.oxygenOf(60_000, 20_000)).isZero();
        assertThat(FitnessAge.oxygenOf(5000, 0)).isZero();
        assertThat(FitnessAge.oxygenOf(5000, 500)).isZero();
    }

    @Test
    @DisplayName("chi sta in mezzo alla sua età ha la sua età, e metà delle persone sotto")
    void theMiddle() {
        assertThat(FitnessAge.of(42.4, 35, Sex.MALE)).isEqualTo(new FitnessAge.Result(35, 50));
        assertThat(FitnessAge.of(26.7, 45, Sex.FEMALE)).isEqualTo(new FitnessAge.Result(45, 50));
    }

    @Test
    @DisplayName("tre quarti e nove su dieci sono quelli del registro, e oltre non si dice di più")
    void theShares() {
        assertThat(FitnessAge.of(49.2, 35, Sex.MALE).betterThan()).isEqualTo(75);
        assertThat(FitnessAge.of(56.5, 35, Sex.MALE).betterThan()).isEqualTo(90);
        assertThat(FitnessAge.of(80, 35, Sex.MALE)).isEqualTo(new FitnessAge.Result(20, 90));
    }

    @Test
    @DisplayName("sotto la metà non si dice: può essere una corsa facile. E nemmeno senza sesso o età, o fuori dalle età del registro")
    void aDoubtSaysNothing() {
        assertThat(FitnessAge.of(42.3, 35, Sex.MALE)).isNull();
        assertThat(FitnessAge.of(50, 35, null)).isNull();
        assertThat(FitnessAge.of(50, null, Sex.MALE)).isNull();
        assertThat(FitnessAge.of(50, 17, Sex.MALE)).isNull();
        assertThat(FitnessAge.of(50, 70, Sex.MALE)).isNull();
    }

    @Test
    @DisplayName("più fiato non fa mai più vecchi né più in basso, a nessuna età, e non si è mai più vecchi dei propri anni")
    void itNeverGoesTheWrongWay() {
        for (Sex sex : Sex.values()) {
            for (int age = FitnessAge.YOUNGEST; age <= FitnessAge.OLDEST; age++) {
                FitnessAge.Result before = null;
                for (double oxygen = 15; oxygen < 85; oxygen += .1) {
                    FitnessAge.Result now = FitnessAge.of(oxygen, age, sex);
                    if (now == null) {
                        assertThat(before).as("%s %s, %s", sex, age, oxygen).isNull();
                        continue;
                    }
                    assertThat(now.years()).isBetween(Math.min(age, FitnessAge.FLOOR), age);
                    assertThat(now.betterThan()).isBetween(50, 90);
                    if (before != null) {
                        assertThat(now.years()).isLessThanOrEqualTo(before.years());
                        assertThat(now.betterThan()).isGreaterThanOrEqualTo(before.betterThan());
                    }
                    before = now;
                }
            }
        }
    }

    @Test
    @DisplayName("le settimane di fila: la fila più lunga, e un lunedì saltato la spezza")
    void theRowOfWeeks() {
        LocalDate monday = LocalDate.of(2026, 3, 2);
        assertThat(YearRecapService.longestRow(List.of())).isZero();
        assertThat(YearRecapService.longestRow(List.of(monday))).isEqualTo(1);
        assertThat(YearRecapService.longestRow(List.of(monday, monday.plusWeeks(1), monday.plusWeeks(3), monday.plusWeeks(4),
                monday.plusWeeks(5)))).isEqualTo(3);
    }
}
