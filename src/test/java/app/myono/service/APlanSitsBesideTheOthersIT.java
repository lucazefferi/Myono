package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.PlanPurpose;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

/**
 * «Mettile lo stesso» su PostgreSQL (30/11, V264): un piano di palestra il lunedì, il mercoledì e il venerdì, e un piano di
 * corsa negli stessi tre giorni. Senza la scelta la corsa non entra, come fino ad allora, e la proposta offre di metterla
 * accanto; con la scelta entra in quei giorni, mai dura accanto a una palestra, la scelta resta sul piano e una riscrittura
 * la tiene.
 */
@SpringBootTest
@RequiresDocker
class APlanSitsBesideTheOthersIT extends DatabaseIntegrationTestBase {

    private static final Set<DayOfWeek> OFF = EnumSet.of(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY,
            DayOfWeek.SUNDAY);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlanBookService book;
    @Autowired private PlanProposals proposals;
    @Autowired private PlanCalendar calendar;

    private static PlanBookService.Request plan(SportType sport) {
        return new PlanBookService.Request(EnumSet.of(PlanPurpose.IMPROVE_SPORT), null, sport, null, 6, null, null, null,
                null, null, (short) 3, null, null, false, OFF, PlanBookService.Choice.ASK);
    }

    private Set<LocalDate> daysOf(UUID planId) {
        return jdbc.queryForList("SELECT planned_on FROM planned_sessions WHERE macro_cycle_id = ? AND status = 'PLANNED'",
                java.sql.Date.class, planId).stream().map(java.sql.Date::toLocalDate).collect(Collectors.toSet());
    }

    @Test
    @DisplayName("senza la scelta la corsa salta i giorni della palestra; con la scelta li prende, mai dura, e la scelta resta")
    void theRunSitsBesideTheGym() {
        UUID athlete = ItUsers.insert(jdbc, "piano-accanto");
        var gym = book.create(athlete, plan(SportType.STRENGTH));
        assertThat(gym.created()).isTrue();
        Set<LocalDate> gymDays = daysOf(gym.planId());
        assertThat(gymDays).isNotEmpty();

        PlanProposals.Proposal skipped = proposals.propose(athlete, plan(SportType.RUNNING), Locale.ITALIAN);
        assertThat(skipped.written()).as("come fino ad allora: i giorni sono della palestra").isZero();
        assertThat(skipped.offersBeside()).as("e la proposta offre «Mettile lo stesso»").isTrue();

        PlanBookService.Request beside = plan(SportType.RUNNING).besideOthers(true);
        PlanProposals.Proposal proposed = proposals.propose(athlete, beside, Locale.ITALIAN);
        assertThat(proposed.written()).as("con la scelta le corse entrano").isPositive();
        assertThat(proposed.saysBeside()).as("e la proposta dice che stanno accanto, con «Saltale»").isTrue();
        assertThat(proposed.beside().sessions()).isEqualTo(proposed.written());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM macro_cycles WHERE user_id = ?", Integer.class, athlete))
                .as("la proposta non scrive niente").isEqualTo(1);

        var run = book.create(athlete, beside);
        assertThat(run.created()).isTrue();
        assertThat(jdbc.queryForObject("SELECT beside_others FROM macro_cycles WHERE id = ?", Boolean.class, run.planId()))
                .as("la scelta sta sul piano").isTrue();
        Set<LocalDate> runDays = daysOf(run.planId());
        assertThat(runDays).isNotEmpty().allSatisfy(day -> assertThat(gymDays).contains(day));
        List<String> kinds = jdbc.queryForList("SELECT session_kind FROM planned_sessions WHERE macro_cycle_id = ?",
                String.class, run.planId());
        assertThat(kinds).as("mai una corsa dura accanto a una palestra pesante")
                .noneMatch(kind -> kind != null && MixedWeeks.workoutOf(SportType.RUNNING, SessionKind.valueOf(kind)).hard());

        calendar.write(athlete, run.planId(), Locale.ITALIAN);
        assertThat(daysOf(run.planId())).as("una riscrittura tiene la scelta").isEqualTo(runDays);
        assertThat(daysOf(gym.planId())).as("il piano di palestra non si tocca").isEqualTo(gymDays);
    }
}
