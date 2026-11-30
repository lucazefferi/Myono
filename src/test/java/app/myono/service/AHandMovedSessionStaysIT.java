package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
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
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;

/**
 * Le sedute spostate a mano restano, in ogni riscrittura del piano (30/11, Luca, sulla domanda «ogni riscrittura cancella
 * anche le sedute che l'atleta ha spostato»: «Adesso, in questo ramo»). Fino ad allora `writeFrom` le cancellava tutte da
 * oggi, e il javadoc di `takeTheGymDays` diceva il contrario. La seduta resta sul giorno scelto, conta fra quelle della sua
 * settimana - il piano non ne scrive una in più - e una spostata dal coach o dalla settimana riorganizzata si riscrive come
 * prima. Su PostgreSQL: le righe sono quelle vere, e la riscrittura le cancella con una query.
 */
@SpringBootTest
@RequiresDocker
class AHandMovedSessionStaysIT extends DatabaseIntegrationTestBase {

    private static final Set<DayOfWeek> OFF = EnumSet.of(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY,
            DayOfWeek.SUNDAY);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlanBookService book;
    @Autowired private PlanCalendar calendar;
    @Autowired private AthleteClock clock;

    private static PlanBookService.Request run() {
        return new PlanBookService.Request(EnumSet.of(PlanPurpose.IMPROVE_SPORT), null, SportType.RUNNING, null, 6, null,
                null, null, null, null, (short) 3, null, null, false, OFF, PlanBookService.Choice.ASK);
    }

    /** Una seduta del piano della settimana dopo la prossima, il mercoledì: id e giorno. */
    private Map<String, Object> aWednesday(UUID planId, LocalDate today) {
        LocalDate wednesday = today.plusWeeks(2).with(DayOfWeek.WEDNESDAY);
        return jdbc.queryForMap("SELECT id, planned_on FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on = ?",
                planId, wednesday);
    }

    private int inTheWeek(UUID planId, LocalDate day) {
        LocalDate monday = day.with(DayOfWeek.MONDAY);
        return jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on BETWEEN ? AND ?",
                Integer.class, planId, monday, monday.plusDays(6));
    }

    @Test
    @DisplayName("spostata a mano dal mercoledì al martedì: dopo la riscrittura è ancora lì, e la settimana non ne ha una in più")
    void aSessionMovedByHandStays() {
        UUID athlete = ItUsers.insert(jdbc, "spostata-a-mano");
        LocalDate today = clock.today(athlete);
        var plan = book.create(athlete, run());
        assertThat(plan.created()).isTrue();
        Map<String, Object> wednesday = aWednesday(plan.planId(), today);
        UUID id = (UUID) wednesday.get("id");
        LocalDate tuesday = ((java.sql.Date) wednesday.get("planned_on")).toLocalDate().minusDays(1);
        int before = inTheWeek(plan.planId(), tuesday);
        jdbc.update("UPDATE planned_sessions SET planned_on = ?, moved = true, moved_by_hand = true, touched = true "
                + "WHERE id = ?", tuesday, id);

        calendar.write(athlete, plan.planId(), Locale.ITALIAN);

        assertThat(jdbc.queryForObject("SELECT planned_on FROM planned_sessions WHERE id = ?", java.sql.Date.class, id)
                .toLocalDate()).as("la riscrittura la lascia dove l'ha messa l'atleta").isEqualTo(tuesday);
        assertThat(inTheWeek(plan.planId(), tuesday)).as("e conta fra le sedute della sua settimana").isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on = ?",
                Integer.class, plan.planId(), tuesday)).as("una sola, quel giorno").isEqualTo(1);
    }

    /**
     * Revisione del 30/11: la seduta contava nella settimana dove stava, e spostata alla settimana dopo quella di prima la
     * riscriveva. Conta in quella da cui è partita (V265, {@code moved_from}).
     */
    @Test
    @DisplayName("spostata a mano alla settimana dopo: quella di prima non la riscrive, quella dopo la ha in più")
    void aSessionMovedToTheNextWeekCountsWhereItLeft() {
        UUID athlete = ItUsers.insert(jdbc, "spostata-di-settimana");
        LocalDate today = clock.today(athlete);
        var plan = book.create(athlete, run());
        Map<String, Object> wednesday = aWednesday(plan.planId(), today);
        UUID id = (UUID) wednesday.get("id");
        LocalDate from = ((java.sql.Date) wednesday.get("planned_on")).toLocalDate();
        LocalDate nextTuesday = from.plusDays(6);
        int left = inTheWeek(plan.planId(), from);
        int reached = inTheWeek(plan.planId(), nextTuesday);
        jdbc.update("UPDATE planned_sessions SET planned_on = ?, moved = true, moved_by_hand = true, touched = true, "
                + "moved_from = ? WHERE id = ?", nextTuesday, from, id);

        calendar.write(athlete, plan.planId(), Locale.ITALIAN);

        assertThat(inTheWeek(plan.planId(), from)).as("la settimana di partenza non la riscrive").isEqualTo(left - 1);
        assertThat(inTheWeek(plan.planId(), nextTuesday)).as("quella dopo la ha in più, come l'ha voluta l'atleta")
                .isEqualTo(reached + 1);
    }

    @Test
    @DisplayName("una seduta spostata a mano di uno sport che il piano non ha, o oltre la sua fine, non si tiene")
    void aSessionOutsideThePlanIsNotKept() {
        UUID athlete = ItUsers.insert(jdbc, "spostata-fuori");
        LocalDate today = clock.today(athlete);
        var plan = book.create(athlete, run());
        UUID id = (UUID) aWednesday(plan.planId(), today).get("id");
        jdbc.update("UPDATE planned_sessions SET sport_type = 'SWIMMING', moved = true, moved_by_hand = true, touched = true "
                + "WHERE id = ?", id);

        calendar.write(athlete, plan.planId(), Locale.ITALIAN);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE id = ?", Integer.class, id))
                .as("un nuoto in un piano di corsa: la riscrittura lo toglie").isZero();
    }

    @Test
    @DisplayName("il test spostato a mano resta, con la sua data «Test», e il piano non ne scrive un altro")
    void aTestMovedByHandKeepsItsDate() {
        UUID athlete = ItUsers.insert(jdbc, "test-spostato");
        var plan = book.create(athlete, run());
        Map<String, Object> test = jdbc.queryForMap("SELECT e.id, e.event_on FROM athlete_events e JOIN plan_events l "
                + "ON l.event_id = e.id WHERE l.cycle_id = ? AND e.kind = 'TEST' ORDER BY e.event_on LIMIT 1", plan.planId());
        LocalDate day = ((java.sql.Date) test.get("event_on")).toLocalDate();
        UUID row = jdbc.queryForObject("SELECT id FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on = ?",
                UUID.class, plan.planId(), day);
        LocalDate moved = day.plusDays(1);
        jdbc.update("DELETE FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on = ?", plan.planId(), moved);
        jdbc.update("UPDATE planned_sessions SET planned_on = ?, moved = true, moved_by_hand = true, touched = true "
                + "WHERE id = ?", moved, row);
        jdbc.update("UPDATE athlete_events SET event_on = ? WHERE id = ?", moved, test.get("id"));
        int tests = jdbc.queryForObject("SELECT count(*) FROM athlete_events e JOIN plan_events l ON l.event_id = e.id "
                + "WHERE l.cycle_id = ? AND e.kind = 'TEST'", Integer.class, plan.planId());

        calendar.write(athlete, plan.planId(), Locale.ITALIAN);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM athlete_events WHERE id = ? AND event_on = ?", Integer.class,
                test.get("id"), moved)).as("la data «Test» resta con la sua seduta").isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM athlete_events e JOIN plan_events l ON l.event_id = e.id "
                + "WHERE l.cycle_id = ? AND e.kind = 'TEST'", Integer.class, plan.planId()))
                .as("e il piano non ne aggiunge un altro").isEqualTo(tests);
    }

    /** Revisione del 30/11: testata era solo la settimana dove stava, e in quella da cui era partito se ne scriveva un altro. */
    @Test
    @DisplayName("il test spostato a mano alla settimana dopo: nessun test in più nella settimana da cui è partito")
    void aTestMovedToTheNextWeekIsNotWrittenAgain() {
        UUID athlete = ItUsers.insert(jdbc, "test-spostato-di-settimana");
        var plan = book.create(athlete, run());
        Map<String, Object> test = jdbc.queryForMap("SELECT e.id, e.event_on FROM athlete_events e JOIN plan_events l "
                + "ON l.event_id = e.id WHERE l.cycle_id = ? AND e.kind = 'TEST' ORDER BY e.event_on LIMIT 1", plan.planId());
        LocalDate day = ((java.sql.Date) test.get("event_on")).toLocalDate();
        UUID row = jdbc.queryForObject("SELECT id FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on = ?",
                UUID.class, plan.planId(), day);
        LocalDate moved = day.plusDays(7);
        jdbc.update("DELETE FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on = ?", plan.planId(), moved);
        jdbc.update("UPDATE planned_sessions SET planned_on = ?, moved = true, moved_by_hand = true, touched = true, "
                + "moved_from = ? WHERE id = ?", moved, day, row);
        jdbc.update("UPDATE athlete_events SET event_on = ? WHERE id = ?", moved, test.get("id"));
        int tests = jdbc.queryForObject("SELECT count(*) FROM athlete_events e JOIN plan_events l ON l.event_id = e.id "
                + "WHERE l.cycle_id = ? AND e.kind = 'TEST'", Integer.class, plan.planId());

        calendar.write(athlete, plan.planId(), Locale.ITALIAN);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM athlete_events e JOIN plan_events l ON l.event_id = e.id "
                + "WHERE l.cycle_id = ? AND e.kind = 'TEST'", Integer.class, plan.planId()))
                .as("il piano non ne scrive un altro nella settimana da cui è partito").isEqualTo(tests);
    }

    @Test
    @DisplayName("spostata dal coach o dalla settimana riorganizzata: la riscrittura la rifà, come prima")
    void aSessionMovedForTheAthleteIsWrittenAgain() {
        UUID athlete = ItUsers.insert(jdbc, "spostata-dal-coach");
        LocalDate today = clock.today(athlete);
        var plan = book.create(athlete, run());
        Map<String, Object> wednesday = aWednesday(plan.planId(), today);
        UUID id = (UUID) wednesday.get("id");
        LocalDate tuesday = ((java.sql.Date) wednesday.get("planned_on")).toLocalDate().minusDays(1);
        jdbc.update("UPDATE planned_sessions SET planned_on = ?, moved = true, moved_by_hand = false, touched = true "
                + "WHERE id = ?", tuesday, id);

        calendar.write(athlete, plan.planId(), Locale.ITALIAN);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE id = ?", Integer.class, id))
                .as("la riga se ne va e si riscrive").isZero();
    }

    @Test
    @DisplayName("un blocco verso una maratona: il lungo spostato a mano resta, e quella settimana non ne ha un altro")
    void aRaceBlockKeepsItsHandMovedLongRun() {
        UUID athlete = ItUsers.pro(jdbc, "blocco-spostato");
        LocalDate today = clock.today(athlete);
        var block = book.create(athlete, new PlanBookService.Request(EnumSet.of(PlanPurpose.RACE), null, null, null, null,
                null, null, "Roma", today.plusWeeks(16), app.myono.model.RaceGoal.MARATHON, (short) 5, null, null, false,
                Set.of(), PlanBookService.Choice.ASK));
        assertThat(block.created()).isTrue();
        LocalDate from = today.plusWeeks(2).with(DayOfWeek.MONDAY);
        List<Map<String, Object>> longRuns = jdbc.queryForList("SELECT id, planned_on FROM planned_sessions "
                + "WHERE macro_cycle_id = ? AND session_kind = 'LONG_RUN' AND planned_on BETWEEN ? AND ?",
                block.planId(), from, from.plusDays(6));
        assertThat(longRuns).hasSize(1);
        UUID id = (UUID) longRuns.get(0).get("id");
        LocalDate day = ((java.sql.Date) longRuns.get(0).get("planned_on")).toLocalDate();
        LocalDate moved = day.getDayOfWeek() == DayOfWeek.SATURDAY ? day.plusDays(1) : day.minusDays(1);
        jdbc.update("DELETE FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on = ? AND id <> ?",
                block.planId(), moved, id);
        jdbc.update("UPDATE planned_sessions SET planned_on = ?, moved = true, moved_by_hand = true, touched = true "
                + "WHERE id = ?", moved, id);

        calendar.write(athlete, block.planId(), Locale.ITALIAN);

        assertThat(jdbc.queryForObject("SELECT planned_on FROM planned_sessions WHERE id = ?", java.sql.Date.class, id)
                .toLocalDate()).isEqualTo(moved);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? "
                + "AND session_kind = 'LONG_RUN' AND planned_on BETWEEN ? AND ?", Integer.class, block.planId(), from,
                from.plusDays(6))).as("un lungo solo, quello spostato").isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on = ?",
                Integer.class, block.planId(), moved)).as("e niente altro del blocco quel giorno").isEqualTo(1);
    }
}
