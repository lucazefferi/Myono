package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.DisciplineMix;
import app.myono.dto.PlanReview;
import app.myono.dto.PlanReview.Slot;
import app.myono.dto.PlanWishes;
import app.myono.dto.PlanWishes.HardRun;
import app.myono.model.BesideChoice;
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;

/**
 * What the coach changed in a plan stays on it (28/12, V307), on PostgreSQL: the weeks are written again at every skipped
 * session, test or choice, and without the column the first rewriting went back to Java's days.
 */
@SpringBootTest
@RequiresDocker
class TheCoachsWeekStaysOnThePlanIT extends DatabaseIntegrationTestBase {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Europe/Rome"));
    /** From the second Monday: the first week starts today, with the days that are left. */
    private static final LocalDate FROM = TODAY.with(TemporalAdjusters.next(DayOfWeek.MONDAY));

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlanBookService book;

    private static PlanBookService.Request request(PlanReview review) {
        return new PlanBookService.Request(EnumSet.of(PlanPurpose.IMPROVE_SPORT), null, SportType.RUNNING, null, 6, null, null,
                null, null, null, (short) 4, new BigDecimal("25"), null, false, Set.of(), PlanBookService.Choice.ASK,
                DisciplineMix.read("RUNNING:2,STRENGTH:2"), PlanBookService.Gym.NONE, PlanWishes.NONE, false, false)
                .withReview(review);
    }

    private List<String> weeks(UUID plan) {
        return jdbc.queryForList("SELECT planned_on || ' ' || sport_type || ' ' || coalesce(note, '') FROM planned_sessions"
                + " WHERE macro_cycle_id = ? AND planned_on >= ? ORDER BY planned_on, sport_type", String.class, plan, FROM);
    }

    /** The days of a sport in the coach's weeks: every other one, since the days turn in between (01/01). */
    private List<Integer> weekdays(UUID plan, SportType sport) {
        return jdbc.queryForList("SELECT DISTINCT extract(isodow FROM planned_on)::int AS day FROM planned_sessions"
                + " WHERE macro_cycle_id = ? AND planned_on >= ? AND (planned_on - ?) / 7 % 2 = 0 AND sport_type = ? ORDER BY day",
                Integer.class, plan, FROM, FROM, sport.name());
    }

    @Test
    @DisplayName("i giorni e il giro del coach restano sul piano, anche quando le settimane si riscrivono")
    void theWeeksGoBackToTheCoachsDays() {
        PlanReview coachs = new PlanReview(Map.of(DayOfWeek.TUESDAY, Slot.read("running-hard"),
                DayOfWeek.WEDNESDAY, Slot.read("strength-legs"), DayOfWeek.FRIDAY, Slot.read("strength-upper"),
                DayOfWeek.SUNDAY, Slot.read("running-long")), List.of(HardRun.HILLS));

        UUID javas = book.create(ItUsers.pro(jdbc, "plan-of-java"), request(PlanReview.NONE)).planId();
        UUID athlete = ItUsers.pro(jdbc, "plan-of-the-coach");
        UUID plan = book.create(athlete, request(coachs)).planId();

        assertThat(jdbc.queryForObject("SELECT coach_review FROM macro_cycles WHERE id = ?", String.class, javas))
                .as("un piano che andava bene non tiene niente").isNull();
        assertThat(PlanReview.read(jdbc.queryForObject("SELECT coach_review FROM macro_cycles WHERE id = ?", String.class,
                plan))).isEqualTo(coachs);
        List<String> written = weeks(plan);
        assertThat(weekdays(plan, SportType.RUNNING)).as("le corse nei giorni del coach").containsExactly(2, 7);
        assertThat(weekdays(plan, SportType.STRENGTH)).as("e le palestre").containsExactly(3, 5);
        assertThat(weeks(javas)).as("Java aveva scelto altro").isNotEqualTo(written);

        assertThat(book.beside(athlete, plan, BesideChoice.ON)).isPresent();

        assertThat(weeks(plan)).as("riscritte, le stesse settimane").isEqualTo(written);
    }
}
