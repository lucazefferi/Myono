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
 * accanto; con la scelta entra in quei giorni, una dura accanto a una palestra solo dove non c'è un altro modo e la proposta
 * lo dice («le chiede all'atleta»), e mai con «Non metterle»; la scelta resta sul piano, una riscrittura la tiene, e
 * riscrivere la palestra non le toglie i giorni che la corsa ha preso accanto. E un blocco verso una maratona fa lo stesso.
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
    @Autowired private AthleteClock clock;

    private static PlanBookService.Request plan(SportType sport) {
        return new PlanBookService.Request(EnumSet.of(PlanPurpose.IMPROVE_SPORT), null, sport, null, 6, null, null, null,
                null, null, (short) 3, null, null, false, OFF, PlanBookService.Choice.ASK);
    }

    private Set<LocalDate> daysOf(UUID planId) {
        return jdbc.queryForList("SELECT planned_on FROM planned_sessions WHERE macro_cycle_id = ? AND status = 'PLANNED'",
                java.sql.Date.class, planId).stream().map(java.sql.Date::toLocalDate).collect(Collectors.toSet());
    }

    /** I giorni del piano con una seduta dura, come le legge il motore. */
    private Set<LocalDate> hardDaysOf(UUID planId) {
        return jdbc.query("SELECT planned_on, sport_type, session_kind FROM planned_sessions WHERE macro_cycle_id = ?",
                (row, n) -> {
                    String kind = row.getString("session_kind");
                    boolean hard = kind != null && MixedWeeks.workoutOf(SportType.valueOf(row.getString("sport_type")),
                            SessionKind.valueOf(kind)).hard();
                    return hard ? row.getDate("planned_on").toLocalDate() : null;
                }, planId).stream().filter(java.util.Objects::nonNull).collect(Collectors.toSet());
    }

    @Test
    @DisplayName("senza la scelta la corsa salta i giorni della palestra; con la scelta li prende, le dure insieme dette, e la scelta resta")
    void theRunSitsBesideTheGym() {
        UUID athlete = ItUsers.insert(jdbc, "piano-accanto");
        var gym = book.create(athlete, plan(SportType.STRENGTH));
        assertThat(gym.created()).isTrue();
        Set<LocalDate> gymDays = daysOf(gym.planId());
        assertThat(gymDays).isNotEmpty();
        allHeavy(gym.planId());

        PlanProposals.Proposal skipped = proposals.propose(athlete, plan(SportType.RUNNING), null, Locale.ITALIAN);
        assertThat(skipped.written()).as("come fino ad allora: i giorni sono della palestra").isZero();
        assertThat(skipped.offersBeside()).as("e la proposta offre «Mettile lo stesso»").isTrue();

        PlanBookService.Request beside = plan(SportType.RUNNING).beside(app.myono.model.BesideChoice.ON);
        PlanProposals.Proposal proposed = proposals.propose(athlete, beside, null, Locale.ITALIAN);
        assertThat(proposed.written()).as("con la scelta le corse entrano").isPositive();
        assertThat(proposed.beside().sessions()).as("e la proposta dice che stanno accanto").isEqualTo(proposed.written());
        assertThat(proposed.beside().hardTogether()).as("tre palestre pesanti nei soli tre giorni: le dure insieme, dette")
                .isNotEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM macro_cycles WHERE user_id = ?", Integer.class, athlete))
                .as("la proposta non scrive niente").isEqualTo(1);

        PlanProposals.Proposal withoutHard = proposals.propose(athlete,
                plan(SportType.RUNNING).beside(app.myono.model.BesideChoice.WITHOUT_HARD), null, Locale.ITALIAN);
        assertThat(withoutHard.beside().hardTogether()).as("«Non metterle»: nessuna dura insieme").isEmpty();
        assertThat(withoutHard.beside().hardSkipped()).as("saltano, e i loro giorni si dicono").isNotEmpty();
        assertThat(withoutHard.written()).as("e il piano ne scrive di meno").isLessThan(proposed.written());

        var run = book.create(athlete, beside);
        assertThat(run.created()).isTrue();
        assertThat(jdbc.queryForObject("SELECT beside_others AND hard_beside_ok FROM macro_cycles WHERE id = ?",
                Boolean.class, run.planId())).as("la scelta sta sul piano").isTrue();
        Set<LocalDate> runDays = daysOf(run.planId());
        assertThat(runDays).isNotEmpty().allSatisfy(day -> assertThat(gymDays).contains(day));
        assertThat(PlanProposals.days(List.copyOf(hardDaysOf(run.planId())), Locale.ITALIAN))
                .as("una corsa dura accanto a una palestra pesante solo nei giorni detti")
                .isEqualTo(run.alongside() == null ? List.of()
                        : PlanProposals.days(run.alongside().hardTogether(), Locale.ITALIAN));

        // «Il sì vale per sempre, ma si dice» (30/11): la pagina del piano li rilegge dalle righe a ogni visita, e sono
        // quelli che il motore ha detto scrivendo.
        LocalDate today = clock.today(athlete);
        assertThat(calendar.hardTogetherFrom(athlete, run.planId(), today)).as("letti dalle righe, gli stessi giorni")
                .isNotEmpty().isEqualTo(run.alongside().hardTogether());
        assertThat(calendar.hardTogetherFrom(athlete, gym.planId(), today)).as("un piano che non le ha approvate: niente")
                .isEmpty();
        // Una seduta spostata lì dall'atleta no: l'ha messa lui, e «non c'era un altro modo» sarebbe falso (revisione).
        LocalDate first = run.alongside().hardTogether().get(0);
        jdbc.update("UPDATE planned_sessions SET moved_by_hand = true WHERE macro_cycle_id = ? AND planned_on = ?",
                run.planId(), first);
        assertThat(calendar.hardTogetherFrom(athlete, run.planId(), today)).doesNotContain(first);
        jdbc.update("UPDATE planned_sessions SET moved_by_hand = false WHERE macro_cycle_id = ? AND planned_on = ?",
                run.planId(), first);

        calendar.write(athlete, run.planId(), Locale.ITALIAN);
        assertThat(daysOf(run.planId())).as("una riscrittura tiene la scelta").isEqualTo(runDays);
        calendar.write(athlete, gym.planId(), Locale.ITALIAN);
        // The run's tests, by their plan: written again, the gym moves its own test away from the run's (29/12, a Tuesday).
        Set<LocalDate> tests = testDaysOfPlan(run.planId());
        assertThat(daysOf(gym.planId()))
                .as("e riscrivere la palestra non le toglie i giorni che la corsa ha preso accanto: solo quelli dei suoi test, "
                        + "che valgono come la seduta del loro giorno (05/11)")
                .isEqualTo(gymDays.stream().filter(day -> !tests.contains(day)).collect(Collectors.toSet()));

        // L'interruttore, anche sulla palestra, e poi spento sulla corsa (revisione del 30/11): la corsa lascia i giorni in
        // cui si era messa accanto, perché la palestra, accanto anche lei, è nata prima.
        assertThat(book.beside(athlete, gym.planId(), app.myono.model.BesideChoice.WITHOUT_HARD)).isPresent();
        assertThat(book.beside(athlete, run.planId(), app.myono.model.BesideChoice.OFF)).isPresent();
        assertThat(daysOf(run.planId())).as("spento, il piano non resta nei giorni dell'altro").isNotEmpty()
                .doesNotContainAnyElementsOf(daysOf(gym.planId()));
    }

    /**
     * Tutte le palestre del piano pesanti (V265): il generatore ne scrive anche di leggere, che dal 30/11 si leggono leggere,
     * e la prova vuole i soli tre giorni tutti con una dura d'altri.
     */
    private void allHeavy(UUID planId) {
        jdbc.update("UPDATE planned_sessions SET hard = true WHERE macro_cycle_id = ?", planId);
    }

    private Set<LocalDate> testDaysOfPlan(UUID planId) {
        return jdbc.queryForList("SELECT e.event_on FROM athlete_events e JOIN plan_events l ON l.event_id = e.id "
                + "WHERE l.cycle_id = ? AND e.kind = 'TEST'", java.sql.Date.class, planId).stream()
                .map(java.sql.Date::toLocalDate).collect(Collectors.toSet());
    }

    private Set<LocalDate> testDaysOf(UUID athlete) {
        return jdbc.queryForList("SELECT event_on FROM athlete_events WHERE user_id = ? AND kind = 'TEST'",
                java.sql.Date.class, athlete).stream().map(java.sql.Date::toLocalDate).collect(Collectors.toSet());
    }

    @Test
    @DisplayName("un blocco verso una maratona accanto alla palestra: le leggere nei suoi giorni, le dure altrove, e una corsa scritta a mano resta sola")
    void aRaceBlockSitsBesideTheGym() {
        UUID athlete = ItUsers.pro(jdbc, "blocco-accanto");
        var gym = book.create(athlete, plan(SportType.STRENGTH));
        Set<LocalDate> gymDays = daysOf(gym.planId());
        Set<LocalDate> gymTests = testDaysOf(athlete);
        allHeavy(gym.planId());
        LocalDate today = clock.today(athlete);
        PlanBookService.Request marathon = new PlanBookService.Request(EnumSet.of(PlanPurpose.RACE), null, null, null,
                null, null, null, "Roma", today.plusWeeks(16), app.myono.model.RaceGoal.MARATHON, (short) 5, null, null,
                false, Set.of(), PlanBookService.Choice.ASK);

        // Una corsa scritta a mano il giovedì della seconda settimana: è una seduta dello sport del blocco, e il suo giorno
        // resta chiuso anche accanto (revisione del 30/11: sarebbero due corse nello stesso giorno).
        LocalDate ownRun = today.plusWeeks(1).with(DayOfWeek.THURSDAY);
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'RUNNING', ?)",
                UUID.randomUUID(), athlete, ownRun);

        PlanProposals.Proposal skipped = proposals.propose(athlete, marathon, null, Locale.ITALIAN);
        assertThat(skipped.offersBeside()).as("un blocco verso una gara ha la scelta anche lui").isTrue();

        PlanProposals.Proposal without = proposals.propose(athlete,
                marathon.beside(app.myono.model.BesideChoice.WITHOUT_HARD), null, Locale.ITALIAN);
        assertThat(without.written()).as("accanto, il blocco scrive di più").isGreaterThan(skipped.written());
        assertThat(without.beside().sessions()).as("e mette delle sedute nei giorni della palestra").isPositive();
        assertThat(without.beside().hardTogether()).as("con «Non metterle» nessuna dura insieme").isEmpty();

        var block = book.create(athlete, marathon.beside(app.myono.model.BesideChoice.WITHOUT_HARD));
        assertThat(block.created()).isTrue();
        // Il blocco segna dure le ripetute e il lungo, e lascia senza segno la palestra: per le gambe pesa (revisione).
        assertThat(jdbc.queryForList("SELECT DISTINCT hard FROM planned_sessions WHERE macro_cycle_id = ? "
                + "AND session_kind = 'STRENGTH'", Boolean.class, block.planId())).containsOnlyNulls();
        assertThat(jdbc.queryForList("SELECT DISTINCT hard FROM planned_sessions WHERE macro_cycle_id = ? "
                + "AND session_kind IN ('QUALITY', 'LONG_RUN')", Boolean.class, block.planId())).containsExactly(true);
        assertThat(daysOf(block.planId())).as("niente del blocco nel giorno della corsa scritta a mano").doesNotContain(ownRun);
        assertThat(jdbc.queryForList("SELECT planned_on FROM planned_sessions WHERE macro_cycle_id = ? AND session_kind IN "
                + "('QUALITY', 'LONG_RUN', 'COMPROMISED')", java.sql.Date.class, block.planId()).stream()
                .map(java.sql.Date::toLocalDate).toList())
                .as("nessuna dura del blocco nel giorno di una palestra pesante")
                .noneMatch(gymDays::contains);
        calendar.write(athlete, gym.planId(), Locale.ITALIAN);
        Set<LocalDate> tests = testDaysOf(athlete);
        tests.removeAll(gymTests);
        assertThat(daysOf(gym.planId())).as("e la palestra riscritta tiene i suoi giorni, meno quelli dei test del blocco")
                .isEqualTo(gymDays.stream().filter(day -> !tests.contains(day)).collect(Collectors.toSet()));
    }
}
