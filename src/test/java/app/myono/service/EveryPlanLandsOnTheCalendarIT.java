package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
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
import app.myono.model.RaceGoal;
import app.myono.model.SportType;

/**
 * Ogni piano scrive tutte le sue settimane nel calendario appena nasce, su PostgreSQL.
 *
 * <p><b>Chiesto cosi'</b> (Luca, 03/10): <i>«quando approvo un piano non mi deve chiedere di proporre una
 * settimana, di programmare una settimana, ma deve gia' creare tutte le settimane [...] e metterli nel
 * calendario»</i>. Sul database vero perche' le righe sono quelle che la home, il calendario e il coach leggono:
 * il legame al piano ({@code macro_cycle_id}), il tipo di seduta e la nota dentro i loro vincoli, e un giorno
 * che ha le sedute di un piano solo.
 */
@SpringBootTest
@RequiresDocker
class EveryPlanLandsOnTheCalendarIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlanBookService book;

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Europe/Rome"));

    private static PlanBookService.Request plan(PlanPurpose purpose, SportType sport, int weeks, int perWeek) {
        return new PlanBookService.Request(EnumSet.of(purpose), null, sport, null, weeks, null, null, null, null,
                null, (short) perWeek, null, null, false, Set.of(), PlanBookService.Choice.ASK);
    }

    private List<LocalDate> daysOf(UUID planId) {
        return jdbc.queryForList("SELECT planned_on FROM planned_sessions WHERE macro_cycle_id = ? ORDER BY planned_on",
                LocalDate.class, planId);
    }

    @Test
    @DisplayName("un piano per migliorare scrive tutte le settimane, con la spiegazione di ogni seduta")
    void anImprovingPlanWritesEveryWeek() {
        UUID athlete = ItUsers.premium(jdbc, "plan-writes");

        var outcome = book.create(athlete, plan(PlanPurpose.IMPROVE_SPORT, SportType.SWIMMING, 8, 3));

        assertThat(outcome.created()).isTrue();
        assertThat(outcome.written()).as("tre sedute per otto settimane, meno i giorni gia' passati di questa")
                .isBetween(18, 24);
        assertThat(daysOf(outcome.planId())).hasSize(outcome.written())
                .allSatisfy(day -> assertThat(day).isAfterOrEqualTo(TODAY));
        assertThat(jdbc.queryForList("SELECT note FROM planned_sessions WHERE macro_cycle_id = ?", String.class,
                outcome.planId()))
                .allSatisfy(note -> assertThat(note).contains(" · ").hasSizeLessThanOrEqualTo(300));
        assertThat(jdbc.queryForList("SELECT DISTINCT sport_type FROM planned_sessions WHERE macro_cycle_id = ?",
                String.class, outcome.planId())).contains("SWIMMING");
        assertThat(book.week(athlete, outcome.planId(), null, Locale.ITALIAN)).isPresent();
    }

    @Test
    @DisplayName("un secondo piano non scrive sui giorni del primo")
    void aSecondPlanLeavesTheFirstItsDays() {
        UUID athlete = ItUsers.premium(jdbc, "plan-two");
        var first = book.create(athlete, plan(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, 6, 4));
        var second = book.create(athlete, plan(PlanPurpose.ACTIVITY_RETURN, SportType.STRENGTH, 6, 4));

        assertThat(second.created()).isTrue();
        assertThat(daysOf(second.planId())).isNotEmpty().doesNotContainAnyElementsOf(daysOf(first.planId()));
    }

    @Test
    @DisplayName("un blocco verso una maratona si scrive da solo, e «Sostituisci» toglie le sedute di quello prima")
    void aRaceBlockWritesItselfAndReplacingClearsTheOld() {
        UUID athlete = ItUsers.premium(jdbc, "plan-block");
        var marathon = book.create(athlete, new PlanBookService.Request(EnumSet.of(PlanPurpose.RACE), null, null,
                null, null, null, null, "Roma", TODAY.plusWeeks(16), RaceGoal.MARATHON, (short) 5, null, null, false,
                Set.of(), PlanBookService.Choice.ASK));
        assertThat(marathon.written()).as("il blocco non aspetta «Metti in calendario»").isGreaterThan(40);

        var half = book.create(athlete, new PlanBookService.Request(EnumSet.of(PlanPurpose.RACE), null, null,
                null, null, null, null, "Firenze", TODAY.plusWeeks(10), RaceGoal.HALF_MARATHON, (short) 4, null, null,
                false, Set.of(), PlanBookService.Choice.REPLACE));

        assertThat(half.created()).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? "
                + "AND planned_on >= ? AND status <> 'DONE'", Integer.class, marathon.planId(), TODAY))
                .as("le sedute ancora da fare della maratona escono dal calendario").isZero();
        assertThat(daysOf(half.planId())).isNotEmpty();
    }

    /** Luca, 11/10: «piani di allenamento eliminati rimangono memorizzati nel calendario». */
    @Test
    @DisplayName("chiudere un piano toglie le sue sedute da fare da oggi, e tiene il piano e le fatte")
    void closingForgetsWhatIsAhead() {
        UUID athlete = ItUsers.premium(jdbc, "plan-close");
        var first = book.create(athlete, plan(PlanPurpose.IMPROVE_SPORT, SportType.WALKING, 4, 3));
        assertThat(daysOf(first.planId())).isNotEmpty();
        jdbc.update("UPDATE planned_sessions SET status = 'DONE' WHERE id = (SELECT id FROM planned_sessions "
                + "WHERE macro_cycle_id = ? ORDER BY planned_on LIMIT 1)", first.planId());

        assertThat(book.close(athlete, first.planId())).isTrue();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? "
                + "AND planned_on >= ? AND status <> 'DONE'", Integer.class, first.planId(), TODAY))
                .as("le sedute ancora da fare escono dal calendario").isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? "
                + "AND status = 'DONE'", Integer.class, first.planId())).as("la fatta resta").isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM macro_cycles WHERE id = ?", String.class, first.planId()))
                .as("chiuso, non eliminato").isEqualTo("ABANDONED");
    }
}
