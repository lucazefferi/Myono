package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.hybrx.dto.ActivitySummary;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.repository.ActivityQueryRepository;
import app.hybrx.repository.UserDisciplineRepository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The last seven days, one row each, with what was trained on them.
 *
 * <p>Asked for by Davide: the weekly chart, but by day, and saying what was actually done — "dove non
 * mi alleno rimane vuoto o scrivi riposo". The weekly bars answer "how has the month gone"; a week of
 * days answers "what have I done", which is the question an athlete asks on a Thursday evening.
 *
 * <p>What has to hold:
 *
 * <ul>
 *   <li><b>all seven days are there</b>, trained or not. Rest is then visible by construction rather
 *       than by counting - an empty row is a rest day and nothing can claim otherwise;
 *   <li><b>the day is the athlete's own.</b> A workout at eleven at night in Rome belongs to that day,
 *       not to the UTC one after it - the same bug that once put times two hours out;
 *   <li><b>the bar is minutes priced by how hard they were.</b> Raw minutes was the first answer and
 *       came back from production as wrong: an hour of lifting, most of which is the rest between
 *       sets, stood two and a half times taller than a five-kilometre run that cost more. The
 *       amount beside each entry stays in that discipline's own unit, and {@code minutes()} stays
 *       the honest wall-clock total.
 * </ul>
 */
class SevenDaysTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 12);

    private ActivityQueryRepository activities;
    private DashboardService dashboard;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityQueryRepository.class);
        UserDisciplineRepository disciplines = mock(UserDisciplineRepository.class);
        AthleteClock clock = mock(AthleteClock.class);

        when(disciplines.findFor(any())).thenReturn(List.of());
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(activities.weeklyVolumes(any(), anyInt(), any(), any())).thenReturn(List.of());
        when(activities.trainingLoadOverLastDays(any(), anyInt())).thenReturn(0.0);

        dashboard = new DashboardService(activities, disciplines, clock);
    }

    /** A workout on a day, at a time of day, in Rome. */
    private static ActivitySummary at(LocalDate day, int hour, String sport,
            Integer seconds, Double meters) {
        return new ActivitySummary(UUID.randomUUID(),
                day.atTime(LocalTime.of(hour, 0)).atZone(ROME).toInstant(),
                sport, null, seconds, meters, null, null, null, null, null, null, null, null, null, null);
    }

    private List<DashboardSummary.DayPoint> days(ActivitySummary... rows) {
        when(activities.findPage(eq(ATHLETE), any(), anyInt(), eq(0))).thenReturn(List.of(rows));
        return dashboard.summaryFor(ATHLETE).lastSevenDays();
    }

    @Test
    @DisplayName("seven rows, oldest first, ending today")
    void alwaysSevenRowsEndingToday() {
        List<DashboardSummary.DayPoint> week = days();

        assertThat(week).hasSize(7);
        assertThat(week.get(0).day()).isEqualTo(TODAY.minusDays(6));
        assertThat(week.get(6).day()).isEqualTo(TODAY);
        assertThat(week.get(6).isToday(TODAY)).isTrue();
    }

    @Test
    @DisplayName("a day with nothing on it is a rest day, and says so by being empty")
    void anEmptyDayIsRest() {
        List<DashboardSummary.DayPoint> week = days(at(TODAY, 18, "RUNNING", 2400, 8000.0));

        assertThat(week.get(6).isRest()).isFalse();
        assertThat(week.get(5).isRest()).as("yesterday, untouched").isTrue();
        assertThat(week.get(5).entries()).isEmpty();
        assertThat(week.get(5).minutes()).isZero();
    }

    @Test
    @DisplayName("two workouts on one day are one row with both on it, and the minutes add up")
    void twoWorkoutsShareTheirDay() {
        List<DashboardSummary.DayPoint> week = days(
                at(TODAY, 7, "RUNNING", 2400, 8200.0),
                at(TODAY, 19, "STRENGTH", 2700, null));

        DashboardSummary.DayPoint day = week.get(6);
        assertThat(day.entries()).hasSize(2);
        assertThat(day.minutes()).isEqualTo(40 + 45);
        assertThat(day.entries()).extracting(DashboardSummary.DayEntry::sportSuffix)
                .containsExactly("running", "strength");
    }

    /**
     * Distance for the sports counted in distance, minutes for the rest.
     *
     * <p>The same rule the weekly targets use, so an athlete never meets kilometres in one place and
     * minutes in another for the same discipline.
     */
    @Test
    @DisplayName("a run is kilometres and an hour of lifting is minutes")
    void eachDisciplineInItsOwnUnit() {
        List<DashboardSummary.DayPoint> week = days(
                at(TODAY, 7, "RUNNING", 2400, 8200.0),
                at(TODAY, 19, "STRENGTH", 2700, null));

        assertThat(week.get(6).entries().get(0).amount()).isEqualTo("8,2 km");
        assertThat(week.get(6).entries().get(1).amount()).isEqualTo("45 min");
    }

    /**
     * The bar is that day against the busiest day on screen, in the 5% steps the CSS provides.
     *
     * <p>line-N rather than bar-N: the bar-N classes carry a width as well, which the weekly chart
     * wants and a column here does not - a half-length day would come out half as wide as its
     * neighbours as well as half as tall.
     */
    @Test
    @DisplayName("the longest day fills the bar and a half-length day fills half of it")
    void barsAreScaledToTheBusiestDay() {
        List<DashboardSummary.DayPoint> week = days(
                at(TODAY.minusDays(2), 18, "RUNNING", 3600, 12000.0),
                at(TODAY, 18, "RUNNING", 1800, 6000.0));

        assertThat(week.get(4).heightClass()).isEqualTo("line-100");
        assertThat(week.get(6).heightClass()).isEqualTo("line-50");
        assertThat(week.get(5).heightClass()).as("a rest day has no bar to draw").isEqualTo("line-0");
    }

    /**
     * The athlete's own midnight, not UTC's.
     *
     * <p>A run at eleven at night in Rome is 21:00 UTC and belongs to the day the athlete ran it. This
     * is the same class of bug as the times that once rendered two hours behind, and it would put a
     * Sunday long run on the Monday row.
     */
    @Test
    @DisplayName("a late-evening workout stays on the day it was done")
    void lateWorkoutsStayOnTheirDay() {
        List<DashboardSummary.DayPoint> week = days(at(TODAY.minusDays(1), 23, "RUNNING", 1800, 5000.0));

        assertThat(week.get(5).isRest()).as("yesterday, at eleven at night").isFalse();
        assertThat(week.get(6).isRest()).as("and today is still untouched").isTrue();
    }

    /**
     * The report that changed this chart: "per un giorno in cui e' prevista una sessione di pesi e
     * l'utente effettivamente esegue la sessione, ricarica la colonna piena al massimo. Quando invece
     * e' prevista una corsa di cinque chilometri, anche se l'utente ne fa sei, ricarica una colonna
     * molto bassa. Non c'e' coerenza."
     *
     * <p>On wall-clock minutes those two days were 60 and 25, so the run came out at 40% of the gym
     * day. Priced by MET they are 60 x 3.5 against 25 x 8.3 - within three per cent of each other,
     * which is what an athlete comparing the two days sees when they think about it.
     */
    @Test
    @DisplayName("an hour of lifting and a five-kilometre run draw the same column")
    void aGymHourDoesNotTowerOverARun() {
        List<DashboardSummary.DayPoint> week = days(
                at(TODAY.minusDays(2), 18, "STRENGTH", 3600, null),
                at(TODAY, 18, "RUNNING", 1500, 5000.0));

        assertThat(week.get(4).heightClass()).isEqualTo("line-100");
        assertThat(week.get(6).heightClass())
                .as("the run cost what the gym hour cost, so it is drawn that tall")
                .isEqualTo("line-100");
    }

    /**
     * The weighting is a correction, not a levelling: two hours in a gym is still a bigger day than
     * twenty minutes of it, and a long run is still a bigger day than a short one.
     */
    @Test
    @DisplayName("within one discipline the longer day is still the taller one")
    void lengthStillCounts() {
        List<DashboardSummary.DayPoint> week = days(
                at(TODAY.minusDays(2), 18, "STRENGTH", 7200, null),
                at(TODAY, 18, "STRENGTH", 1800, null));

        assertThat(week.get(4).heightClass()).isEqualTo("line-100");
        assertThat(week.get(6).heightClass()).isEqualTo("line-25");
    }

    /**
     * The bar changed; the figure did not. Anything reading the day's length - the coach among them -
     * still gets the wall clock, because an hour in a gym is an hour however much it cost.
     */
    @Test
    @DisplayName("the day still reports the minutes it really lasted")
    void minutesAreStillTheWallClock() {
        List<DashboardSummary.DayPoint> week = days(at(TODAY, 18, "STRENGTH", 3600, null));

        assertThat(week.get(6).minutes()).isEqualTo(60);
    }

    @Test
    @DisplayName("anything older than the week on screen is left out of it")
    void ignoresWhatIsOutsideTheWindow() {
        List<DashboardSummary.DayPoint> week = days(
                at(TODAY.minusDays(9), 18, "RUNNING", 3600, 12000.0),
                at(TODAY, 18, "RUNNING", 1800, 6000.0));

        assertThat(week).allSatisfy(day ->
                assertThat(day.day()).isAfterOrEqualTo(TODAY.minusDays(6)));
        assertThat(week.get(6).heightClass())
                .as("and does not set the scale either: today is the busiest day there is")
                .isEqualTo("line-100");
    }
}
