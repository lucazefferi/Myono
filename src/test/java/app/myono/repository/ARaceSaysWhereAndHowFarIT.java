package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.RaceCourse;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.service.AthleteEventService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * V309 on a real PostgreSQL (29/12): where a race is, how long and how much it climbs are kept on its date as they were said, a
 * date marked before has none, and another athlete writes nothing on it.
 */
@SpringBootTest
@RequiresDocker
class ARaceSaysWhereAndHowFarIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AthleteEventRepository events;
    @Autowired private AthleteEventService service;

    @Test
    @DisplayName("il luogo, i chilometri e il dislivello di una gara restano sulla sua data, e un altro atleta non li scrive")
    void theCourseIsKept() {
        UUID athlete = ItUsers.insert(jdbc, "gara-dove-e-quanto");
        UUID someoneElse = ItUsers.insert(jdbc, "gara-dove-di-altri");
        UUID race = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title) VALUES (?, ?, ?, 'RACE', 'Trail del Conero')", race, athlete,
                LocalDate.now().plusDays(60));
        assertThat(events.findByIdAndUserId(race, athlete).orElseThrow().course()).as("segnata prima di V309").isEqualTo(RaceCourse.NONE);

        RaceCourse conero = new RaceCourse(new BigDecimal("21.5"), 900, "Sirolo");
        service.tell(someoneElse, race, SportType.TRAIL, conero, "di un altro");
        assertThat(events.findByIdAndUserId(race, athlete).orElseThrow().course().isEmpty()).isTrue();
        service.tell(athlete, race, SportType.TRAIL, conero, "Discesa ripida");
        AthleteEvent kept = events.findByIdAndUserId(race, athlete).orElseThrow();
        assertThat(kept.course()).isEqualTo(conero);
        assertThat(kept.getSport()).isEqualTo(SportType.TRAIL);
        assertThat(kept.getNote()).isEqualTo("Discesa ripida");
        assertThat(service.view(athlete, race, LocalDate.now()).orElseThrow().course()).as("e la carta li legge").isEqualTo(conero);

        UUID half = service.add(athlete, LocalDate.now().plusDays(90), EventKind.RACE, "Mezza di Genova", null, SportType.RUNNING, null, null,
                new RaceCourse(new BigDecimal("21.097"), null, "Genova")).orElseThrow();
        assertThat(events.findByIdAndUserId(half, athlete).orElseThrow().course().km()).isEqualByComparingTo("21.097");
        assertThatThrownBy(() -> jdbc.update("UPDATE athlete_events SET distance_km = -1 WHERE id = ?", half))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
