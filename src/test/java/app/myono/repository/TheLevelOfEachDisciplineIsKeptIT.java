package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteDiscipline.Level;
import app.myono.model.SkillLevel;
import app.myono.model.SportType;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Il livello di nuoto, Hyrox e CrossFit (V190, 31/10) si scrive, si rilegge, e sopravvive al salvataggio di «Obiettivi»,
 * che il livello non lo chiede: una colonna nuova dimenticata nell'INSERT o nella SELECT si perde in silenzio.
 */
@SpringBootTest
@RequiresDocker
class TheLevelOfEachDisciplineIsKeptIT extends DatabaseIntegrationTestBase {

    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 26);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserDisciplineRepository disciplines;

    @Test
    @DisplayName("passo sui 100 m, tempi di Hyrox e livello di CrossFit: scritti, riletti, tenuti dagli obiettivi")
    void everyLevelIsKept() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "level190-" + UUID.randomUUID());
        Level swim = new Level(4, null, null, null, null, 105, null, null, null);
        Level hyrox = new Level(2, null, null, null, null, null, 5400, 2700, null);
        Level crossfit = new Level(1, null, null, null, null, null, null, null, SkillLevel.INTERMEDIATE);
        disciplines.replaceAll(athlete, List.of(
                new AthleteDiscipline(SportType.SWIMMING, null, null, swim),
                new AthleteDiscipline(SportType.HYROX, null, null, hyrox),
                new AthleteDiscipline(SportType.CROSSFIT, null, null, crossfit)), MONDAY, AthleteDiscipline.Asked.LEVEL);

        assertThat(disciplines.findFor(athlete)).extracting(AthleteDiscipline::level)
                .containsExactlyInAnyOrder(swim, hyrox, crossfit);

        disciplines.replaceAll(athlete, List.of(
                new AthleteDiscipline(SportType.SWIMMING, null, 2),
                new AthleteDiscipline(SportType.HYROX, null, 1),
                new AthleteDiscipline(SportType.CROSSFIT, null, 3)), MONDAY, AthleteDiscipline.Asked.NOTHING);
        assertThat(disciplines.findFor(athlete)).extracting(AthleteDiscipline::level)
                .as("«Obiettivi» non chiede il livello: resta")
                .containsExactlyInAnyOrder(swim, hyrox, crossfit);
        assertThat(disciplines.findForWeek(athlete, MONDAY)).extracting(AthleteDiscipline::level)
                .as("e la settimana congelata lo legge anche lei")
                .containsExactlyInAnyOrder(swim, hyrox, crossfit);
    }

    @Test
    @DisplayName("16/12: da quanto si pratica (V293) si scrive, si rilegge, e la settimana congelata lo legge")
    void theBandIsKept() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "level293-" + UUID.randomUUID());
        Level running = new Level(3, null, null, null, null, null, null, null, null,
                app.myono.model.Experience.TWO_TO_FOUR);
        disciplines.replaceAll(athlete, List.of(new AthleteDiscipline(SportType.RUNNING, null, null, running)), MONDAY,
                AthleteDiscipline.Asked.LEVEL);

        assertThat(disciplines.findFor(athlete)).extracting(one -> one.level().band())
                .containsExactly(app.myono.model.Experience.TWO_TO_FOUR);
        assertThat(disciplines.findForWeek(athlete, MONDAY)).extracting(one -> one.level().band())
                .containsExactly(app.myono.model.Experience.TWO_TO_FOUR);
    }
}
