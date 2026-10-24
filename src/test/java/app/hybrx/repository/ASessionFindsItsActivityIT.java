package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.NewActivity;
import app.hybrx.service.ActivityService;

/**
 * Una seduta di palestra fatta qui ritrova la sua riga in {@code activities} (24/10): la pagina della seduta carica sulla
 * riga un file .FIT o gli screenshot dell'orologio, come «Carica foto o file .FIT» della home. Il contrario di
 * {@code sessionBehind}, con le stesse due strade, e con l'atleta nella query.
 */
@SpringBootTest
@RequiresDocker
class ASessionFindsItsActivityIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityService service;
    @Autowired private ActivitySourceRepository sources;

    private UUID athlete;
    private UUID other;

    @BeforeEach
    void twoAthletes() {
        jdbc.update("DELETE FROM users");
        athlete = app.hybrx.ItUsers.insert(jdbc, "seduta");
        other = app.hybrx.ItUsers.insert(jdbc, "altro");
    }

    private static NewActivity finished(UUID session) {
        return new NewActivity(Instant.parse("2026-10-22T16:57:00Z"), "STRENGTH", 4288, 4288, null,
                null, null, null, null, null, null, null, 266, null, session.toString(), "IN_APP");
    }

    @Test
    @DisplayName("la seduta finita trova la sua riga, dalla sua osservazione IN_APP; un altro atleta e un'altra seduta no")
    void theSessionFindsItsRow() {
        UUID session = UUID.randomUUID();
        UUID activity = service.createWithResult(athlete, finished(session), "Giorno 1").activityId();

        assertThat(sources.activityOf(athlete, session)).contains(activity);
        assertThat(sources.activityOf(other, session)).as("l'atleta sta nella query").isEmpty();
        assertThat(sources.activityOf(athlete, UUID.randomUUID())).as("una seduta senza riga").isEmpty();
        assertThat(sources.sessionBehind(athlete, activity)).as("ed e' il contrario di sessionBehind").contains(session);
    }

    @Test
    @DisplayName("una riga di prima di V88, senza osservazione, si trova dalla sua sorgente")
    void aRowFromBeforeTheObservations() {
        UUID session = UUID.randomUUID();
        UUID activity = service.createWithResult(athlete, finished(session), "Giorno 1").activityId();
        jdbc.update("DELETE FROM activity_sources WHERE activity_id = ?", activity);
        jdbc.update("UPDATE activities SET source = 'IN_APP', external_id = ? WHERE id = ?", session.toString(),
                activity);

        assertThat(sources.activityOf(athlete, session)).contains(activity);
    }
}
