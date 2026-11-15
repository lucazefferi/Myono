package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.repository.NamedSportLoadRepository.Stored;

/**
 * Le letture dei nomi degli sport «Altro» (V233) su PostgreSQL: una per atleta e per nome, la prima arrivata vince, e la
 * lettura di un atleta non è di un altro. La query passa i nomi come un array solo, e questo si vede solo sul database vero.
 */
@SpringBootTest
@RequiresDocker
class NamedSportLoadRepositoryIT extends DatabaseIntegrationTestBase {

    private static final Stored MOTOCROSS = new Stored(true, "HEAVY", "MODERATE", "MODERATE", true, "VIGOROUS", true);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private NamedSportLoadRepository repository;

    @Test
    @DisplayName("un nome si scrive una volta per atleta, e si rilegge com'era; un altro atleta non lo vede")
    void onceForEachAthlete() {
        UUID athlete = ItUsers.insert(jdbc, "sport-con-nome");
        UUID other = ItUsers.insert(jdbc, "sport-con-nome-altro");

        assertThat(repository.writeOnce(athlete, "motocross", MOTOCROSS)).isTrue();
        assertThat(repository.writeOnce(athlete, "motocross", new Stored(true, "LIGHT", null, null, false, "LIGHT")))
                .as("la seconda lettura dello stesso nome non scrive sopra alla prima").isFalse();
        assertThat(repository.writeOnce(athlete, "asdf", new Stored(false, null, null, null, false, null))).isTrue();

        assertThat(repository.findByUserIdAndNameKeyIn(athlete, List.of("motocross", "asdf", "vela")))
                .containsOnlyKeys("motocross", "asdf")
                .containsEntry("motocross", MOTOCROSS)
                .containsEntry("asdf", new Stored(false, null, null, null, false, null));
        assertThat(repository.findByUserIdAndNameKeyIn(other, Set.of("motocross"))).isEmpty();
        assertThat(repository.findByUserIdAndNameKeyIn(athlete, List.of())).isEmpty();
    }

    @Test
    @DisplayName("il database tiene solo il vocabolario chiuso, e uno sport riconosciuto ha sempre la sua intensità")
    void onlyTheClosedList() {
        UUID athlete = ItUsers.insert(jdbc, "sport-con-nome-elenco");

        assertThatThrownBy(() -> repository.writeOnce(athlete, "motocross",
                new Stored(true, "DEVASTATING", null, null, true, "VIGOROUS")))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> repository.writeOnce(athlete, "motocross", new Stored(true, "HEAVY", null, null, true, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> repository.writeOnce(athlete, "motocross", new Stored(false, "HEAVY", null, null, false, null)))
                .as("un nome senza lettura non porta un carico").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> repository.writeOnce(athlete, "motocross", new Stored(false, null, null, null, true, null)))
                .as("né una seduta dura").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> repository.writeOnce(athlete, "motocross",
                new Stored(false, null, null, null, false, null, true)))
                .as("né la distanza").isInstanceOf(DataIntegrityViolationException.class);
        assertThat(repository.writeOnce(athlete, "motocross", new Stored(false, null, null, null, false, null))).isTrue();
        assertThat(repository.writeOnce(athlete, "padel", new Stored(true, "MODERATE", "MODERATE", null, false, "VIGOROUS")))
                .isTrue();
        assertThat(repository.findByUserIdAndNameKeyIn(athlete, List.of("padel")).get("padel").byDistance())
                .as("uno sport che non si misura col GPS").isFalse();
    }
}
