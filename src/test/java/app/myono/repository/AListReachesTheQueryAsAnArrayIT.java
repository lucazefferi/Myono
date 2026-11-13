package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.NewActivity;
import app.myono.model.DashboardBox;
import app.myono.service.ActivityService;

/**
 * Una lista di valori arriva alla query come un array, {@code = ANY(CAST(? AS ...[]))}, e non più come un «?» per
 * valore (13/11, SpotBugs: una query con tanti segnaposto quanti sono i valori si costruisce concatenando, e Find
 * Security Bugs la segnava come «possibile SQL injection»; vedi {@link SqlArrays}). Il testo è cambiato, quindi si
 * prova sul PostgreSQL vero, con due atleti: le due query che nessuna prova d'integrazione toccava. Il driver manda un
 * {@code String[]} come {@code varchar[]}, e qui si vede che la conversione regge.
 */
@SpringBootTest
@RequiresDocker
class AListReachesTheQueryAsAnArrayIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityService service;
    @Autowired private ActivitySourceRepository sources;
    @Autowired private DashboardCommentRepository comments;

    private UUID athlete;
    private UUID other;

    @BeforeEach
    void twoAthletes() {
        jdbc.update("DELETE FROM users");
        athlete = app.myono.ItUsers.insert(jdbc, "lista");
        other = app.myono.ItUsers.insert(jdbc, "altro");
    }

    private static NewActivity finished(UUID session) {
        return new NewActivity(Instant.parse("2026-10-22T16:57:00Z"), "STRENGTH", 4288, 4288, null,
                null, null, null, null, null, null, null, 266, null, session.toString(), "IN_APP");
    }

    @Test
    @DisplayName("findObserved: gli id del fornitore come array trovano le osservazioni dell'atleta, e di nessun altro")
    void theObservationsByProviderIds() {
        UUID mine = UUID.randomUUID();
        UUID theirs = UUID.randomUUID();
        UUID activity = service.createWithResult(athlete, finished(mine), "Giorno 1").activityId();
        service.createWithResult(other, finished(theirs), "Giorno 1");

        var found = sources.findObserved(athlete, "IN_APP",
                List.of(mine.toString(), theirs.toString(), "non-c-e"));

        assertThat(found).as("solo la sua, fra le tre chieste").containsOnlyKeys(mine.toString());
        assertThat(found.get(mine.toString()).activityId()).isEqualTo(activity);
        assertThat(sources.findObserved(other, "IN_APP", List.of(mine.toString())))
                .as("l'atleta sta nella query").isEmpty();
    }

    @Test
    @DisplayName("markStale: i riquadri come array diventano da rifare per l'atleta, solo quelli, e non per un altro")
    void theBoxesGoStale() {
        LocalDate day = LocalDate.of(2026, 11, 13);
        for (DashboardBox box : List.of(DashboardBox.LOAD, DashboardBox.VOLUME, DashboardBox.NUTRITION)) {
            comments.write(athlete, box, day, "commento", "impronta");
            comments.write(other, box, day, "commento", "impronta");
        }

        comments.markStale(athlete, List.of(DashboardBox.LOAD, DashboardBox.NUTRITION));

        var mine = comments.advice(athlete);
        assertThat(mine.get(DashboardBox.LOAD).stale()).isTrue();
        assertThat(mine.get(DashboardBox.NUTRITION).stale()).isTrue();
        assertThat(mine.get(DashboardBox.VOLUME).stale()).as("quello non chiesto resta").isFalse();
        assertThat(comments.advice(other).values()).as("l'altro atleta non si tocca")
                .allSatisfy(advice -> assertThat(advice.stale()).isFalse());
    }
}
