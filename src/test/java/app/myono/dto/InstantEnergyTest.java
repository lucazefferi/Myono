package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.InstantEnergy.State;
import app.myono.model.LookStyle;
import app.myono.model.NutritionSource;

/**
 * «Energia istantanea» (30/12, Davide): green, yellow and red from yesterday and today together, and the grey question instead of a
 * bad reading when the meals may only be missing. A day here burns 2000 kcal: 1600 resting and 400 active, from the device.
 */
class InstantEnergyTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 30);
    /** Four in the afternoon: half of the day of eating, which began at four. */
    private static final ZonedDateTime NOW = at("2026-12-30T16:00");
    private static final DailyEnergy YESTERDAY = new DailyEnergy(400, true, 2000, DailyEnergy.Scope.DAY, false);
    private static final DailyEnergy SO_FAR = new DailyEnergy(200, true, 1000, DailyEnergy.Scope.DAY, false);

    private static ZonedDateTime at(String local) {
        return LocalDateTime.parse(local).atZone(ROME);
    }

    private static NutritionDay today(int kcal, String when) {
        return new NutritionDay(DAY, kcal == 0 ? List.of() : List.of(new NutritionDay.Entry(UUID.randomUUID(), "Pasto", kcal,
                BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, NutritionSource.TEXT, false, at(when).toInstant())),
                new NutritionDay.Targets(null, null, null, null, false, false));
    }

    private static NutritionHistoryDay yesterday(int kcal) {
        return new NutritionHistoryDay(DAY.minusDays(1), kcal, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, kcal == 0 ? 0 : 3);
    }

    private static InstantEnergy read(int eatenToday, Integer eatenYesterday) {
        return InstantEnergy.of(today(eatenToday, "2026-12-30T13:00"), eatenYesterday == null ? null : yesterday(eatenYesterday),
                SO_FAR, YESTERDAY, null, NOW);
    }

    private static AthleteProfile profile() {
        return new AthleteProfile("Tester", "tester@example.com", LocalDate.of(1990, 1, 1), new BigDecimal("80"),
                new BigDecimal("180"), null, null, null, null, null, null, null, null, null, null, null, LookStyle.BENTO, false);
    }

    @Test
    @DisplayName("green, yellow from a fifth of a day missing, red from two fifths")
    void theThreeColours() {
        assertThat(read(1000, 1800)).as("200 missing: halfway up the green").isEqualTo(new InstantEnergy(State.READY, 60));
        assertThat(read(1000, 1601).state()).as("399 missing").isEqualTo(State.READY);
        assertThat(read(1000, 1600)).as("400 missing: where yellow begins, straight up").isEqualTo(new InstantEnergy(State.LOW, 0));
        assertThat(read(1000, 1201).state()).isEqualTo(State.LOW);
        assertThat(read(1000, 1200)).as("800 missing").isEqualTo(new InstantEnergy(State.EMPTY, -60));
        assertThat(read(300, 500).angle()).as("the needle stops at the end").isEqualTo(-120);
    }

    /** Davide, 30/12, with more eaten than burned: «dovrebbe essere al massimo non a 3/4». */
    @Test
    @DisplayName("who ate what was burned is full, and more than that stays full")
    void levelIsFull() {
        assertThat(read(1000, 2000)).isEqualTo(new InstantEnergy(State.READY, 120));
        assertThat(read(1100, null)).as("yesterday not logged").isEqualTo(new InstantEnergy(State.READY, 120));
        assertThat(read(3000, 3000).angle()).isEqualTo(120);
        assertThat(read(1000, 2000).ticks()).allMatch(InstantEnergy.Tick::lit);
    }

    @Test
    @DisplayName("a yesterday with no meals logged is left out, not counted as fasting")
    void yesterdayWithoutMeals() {
        assertThat(read(1000, null).state()).isEqualTo(State.READY);
        assertThat(read(1000, 0).state()).isEqualTo(State.READY);
    }

    @Test
    @DisplayName("a poor reading with no meal logged for six hours asks instead of judging; a good one stays")
    void theQuestion() {
        assertThat(InstantEnergy.of(today(300, "2026-12-30T10:00"), yesterday(1500), SO_FAR, YESTERDAY, null, NOW))
                .isEqualTo(new InstantEnergy(State.UNKNOWN, null));
        assertThat(InstantEnergy.of(today(300, "2026-12-30T10:01"), yesterday(1500), SO_FAR, YESTERDAY, null, NOW).state())
                .isEqualTo(State.EMPTY);
        assertThat(InstantEnergy.of(today(1000, "2026-12-30T08:00"), yesterday(2000), SO_FAR, YESTERDAY, null, NOW).state())
                .isEqualTo(State.READY);
        assertThat(read(0, null).state()).as("nothing logged on either day").isEqualTo(State.UNKNOWN);
    }

    @Test
    @DisplayName("before ten in the morning nobody is asked for a meal")
    void notAtDawn() {
        DailyEnergy dawn = new DailyEnergy(0, true, 300, DailyEnergy.Scope.DAY, false);
        assertThat(InstantEnergy.of(today(0, null), yesterday(1300), dawn, YESTERDAY, null, at("2026-12-30T09:59")).state())
                .isEqualTo(State.EMPTY);
        assertThat(InstantEnergy.of(today(0, null), yesterday(1300), dawn, YESTERDAY, null, at("2026-12-30T10:00")).state())
                .isEqualTo(State.UNKNOWN);
    }

    @Test
    @DisplayName("without a device the burning is the formula's, and without a weight either there is no card")
    void withoutADevice() {
        DailyEnergy none = new DailyEnergy(0, false);
        assertThat(InstantEnergy.of(today(1000, "2026-12-30T13:00"), yesterday(2000), none, none, null, NOW)).isNull();
        int aDay = (int) Math.round(app.myono.service.RestingMetabolism.kcalPerDay(profile())
                * app.myono.service.RestingMetabolism.DAILY_LIFE_FACTOR);
        assertThat(InstantEnergy.of(today(aDay / 2, "2026-12-30T13:00"), yesterday(aDay), none, none, profile(), NOW).angle())
                .as("level with the formula").isEqualTo(120);
        assertThat(InstantEnergy.of(today(aDay / 2, "2026-12-30T13:00"), yesterday(aDay / 2), none, none, profile(), NOW).state())
                .isEqualTo(State.EMPTY);
    }

    @Test
    @DisplayName("the ticks light up to the needle, and with nothing to say none is lit and no light is drawn")
    void theDial() {
        InstantEnergy ready = new InstantEnergy(State.READY, 60);
        assertThat(ready.ticks()).hasSize(41);
        assertThat(ready.ticks().stream().filter(InstantEnergy.Tick::lit)).hasSize(31);
        assertThat(ready.sweep().path()).startsWith("M").doesNotContain("NaN");
        InstantEnergy unknown = new InstantEnergy(State.UNKNOWN, null);
        assertThat(unknown.ticks()).noneMatch(InstantEnergy.Tick::lit);
        assertThat(unknown.sweep()).isNull();
        assertThat(new InstantEnergy(State.EMPTY, -120).edge()).isNull();
    }

    /** 02/01, Davide: «Come faccio ad avere energia da vendere se sono a 0 kcal e deficit di 800?». */
    @Test
    @DisplayName("what was eaten in excess yesterday is not energy for today, and nothing eaten today is never green")
    void yesterdaysExcessIsNotEnergy() {
        assertThat(InstantEnergy.of(today(0, null), yesterday(3200), SO_FAR, YESTERDAY, null, NOW).state()).isEqualTo(State.UNKNOWN);
        assertThat(read(600, 3200)).as("the same as after a level day").isEqualTo(read(600, 2000));
        assertThat(read(1000, 1200).state()).as("a deficit still weighs").isEqualTo(State.EMPTY);
    }
}
