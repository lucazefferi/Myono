package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.model.BodyArea;
import app.hybrx.repository.PlannedSessionEaseRepository.ForPain;
import app.hybrx.service.WeekRearrangementService;

/**
 * Una seduta alleggerita ricorda per quale dolore (V194, 03/11), e passato il dolore torna com'era, su PostgreSQL. La riga
 * non ha un {@code user_id} e l'atleta sta nel join con {@code planned_sessions}: è qui che si vede che una seduta fatta,
 * di un giorno passato, di un altro lato o di un altro atleta non si legge e non si rimette. Luca: <i>«deve riportare quelle
 * sedute al valore originale, cioè togliere l'abbassamento dei chilometri»</i>.
 */
@SpringBootTest
@RequiresDocker
class AnEaseRemembersItsPainIT extends DatabaseIntegrationTestBase {

    private static final ForPain KNEE = new ForPain(BodyArea.KNEE, BodyArea.Side.RIGHT);

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlannedSessionEaseRepository eases;
    @Autowired
    private WeekRearrangementService rearrangements;

    @Test
    @DisplayName("il dolore torna con la riga; un taglio che non viene da un dolore lo toglie")
    void thePainComesBackWithTheRow() {
        UUID athlete = ItUsers.insert(jdbc, "dolore-riga");
        UUID run = session(athlete, LocalDate.now().plusDays(2), "7", "PLANNED");

        eases.remember(athlete, run, new BigDecimal("9"), null, new BigDecimal("7"), null, KNEE);
        assertThat(eases.of(athlete, List.of(run)).get(run).pain()).isEqualTo(KNEE);

        eases.remember(athlete, run, new BigDecimal("9"), null, new BigDecimal("6"), null);
        assertThat(eases.of(athlete, List.of(run)).get(run).pain()).as("una riorganizzazione, o i DOMS").isNull();
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("le sedute di un dolore: solo da fare, da oggi, di quella zona e quel lato, dell'atleta")
    void onlyThePlannedSessionsOfThatPainAndAthlete() {
        UUID athlete = ItUsers.insert(jdbc, "dolore-lette");
        UUID other = ItUsers.insert(jdbc, "dolore-altrui");
        LocalDate today = LocalDate.now();
        UUID friday = session(athlete, today.plusDays(3), "7", "PLANNED");
        UUID done = session(athlete, today.plusDays(1), "7", "DONE");
        UUID past = session(athlete, today.minusDays(1), "7", "PLANNED");
        UUID leftKnee = session(athlete, today.plusDays(4), "7", "PLANNED");
        UUID theirs = session(other, today.plusDays(3), "7", "PLANNED");
        for (UUID id : List.of(friday, done, past)) {
            eases.remember(athlete, id, new BigDecimal("9"), null, new BigDecimal("7"), null, KNEE);
        }
        eases.remember(athlete, leftKnee, new BigDecimal("9"), null, new BigDecimal("7"), null,
                new ForPain(BodyArea.KNEE, BodyArea.Side.LEFT));
        eases.remember(other, theirs, new BigDecimal("9"), null, new BigDecimal("7"), null, KNEE);

        assertThat(eases.easedFor(athlete, KNEE, today)).containsOnlyKeys(friday);
        assertThat(eases.easedFor(other, KNEE, today)).containsOnlyKeys(theirs);

        eases.blame(athlete, theirs, new ForPain(BodyArea.CALF, BodyArea.Side.LEFT));
        assertThat(eases.of(other, List.of(theirs)).get(theirs).pain()).as("il nome di un altro").isEqualTo(KNEE);
        eases.blame(athlete, friday, new ForPain(BodyArea.CALF, BodyArea.Side.LEFT));
        assertThat(eases.easedFor(athlete, KNEE, today)).as("passata al polpaccio").isEmpty();
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }

    @Test
    @DisplayName("«è passato»: venerdì torna a 9 km e la riga se ne va; la seconda volta niente; l'altro atleta resta")
    void goneGivesTheSessionBackOnceAndOnlyHis() {
        UUID athlete = ItUsers.insert(jdbc, "dolore-passato");
        UUID other = ItUsers.insert(jdbc, "dolore-passato-altrui");
        LocalDate today = LocalDate.now();
        UUID friday = session(athlete, today.plusDays(3), "7", "PLANNED");
        UUID theirs = session(other, today.plusDays(3), "7", "PLANNED");
        eases.remember(athlete, friday, new BigDecimal("9"), null, new BigDecimal("7"), null, KNEE);
        eases.remember(other, theirs, new BigDecimal("9"), null, new BigDecimal("7"), null, KNEE);

        var back = rearrangements.restoreAfterPain(athlete, KNEE, 0, today, List.of());

        assertThat(back).hasSize(1);
        assertThat(km(friday)).isEqualByComparingTo("9");
        assertThat(eases.of(athlete, List.of(friday))).isEmpty();
        assertThat(rearrangements.restoreAfterPain(athlete, KNEE, 0, today, List.of())).as("una volta sola").isEmpty();
        assertThat(km(theirs)).as("la seduta di un altro atleta").isEqualByComparingTo("7");
        assertThat(eases.of(other, List.of(theirs))).containsKey(theirs);

        UUID sunday = session(athlete, today.plusDays(5), "7", "PLANNED");
        eases.remember(athlete, sunday, new BigDecimal("9"), null, new BigDecimal("7"), null, KNEE);
        PainReportRepository.PainReport calf = new PainReportRepository.PainReport(BodyArea.CALF,
                BodyArea.Side.LEFT, 4, today, Instant.now());
        assertThat(rearrangements.restoreAfterPain(athlete, KNEE, 1, today, List.of(calf))).isEmpty();
        assertThat(km(sunday)).as("il polpaccio la carica ancora").isEqualByComparingTo("7");
        assertThat(eases.of(athlete, List.of(sunday)).get(sunday).pain())
                .isEqualTo(new ForPain(BodyArea.CALF, BodyArea.Side.LEFT));
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }

    @Test
    @DisplayName("una zona senza lato il database la rifiuta")
    void anAreaWithoutASideIsRefused() {
        UUID athlete = ItUsers.insert(jdbc, "dolore-senza-lato");
        UUID run = session(athlete, LocalDate.now(), "7", "PLANNED");
        eases.remember(athlete, run, new BigDecimal("9"), null, new BigDecimal("7"), null);

        assertThatThrownBy(() -> jdbc.update("UPDATE planned_session_eases SET pain_area = 'KNEE' WHERE session_id = ?",
                run)).isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private BigDecimal km(UUID session) {
        return jdbc.queryForObject("SELECT distance_km FROM planned_sessions WHERE id = ?", BigDecimal.class, session);
    }

    private UUID session(UUID athlete, LocalDate day, String km, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, distance_km, status, session_kind)
                VALUES (?, ?, 'RUNNING', ?, ?, ?, 'QUALITY')
                """, id, athlete, java.sql.Date.valueOf(day), new BigDecimal(km), status);
        return id;
    }
}
