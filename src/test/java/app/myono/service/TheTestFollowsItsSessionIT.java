package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.AthleteEventRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * Il test segue la sua seduta, sul database vero (06/11, Davide: <i>«va solo lo spostamento delle icone degli allenamenti che
 * doppiano i test e non quello dei test»</i>): la corsa del giorno di un test di corsa, spostata dall'agenda, porta con sé la
 * data «Test»; con un'altra corsa che resta nel giorno di partenza, il test resta lì, con lei; un test di un'altra disciplina
 * non si muove.
 */
@SpringBootTest
@RequiresDocker
class TheTestFollowsItsSessionIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlannedSessionService planned;
    @Autowired private AthleteEventService events;
    @Autowired private PlannedSessionRepository sessions;
    @Autowired private AthleteEventRepository marked;
    @Autowired private WeekRearrangementService rearrangement;

    private UUID run(UUID athlete, LocalDate day) {
        PlannedSession session = new PlannedSession(athlete);
        session.describe(SportType.RUNNING, day, null, new java.math.BigDecimal("5"), null, null, "Test dei 5 km");
        return sessions.save(session).getId();
    }

    private UUID test(UUID athlete, LocalDate day, SportType sport) {
        return marked.save(new AthleteEvent(athlete, day, EventKind.TEST, "Test", null, sport)).getId();
    }

    private LocalDate dayOf(UUID event) {
        return jdbc.queryForObject("SELECT event_on FROM athlete_events WHERE id = ?", LocalDate.class, event);
    }

    @Test
    @DisplayName("la corsa del test spostata porta il test; con un'altra corsa il test resta; il test di palestra non si muove")
    void theTestFollows() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "test-follows");
        LocalDate from = LocalDate.now().plusDays(9);
        LocalDate to = from.plusDays(1);
        UUID session = run(athlete, from);
        UUID runTest = test(athlete, from, SportType.RUNNING);
        UUID gymTest = test(athlete, from, SportType.STRENGTH);

        var done = planned.moveAll(athlete, Map.of(session, to));
        assertThat(events.testsFollow(athlete, done.moves(), done.movedIds())).isEqualTo(1);
        assertThat(dayOf(runTest)).isEqualTo(to);
        assertThat(dayOf(gymTest)).as("un test di un'altra disciplina").isEqualTo(from);

        LocalDate later = from.plusDays(3);
        UUID first = run(athlete, later);
        run(athlete, later);
        UUID stays = test(athlete, later, SportType.RUNNING);
        var again = planned.moveAll(athlete, Map.of(first, later.plusDays(1)));
        events.testsFollow(athlete, again.moves(), again.movedIds());
        assertThat(dayOf(stays)).as("l'altra corsa resta, e resta il test").isEqualTo(later);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /**
     * «Riorganizza la settimana» moves the test's session and the test goes with it (11/12, a tester: the session went to
     * Saturday, the strength test stayed on Friday and the home still said «Test forza, oggi»). Moving it back brings it back.
     */
    @Test
    @DisplayName("la seduta del test spostata da Riorganizza porta il test, e l'inverso lo riporta")
    void theTestFollowsARearrangement() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "test-follows-replan");
        LocalDate from = LocalDate.now().plusDays(9);
        LocalDate to = from.plusDays(1);
        UUID session = run(athlete, from);
        UUID runTest = test(athlete, from, SportType.RUNNING);

        var applied = rearrangement.apply(athlete, java.util.List.of(new WeekRearrangementService.Step("MOVE", session,
                from.toString(), null, to.toString(), null)), to.plusDays(7));
        assertThat(applied.problem()).isNull();
        assertThat(dayOf(runTest)).isEqualTo(to);

        assertThat(rearrangement.apply(athlete, applied.inverse(), to.plusDays(7)).problem()).isNull();
        assertThat(dayOf(runTest)).as("l'inverso riporta anche il test").isEqualTo(from);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /**
     * A test is a session (11/12, Luca: «Il test VALE come una seduta! Devono essere trattati allo stesso modo»): marked by
     * hand, or moved to a day without one, it has a session of its discipline on its day, and one only.
     */
    @Test
    @DisplayName("un test segnato a mano o spostato ha la sua seduta, una sola")
    void aTestAlwaysHasItsSession() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "test-has-its-session");
        LocalDate day = LocalDate.now().plusDays(9);
        UUID test = events.add(athlete, day, EventKind.TEST, "Test dei 5 km", null, SportType.RUNNING).orElseThrow();
        assertThat(runsOn(athlete, day)).as("segnato a mano").isEqualTo(1);

        LocalDate later = day.plusDays(2);
        events.change(athlete, test, later, EventKind.TEST, "Test dei 5 km", null, SportType.RUNNING, null, null);
        assertThat(runsOn(athlete, later)).as("spostato: la sua seduta va con lui").isEqualTo(1);
        assertThat(runsOn(athlete, day)).isZero();

        events.add(athlete, later, EventKind.TEST, "Test dei 5 km, ancora", null, SportType.RUNNING);
        assertThat(runsOn(athlete, later)).as("un secondo test lo stesso giorno non ne aggiunge un'altra").isEqualTo(1);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private int runsOn(UUID athlete, LocalDate day) {
        return jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE user_id = ? AND planned_on = ?"
                + " AND sport_type = 'RUNNING' AND status = 'PLANNED'", Integer.class, athlete, day);
    }
}
