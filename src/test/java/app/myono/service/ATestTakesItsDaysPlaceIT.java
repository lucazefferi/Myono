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
 * Luca, 13/11: <i>«Un test spostato nel giorno in cui c'è già una seduta della stessa disciplina deve sostituirla e eliminare
 * quella seduta se non viene automaticamente spostata. Tutto deve essere anche fattibile in chat»</i>. Sul database vero, per le
 * due strade: la data «Test» corretta (il foglio e la chat passano tutte e due da {@code change}) porta con sé la sua seduta e
 * toglie la corsa del giorno nuovo; la seduta del test trascinata nell'agenda porta il test, e lo stesso. La palestra di quel
 * giorno, un'altra disciplina, resta.
 */
@SpringBootTest
@RequiresDocker
class ATestTakesItsDaysPlaceIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlannedSessionService planned;
    @Autowired private AthleteEventService events;
    @Autowired private PlannedSessionRepository sessions;
    @Autowired private AthleteEventRepository marked;

    private UUID session(UUID athlete, SportType sport, LocalDate day, String note) {
        PlannedSession session = new PlannedSession(athlete);
        session.describe(sport, day, null, sport == SportType.RUNNING ? new java.math.BigDecimal("7") : null,
                sport == SportType.RUNNING ? null : (short) 45, null, note);
        return sessions.save(session).getId();
    }

    private UUID runTest(UUID athlete, LocalDate day) {
        return marked.save(new AthleteEvent(athlete, day, EventKind.TEST, "Test dei 5 km", null, SportType.RUNNING)).getId();
    }

    private LocalDate dayOf(UUID session) {
        return jdbc.query("SELECT planned_on FROM planned_sessions WHERE id = ?",
                rows -> rows.next() ? rows.getObject(1, LocalDate.class) : null, session);
    }

    @Test
    @DisplayName("la data del test spostata: la sua seduta va con lui, la corsa del giorno nuovo se ne va, la palestra resta")
    void theDateMoves() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "test-takes-day");
        LocalDate friday = LocalDate.now().plusDays(9);
        LocalDate saturday = friday.plusDays(1);
        UUID own = session(athlete, SportType.RUNNING, friday, "Test dei 5 km");
        UUID longRun = session(athlete, SportType.RUNNING, saturday, "Lungo 7 km");
        UUID gym = session(athlete, SportType.STRENGTH, saturday, "Busto");
        UUID test = runTest(athlete, friday);

        assertThat(events.wouldReplace(athlete, SportType.RUNNING, friday, saturday))
                .as("la domanda della chat dice prima quale seduta se ne va").extracting(PlannedSession::getId)
                .containsExactly(longRun);
        assertThat(events.change(athlete, test, saturday, EventKind.TEST, "Test dei 5 km", null, SportType.RUNNING, null,
                null)).isEqualTo(AthleteEventService.Change.CHANGED);

        assertThat(dayOf(own)).as("la seduta del test va con lui").isEqualTo(saturday);
        assertThat(dayOf(longRun)).as("la corsa del giorno nuovo se ne va").isNull();
        assertThat(dayOf(gym)).as("un'altra disciplina resta").isEqualTo(saturday);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("la seduta del test trascinata sul giorno di un'altra corsa: il test la segue e la corsa se ne va")
    void theSessionIsDragged() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "test-dragged");
        LocalDate from = LocalDate.now().plusDays(12);
        LocalDate to = from.plusDays(1);
        UUID own = session(athlete, SportType.RUNNING, from, "Test dei 5 km");
        UUID longRun = session(athlete, SportType.RUNNING, to, "Lungo 7 km");
        runTest(athlete, from);

        var done = planned.moveAll(athlete, Map.of(own, to));
        events.testsFollow(athlete, done.moves(), done.movedIds());

        assertThat(dayOf(own)).isEqualTo(to);
        assertThat(dayOf(longRun)).as("il test ha preso il posto della corsa").isNull();
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /**
     * Dalla revisione del 13/11: una corsa trascinata sul giorno del test nello stesso gesto resta, anche quando il suo giorno di
     * prima ha ancora un'altra corsa (non porta un test, e non era fra le mosse che portano un test).
     */
    @Test
    @DisplayName("una corsa spostata nello stesso gesto sul giorno del test resta")
    void aRunMovedTogetherStays() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "test-together");
        LocalDate tuesday = LocalDate.now().plusDays(15);
        LocalDate wednesday = tuesday.plusDays(1);
        LocalDate thursday = tuesday.plusDays(2);
        UUID own = session(athlete, SportType.RUNNING, tuesday, "Test dei 5 km");
        UUID wednesdayRun = session(athlete, SportType.RUNNING, wednesday, "Facile");
        session(athlete, SportType.RUNNING, wednesday, "Ripetute");
        runTest(athlete, tuesday);

        var done = planned.moveAll(athlete, Map.of(own, thursday, wednesdayRun, thursday));
        events.testsFollow(athlete, done.moves(), done.movedIds());

        assertThat(dayOf(wednesdayRun)).as("spostata nello stesso gesto").isEqualTo(thursday);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("un test senza disciplina non toglie niente, e un test non toglie mai la seduta di una gara")
    void noSportAndRacesAreLeftAlone() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "test-no-sport");
        LocalDate from = LocalDate.now().plusDays(20);
        LocalDate to = from.plusDays(1);
        UUID gym = session(athlete, SportType.STRENGTH, to, "Busto");
        UUID open = marked.save(new AthleteEvent(athlete, from, EventKind.TEST, "Test Cooper", null, null)).getId();
        events.change(athlete, open, to, EventKind.TEST, "Test Cooper", null, null, null, null);
        assertThat(dayOf(gym)).as("un test senza disciplina").isEqualTo(to);

        PlannedSession race = new PlannedSession(athlete);
        race.describe(SportType.RUNNING, to.plusDays(3), null, new java.math.BigDecimal("21"), null, null, "Mezza");
        race.classify(app.myono.model.SessionKind.RACE);
        UUID raceId = sessions.save(race).getId();
        UUID test = runTest(athlete, to.plusDays(2));
        events.change(athlete, test, to.plusDays(3), EventKind.TEST, "Test dei 5 km", null, SportType.RUNNING, null, null);
        assertThat(dayOf(raceId)).as("la seduta di gara resta").isEqualTo(to.plusDays(3));
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }
}
