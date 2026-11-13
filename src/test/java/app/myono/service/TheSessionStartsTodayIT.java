package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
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
 * «Inizia» porta la seduta a oggi, sul database vero (06/11, Davide: <i>«Le attività programmate devono avere bottone per
 * avviare direttamente la scheda relativa»</i>): la corsa di dopodomani passa a oggi, spostata a mano come dall'agenda, e il
 * test della sua disciplina la segue; quella di oggi resta dov'è; quella di un altro atleta, o fatta, non si inizia.
 */
@SpringBootTest
@RequiresDocker
class TheSessionStartsTodayIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlannedSessionService planned;
    @Autowired private AthleteEventService events;
    @Autowired private PlannedSessionRepository sessions;
    @Autowired private AthleteEventRepository marked;
    @Autowired private AthleteClock clock;

    private UUID run(UUID athlete, LocalDate day) {
        PlannedSession session = new PlannedSession(athlete);
        session.describe(SportType.RUNNING, day, null, new java.math.BigDecimal("8"), null, null, "Lungo");
        return sessions.save(session).getId();
    }

    private LocalDate sessionDay(UUID session) {
        return jdbc.queryForObject("SELECT planned_on FROM planned_sessions WHERE id = ?", LocalDate.class, session);
    }

    @Test
    @DisplayName("la seduta di un altro giorno passa a oggi con il suo test; oggi resta; di un altro o fatta niente")
    void theSessionComesToToday() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "starts-today");
        UUID stranger = app.myono.ItUsers.insert(jdbc, "starts-today-other");
        // Il giorno dell'atleta, non quello del server (08/11: fra mezzanotte e l'una di Roma LocalDate.now() era ancora
        // domenica, «Inizia» rifiutava di spostare su un giorno passato, e main era rosso su un commit che non toccava niente).
        LocalDate today = clock.today(athlete);
        LocalDate later = today.plusDays(2);
        UUID ahead = run(athlete, later);
        UUID test = marked.save(new AthleteEvent(athlete, later, EventKind.TEST, "Test dei 5 km", null,
                SportType.RUNNING)).getId();

        var start = planned.bringToToday(athlete, ahead, today).orElseThrow();
        assertThat(start.planId()).isNull();
        assertThat(start.sport()).isEqualTo(SportType.RUNNING);
        assertThat(sessionDay(ahead)).isEqualTo(today);
        assertThat(jdbc.queryForObject("SELECT moved_by_hand FROM planned_sessions WHERE id = ?", Boolean.class, ahead))
                .as("spostata a mano, come dall'agenda").isTrue();
        events.testsFollow(athlete, start.moved().moves(), start.moved().movedIds());
        assertThat(jdbc.queryForObject("SELECT event_on FROM athlete_events WHERE id = ?", LocalDate.class, test))
                .as("il test segue la sua seduta").isEqualTo(today);

        assertThat(planned.bringToToday(athlete, ahead, today).orElseThrow().moved().movedNothing())
                .as("gia' oggi: niente da spostare").isTrue();
        assertThat(planned.bringToToday(stranger, ahead, today)).as("di un altro atleta").isEmpty();
        jdbc.update("UPDATE planned_sessions SET status = 'DONE' WHERE id = ?", ahead);
        assertThat(planned.bringToToday(athlete, ahead, today)).as("fatta").isEmpty();
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, stranger);
    }
}
