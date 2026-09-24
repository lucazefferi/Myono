package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.AthleteInjury;
import app.hybrx.model.EventKind;

/**
 * Due elenchi a pagine ordinati su una data hanno un secondo criterio (scan, giro 3, S-173).
 *
 * <p>Due infortuni della stessa caduta, due gare nello stesso giorno: sulla data sola l'ordine dei
 * pari merito lo decide il piano, e una riga può passare da una pagina all'altra o comparire due
 * volte. La famiglia di S-046. Qui gli id sono scelti in modo che l'ordine in cui le righe sono
 * scritte sia il contrario di quello atteso: senza il secondo criterio la prova non può passare per
 * caso.
 */
@SpringBootTest
@RequiresDocker
class APageOnADateHasATieBreakIT extends DatabaseIntegrationTestBase {

    private static final LocalDate SAME_DAY = LocalDate.of(2026, 3, 14);
    private static final List<UUID> ASCENDING = List.of(
            UUID.fromString("00000000-0000-7000-8000-00000000a001"),
            UUID.fromString("00000000-0000-7000-8000-00000000a002"),
            UUID.fromString("00000000-0000-7000-8000-00000000a003"));

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AthleteInjuryRepository injuries;
    @Autowired
    private AthleteEventRepository events;

    @Test
    @DisplayName("tre infortuni dello stesso giorno escono per id, dal più grande")
    void injuries() {
        UUID athlete = ItUsers.insert(jdbc, "pari-infortuni");
        jdbc.update("DELETE FROM athlete_injuries WHERE id IN (?, ?, ?)", ASCENDING.toArray());
        for (UUID id : ASCENDING) {
            jdbc.update("INSERT INTO athlete_injuries (id, user_id, name, started_on) VALUES (?, ?, 'Spalla', ?)",
                    id, athlete, SAME_DAY);
        }

        List<AthleteInjury> page = injuries.findByUserIdOrderByStartedOnDescIdDesc(athlete, PageRequest.of(0, 3));

        assertThat(page).extracting(AthleteInjury::getId).containsExactlyElementsOf(ASCENDING.reversed());
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("tre gare passate dello stesso giorno escono per id, dalla più grande")
    void pastRaces() {
        UUID athlete = ItUsers.insert(jdbc, "pari-gare");
        jdbc.update("DELETE FROM athlete_events WHERE id IN (?, ?, ?)", ASCENDING.toArray());
        for (UUID id : ASCENDING) {
            jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title) VALUES (?, ?, ?, 'RACE', 'Gara')",
                    id, athlete, SAME_DAY);
        }

        List<AthleteEvent> page = events.findByUserIdAndEventOnLessThanAndKindInOrderByEventOnDescIdDesc(
                athlete, SAME_DAY.plusDays(1), List.of(EventKind.RACE, EventKind.TEST), PageRequest.of(0, 3));

        assertThat(page).extracting(AthleteEvent::getId).containsExactlyElementsOf(ASCENDING.reversed());
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }
}
