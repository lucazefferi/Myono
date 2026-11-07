package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.PlannedWeekCount;

/**
 * Le sedute in calendario di una settimana, sport per sport, per la casella «Questa settimana» della
 * home (01/10): quante e quante fatte, da qualunque sezione siano arrivate - una seduta del piano di
 * una gara ha {@code macro_cycle_id}, una dell'agenda no, e contano uguale. Una saltata e' fra le
 * programmate e non fra le fatte; il lunedi' e la domenica sono dentro, i giorni accanto no; e le sedute
 * di un altro atleta non entrano.
 */
@SpringBootTest
@RequiresDocker
class TheCalendarWeekIsCountedBySportIT extends DatabaseIntegrationTestBase {

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 28);

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlannedSessionRepository sessions;

    @Test
    @DisplayName("fatte su programmate per sport, piano e agenda insieme, dentro la settimana")
    void countsTheWeekBySport() {
        UUID athlete = ItUsers.insert(jdbc, "settimana-conti");
        UUID other = ItUsers.insert(jdbc, "settimana-conti-altro");
        UUID cycle = UUID.randomUUID();
        jdbc.update("INSERT INTO macro_cycles (id, user_id, goal, race_on, started_on) "
                + "VALUES (?, ?, 'HALF_MARATHON', ?, ?)", cycle, athlete, MONDAY.plusDays(6), MONDAY.minusDays(7));

        session(athlete, "RUNNING", MONDAY.plusDays(1), "DONE", cycle);     // dal piano della gara, fatta
        session(athlete, "RUNNING", MONDAY.plusDays(3), "DONE", null);      // dall'agenda, fatta
        session(athlete, "RUNNING", MONDAY.plusDays(6), "PLANNED", cycle);  // la gara, domenica
        session(athlete, "STRENGTH", MONDAY, "DONE", null);                 // lunedi', dentro
        session(athlete, "STRENGTH", MONDAY.plusDays(2), "SKIPPED", null);  // saltata: programmata, non fatta
        session(athlete, "WALKING", MONDAY.minusDays(1), "DONE", null);     // la domenica prima: fuori
        session(athlete, "WALKING", MONDAY.plusDays(7), "PLANNED", null);   // il lunedi' dopo: fuori
        session(other, "RUNNING", MONDAY.plusDays(2), "DONE", null);        // un altro atleta: fuori

        List<PlannedWeekCount> read = sessions.countBySportBetween(athlete, MONDAY, MONDAY.plusDays(6));

        assertThat(read)
                .extracting(count -> count.sport().id() + " " + count.done() + "/" + count.total())
                .containsExactlyInAnyOrder("RUNNING 2/3", "STRENGTH 1/2");
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }

    /**
     * I test della settimana senza una seduta loro (07/11, Luca: «un test va considerato come un allenamento qualsiasi»):
     * quello dei 5 km di sabato senza corsa quel giorno conta, quello di forza con la sua palestra no (è già fra le sedute),
     * una gara no, un test fuori dalla settimana no, e quelli di un altro atleta no.
     */
    @Test
    @DisplayName("i test senza la seduta della loro disciplina, sport per sport, dentro la settimana")
    void countsTheTestsWithoutTheirSession() {
        UUID athlete = ItUsers.insert(jdbc, "settimana-test");
        UUID other = ItUsers.insert(jdbc, "settimana-test-altro");
        session(athlete, "STRENGTH", MONDAY.plusDays(4), "DONE", null);       // la palestra del test di forza
        event(athlete, MONDAY.plusDays(4), "TEST", "STRENGTH");               // con la sua seduta: non conta qui
        event(athlete, MONDAY.plusDays(5), "TEST", "RUNNING");                // senza: conta
        event(athlete, MONDAY.plusDays(2), "TEST", "STRENGTH");               // una corsa quel giorno non è la sua: conta
        session(athlete, "RUNNING", MONDAY.plusDays(2), "PLANNED", null);
        event(athlete, MONDAY.plusDays(6), "RACE", "RUNNING");                // una gara: no
        event(athlete, MONDAY.plusDays(7), "TEST", "RUNNING");                // il lunedì dopo: fuori
        event(other, MONDAY.plusDays(5), "TEST", "RUNNING");                  // un altro atleta: fuori

        List<PlannedWeekCount> read = sessions.testsWithoutTheirSessionBetween(athlete, MONDAY, MONDAY.plusDays(6));

        assertThat(read)
                .extracting(count -> count.sport().id() + " " + count.done() + "/" + count.total())
                .containsExactlyInAnyOrder("RUNNING 0/1", "STRENGTH 0/1");
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }

    private void event(UUID athlete, LocalDate day, String kind, String sport) {
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title, sport) VALUES (?, ?, ?, ?, 'Test', ?)",
                UUID.randomUUID(), athlete, day, kind, sport);
    }

    private void session(UUID athlete, String sport, LocalDate day, String status, UUID cycle) {
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, status, macro_cycle_id) "
                + "VALUES (?, ?, ?, ?, ?, ?)", UUID.randomUUID(), athlete, sport, day, status, cycle);
    }
}
