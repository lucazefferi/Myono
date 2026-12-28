package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlanReview.Role;
import app.myono.dto.PlanReview.Slot;
import app.myono.dto.PlanWishes.HardRun;
import app.myono.model.SportType;

/** What the coach changed in a plan, as its column keeps it (V307): the weeks are written again many times, and read it. */
class PlanReviewTest {

    @Test
    @DisplayName("la colonna si rilegge com'era: i giorni e il turno delle corse dure")
    void theColumnReadsBack() {
        PlanReview review = new PlanReview(Map.of(DayOfWeek.MONDAY, new Slot(SportType.STRENGTH, Role.LEGS),
                DayOfWeek.SUNDAY, new Slot(SportType.RUNNING, Role.LONG)), List.of(HardRun.HILLS, HardRun.THRESHOLD));

        assertThat(review.column()).isEqualTo("MONDAY=strength-legs;SUNDAY=running-long;RUNS=HILLS,THRESHOLD");
        assertThat(PlanReview.read(review.column())).isEqualTo(review);
        assertThat(PlanReview.NONE.column()).as("niente da tenere").isNull();
        assertThat(PlanReview.read(null)).isEqualTo(PlanReview.NONE);
    }

    @Test
    @DisplayName("un pezzo che non si legge più resta fuori, il resto vale")
    void anUnknownPieceIsLeftOut() {
        assertThat(PlanReview.read("MONDAY=strength-legs;FUNDAY=running-long;TUESDAY=chess-hard;RUNS=HILLS,SPRINT;rotto"))
                .isEqualTo(new PlanReview(Map.of(DayOfWeek.MONDAY, new Slot(SportType.STRENGTH, Role.LEGS)),
                        List.of(HardRun.HILLS)));
    }

    @Test
    @DisplayName("la settimana più lunga che si può scrivere entra nella colonna")
    void theLongestWeekFits() {
        Slot longest = null;
        for (SportType sport : SportType.values()) {
            for (Role role : Role.values()) {
                Slot one = new Slot(sport, role);
                assertThat(Slot.read(one.code())).as(one.code()).isEqualTo(one);
                longest = longest == null || one.code().length() > longest.code().length() ? one : longest;
            }
        }
        Map<DayOfWeek, Slot> week = new EnumMap<>(DayOfWeek.class);
        for (DayOfWeek day : DayOfWeek.values()) {
            week.put(day, longest);
        }
        PlanReview review = new PlanReview(week, List.of(HardRun.THRESHOLD, HardRun.INTERVALS, HardRun.FARTLEK, HardRun.HILLS));

        assertThat(review.column()).isNotNull().hasSizeLessThanOrEqualTo(PlanReview.COLUMN);
        assertThat(PlanReview.read(review.column())).isEqualTo(review);
    }
}
