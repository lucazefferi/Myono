package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import app.myono.dto.DisciplineMix;
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;
import app.myono.service.PlanWriter.Workout;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The long run of a plan that begins during a week (29/12). Its first test falls late, two hard runs in the week after left the
 * long run a weekday, and every later week kept it: with four runs, begun on a Friday, 16 choices of days out of 30.
 */
class TheLongRunIsOnTheWeekendTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    @ParameterizedTest
    @EnumSource(value = DayOfWeek.class, names = {"WEDNESDAY", "FRIDAY", "SUNDAY"})
    @DisplayName("un piano che parte a metà settimana: il lungo sta nel weekend, se fra le dure c'è posto")
    void whateverTheDays(DayOfWeek starts) {
        for (int runs = 4; runs <= 5; runs++) {
            List<Set<DayOfWeek>> onAWeekday = new ArrayList<>();
            for (Set<DayOfWeek> days : withAWeekend(runs)) {
                List<DayOfWeek> longs = weeks(starts, runs, days).stream().skip(1).flatMap(week -> week.sessions().stream())
                        .map(MixedWeeks.Placed::session).filter(one -> one.workout().name().startsWith("RUN_LONG"))
                        .map(one -> one.day().getDayOfWeek()).toList();
                assertThat(longs).as(days.toString()).isNotEmpty();
                if (longs.stream().filter(day -> day.compareTo(DayOfWeek.FRIDAY) <= 0).count() * 2 > longs.size()) {
                    onAWeekday.add(days);
                }
            }

            assertThat(onAWeekday).as("%s corse, dal %s: dove il lungo resta in settimana", runs, starts)
                    .hasSizeLessThanOrEqualTo(3).noneMatch(TheLongRunIsOnTheWeekendTest::hasRoom);
        }
    }

    @Test
    @DisplayName("la settimana dopo il test ha una corsa dura sola, e solo quella; chi parte di lunedì ne tiene due")
    void onlyTheWeekAfterTheTest() {
        Set<DayOfWeek> days = EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY);

        assertThat(hardRuns(DayOfWeek.FRIDAY, days).subList(1, 3)).containsExactly(1L, 2L);
        assertThat(hardRuns(DayOfWeek.MONDAY, days).subList(1, 3)).containsExactly(2L, 2L);
    }

    private static List<Long> hardRuns(DayOfWeek starts, Set<DayOfWeek> days) {
        return weeks(starts, days.size(), days).stream().map(week -> week.sessions().stream().map(MixedWeeks.Placed::session)
                .map(PlanWriter.Session::workout).filter(Workout::hard).filter(one -> !one.name().startsWith("RUN_LONG")).count()).toList();
    }

    private static List<MixedWeeks.Week> weeks(DayOfWeek starts, int runs, Set<DayOfWeek> days) {
        LocalDate start = MONDAY.with(starts);
        return MixedWeeks.write(new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, start, start,
                start.plusWeeks(12).minusDays(1), null, runs, EnumSet.complementOf(EnumSet.copyOf(days)), Set.of(),
                new BigDecimal("30"), 330, false), DisciplineMix.read("RUNNING:" + runs));
    }

    /** Every choice of that many days with a Saturday or a Sunday in it. */
    private static List<Set<DayOfWeek>> withAWeekend(int many) {
        List<Set<DayOfWeek>> all = new ArrayList<>();
        for (int mask = 0; mask < 1 << 7; mask++) {
            Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
            for (DayOfWeek day : DayOfWeek.values()) {
                if ((mask >> day.ordinal() & 1) == 1) {
                    days.add(day);
                }
            }
            if (days.size() == many && (days.contains(DayOfWeek.SATURDAY) || days.contains(DayOfWeek.SUNDAY))) {
                all.add(days);
            }
        }
        return all;
    }

    /** Whether a weekend day and two others are never next to each other, from one week to the next too. */
    private static boolean hasRoom(Set<DayOfWeek> days) {
        return days.stream().filter(day -> day.compareTo(DayOfWeek.FRIDAY) > 0).anyMatch(weekend -> days.stream()
                .filter(one -> apart(one, weekend)).anyMatch(one -> days.stream()
                        .anyMatch(other -> apart(other, weekend) && apart(other, one))));
    }

    private static boolean apart(DayOfWeek one, DayOfWeek other) {
        return one != other && one.plus(1) != other && other.plus(1) != one;
    }
}
