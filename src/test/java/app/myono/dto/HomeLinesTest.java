package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.repository.PhoneHistoryRepository.FigureDay;

/**
 * <b>The small lines of the new Bento's tiles (15/12)</b>: one line per figure from two days up, each day at its own
 * place in the week, and the HRV tile reads the latest day.
 */
class HomeLinesTest {

    private static final LocalDate SINCE = LocalDate.parse("2026-12-09");

    private static FigureDay day(String figure, String day, String value) {
        return new FigureDay(figure, LocalDate.parse(day), value == null ? null : new BigDecimal(value));
    }

    @Test
    @DisplayName("a figure with one day has no line, two days have one, and a missing value is not a day")
    void aLineNeedsTwoDays() {
        HomeLines lines = HomeLines.of(List.of(
                day("passi", "2026-12-10", "4000"),
                day("sonno", "2026-12-10", "420"), day("sonno", "2026-12-12", "480"),
                day("calorie", "2026-12-11", "2100"), day("calorie", "2026-12-12", null)), SINCE);
        assertThat(lines.path("passi")).isNull();
        assertThat(lines.path("calorie")).as("a day without a value is not counted").isNull();
        assertThat(lines.path("sonno")).isNotNull().startsWith("M");
    }

    @Test
    @DisplayName("each day sits at its own place: the first day of the window on the left, today on the right")
    void eachDayAtItsPlace() {
        HomeLines lines = HomeLines.of(List.of(day("passi", "2026-12-09", "1000"), day("passi", "2026-12-15", "9000")),
                SINCE);
        String path = lines.path("passi");
        assertThat(path).as("the first day at x 2, low at the bottom").startsWith("M 2.00 25.00");
        assertThat(path).as("today at x 98, high at the top").endsWith("98.00 3.00");
    }

    @Test
    @DisplayName("the HRV of the tile is the latest day, rounded")
    void theLatestHrv() {
        HomeLines lines = HomeLines.of(List.of(day("hrv", "2026-12-14", "70.6"), day("hrv", "2026-12-12", "55")), SINCE);
        assertThat(lines.hrv()).isEqualTo(71);
        assertThat(HomeLines.none().hrv()).isNull();
        assertThat(HomeLines.none().path("hrv")).isNull();
    }

    @Test
    @DisplayName("«Bruciate oggi» is a line over the six closed days, today left out, a missing day skipped, the last one lit")
    void theBurnLine() {
        HomeLines lines = HomeLines.of(List.of(day("calorie", "2026-12-09", "2000"), day("calorie", "2026-12-13", "2500"),
                day("calorie", "2026-12-14", "1250"), day("calorie", "2026-12-15", "3000")), SINCE);
        assertThat(lines.burn()).extracting(HomeLines.Dot::day).as("today, the 15th, is not closed")
                .containsExactly(SINCE, LocalDate.parse("2026-12-13"), LocalDate.parse("2026-12-14"));
        assertThat(lines.burn()).extracting(HomeLines.Dot::last).containsExactly(false, false, true);
        assertThat(lines.burn().get(1).y()).isLessThan(lines.burn().get(0).y());
        assertThat(lines.burn().get(0).x()).isLessThan(lines.burn().get(2).x());
        assertThat(lines.burnPath()).startsWith("M");
        assertThat(HomeLines.none().burn()).isEmpty();
        assertThat(HomeLines.of(List.of(day("calorie", "2026-12-14", "10"), day("calorie", "2026-12-15", "10")), SINCE).burn())
                .as("one closed day draws no line").isEmpty();
    }

    @Test
    void theStepsAreSevenColumnsToo() {
        HomeLines lines = HomeLines.of(List.of(day("passi", "2026-12-10", "12000"), day("passi", "2026-12-15", "3000")), SINCE);
        assertThat(lines.steps()).extracting(HomeLines.Column::height).containsExactly(0, 100, 0, 0, 0, 0, 25);
        assertThat(lines.steps().get(6).today()).isTrue();
        assertThat(HomeLines.none().steps()).isEmpty();
    }
}
