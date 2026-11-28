package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteDiscipline.Level;
import app.myono.model.SportType;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * La disciplina che l'app non ha (28/11, V261: «La tua disciplina non è tra queste? Inseriscila qui»): la riga OTHER tiene
 * il nome scritto, e lo ridanno tutte e due le letture, anche quella della settimana con i bersagli congelati, che usa lo
 * stesso mapper. Il nome sta solo sulla riga OTHER: il CHECK rifiuta il resto.
 */
@SpringBootTest
@RequiresDocker
class AWrittenDisciplineIsKeptIT extends DatabaseIntegrationTestBase {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserDisciplineRepository disciplines;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        athlete = app.myono.ItUsers.insert(jdbc, "own-" + UUID.randomUUID());
    }

    private static List<AthleteDiscipline> runningAnd(int runs) {
        return List.of(new AthleteDiscipline(SportType.RUNNING, null, runs, Level.NOTHING_DECLARED),
                new AthleteDiscipline(SportType.OTHER, null, null,
                        new Level(4, null, null, null, null, null, null, null, null), "Motocross"));
    }

    @Test
    @DisplayName("il nome scritto torna dalla lettura dell'atleta e da quella della settimana")
    void theNameComesBack() {
        disciplines.replaceAll(athlete, runningAnd(3), MONDAY, AthleteDiscipline.Asked.LEVEL);
        assertThat(disciplines.findFor(athlete)).filteredOn(one -> one.sport() == SportType.OTHER)
                .singleElement().satisfies(own -> {
                    assertThat(own.ownName()).isEqualTo("Motocross");
                    assertThat(own.level().yearsTraining()).isEqualTo(4);
                });

        // Un bersaglio cambiato a settimana iniziata congela quella di prima: la lettura della settimana passa da lì.
        disciplines.replaceAll(athlete, runningAnd(4), MONDAY, AthleteDiscipline.Asked.LEVEL);
        assertThat(disciplines.findForWeek(athlete, MONDAY)).filteredOn(one -> one.sport() == SportType.OTHER)
                .extracting(AthleteDiscipline::ownName).containsExactly("Motocross");
    }

    @Test
    @DisplayName("un nome su una disciplina che l'app ha non si scrive")
    void aNameIsOnlyOnTheOtherRow() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO user_disciplines (user_id, discipline, sport_name) VALUES (?, 'RUNNING', 'Corsa mia')", athlete))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO user_disciplines (user_id, discipline, sport_name) VALUES (?, 'OTHER', '   ')", athlete))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
