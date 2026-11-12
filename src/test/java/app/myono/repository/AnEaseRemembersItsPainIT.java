package app.myono.repository;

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

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.BodyArea;
import app.myono.repository.PlannedSessionEaseRepository.ForPain;
import app.myono.service.WeekRearrangementService;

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

        assertThat(back.resized()).hasSize(1);
        assertThat(km(friday)).isEqualByComparingTo("9");
        assertThat(eases.of(athlete, List.of(friday))).isEmpty();
        assertThat(rearrangements.restoreAfterPain(athlete, KNEE, 0, today, List.of()).isEmpty()).as("una volta sola")
                .isTrue();
        assertThat(km(theirs)).as("la seduta di un altro atleta").isEqualByComparingTo("7");
        assertThat(eases.of(other, List.of(theirs))).containsKey(theirs);

        UUID sunday = session(athlete, today.plusDays(5), "7", "PLANNED");
        eases.remember(athlete, sunday, new BigDecimal("9"), null, new BigDecimal("7"), null, KNEE);
        PainReportRepository.PainReport calf = new PainReportRepository.PainReport(BodyArea.CALF,
                BodyArea.Side.LEFT, 4, today, Instant.now());
        assertThat(rearrangements.restoreAfterPain(athlete, KNEE, 1, today, List.of(calf)).isEmpty()).isTrue();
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

    /**
     * Una seduta tolta per un dolore («Toglile», V196, 03/11): la lettura dà solo quelle ancora tolte con «ho deciso di non
     * farlo», da oggi, di quella zona e quel lato e dell'atleta; «è passato» la rimette in programma una volta sola, e
     * quella di un altro atleta resta. Luca: «Seduta tolta riappare se dolore passa».
     */
    @Test
    @DisplayName("una seduta tolta: solo le sue, ancora tolte, da oggi; «è passato» la rimette una volta, e solo sua")
    void aDroppedSessionComesBackOnceAndOnlyHis() {
        UUID athlete = ItUsers.insert(jdbc, "dolore-tolta");
        UUID other = ItUsers.insert(jdbc, "dolore-tolta-altrui");
        LocalDate today = LocalDate.now();
        UUID friday = skipped(athlete, today.plusDays(3), "CHOSE_NOT_TO");
        UUID past = skipped(athlete, today.minusDays(1), "CHOSE_NOT_TO");
        UUID byHand = skipped(athlete, today.plusDays(2), "UNEXPECTED");
        UUID reopened = session(athlete, today.plusDays(4), "7", "PLANNED");
        UUID leftKnee = skipped(athlete, today.plusDays(5), "CHOSE_NOT_TO");
        UUID theirs = skipped(other, today.plusDays(3), "CHOSE_NOT_TO");
        for (UUID id : List.of(friday, past, byHand, reopened)) {
            eases.rememberDrop(athlete, id, KNEE);
        }
        eases.rememberDrop(athlete, leftKnee, new ForPain(BodyArea.KNEE, BodyArea.Side.LEFT));
        eases.rememberDrop(athlete, theirs, KNEE);
        assertThat(count(theirs)).as("la seduta di un altro non si scrive a nome suo").isZero();
        eases.rememberDrop(other, theirs, KNEE);

        assertThat(eases.droppedFor(athlete, KNEE, today)).containsExactly(friday);
        assertThat(eases.droppedFor(other, KNEE, today)).containsExactly(theirs);

        eases.blameDrop(athlete, theirs, new ForPain(BodyArea.CALF, BodyArea.Side.LEFT));
        eases.forgetDrop(athlete, theirs);
        assertThat(eases.droppedFor(other, KNEE, today)).as("il nome di un altro resta").containsExactly(theirs);

        var back = rearrangements.restoreAfterPain(athlete, KNEE, 0, today, List.of());

        assertThat(back.reopened()).hasSize(1);
        assertThat(back.resized()).isEmpty();
        assertThat(status(friday)).isEqualTo("PLANNED");
        assertThat(status(past)).as("il giorno passato resta").isEqualTo("SKIPPED");
        assertThat(count(friday)).as("la riga se ne va").isZero();
        assertThat(rearrangements.restoreAfterPain(athlete, KNEE, 0, today, List.of()).isEmpty()).as("una volta sola")
                .isTrue();
        assertThat(status(theirs)).as("la seduta di un altro atleta").isEqualTo("SKIPPED");

        UUID sunday = skipped(athlete, today.plusDays(6), "CHOSE_NOT_TO");
        eases.rememberDrop(athlete, sunday, KNEE);
        PainReportRepository.PainReport calf = new PainReportRepository.PainReport(BodyArea.CALF,
                BodyArea.Side.LEFT, 4, today, Instant.now());
        assertThat(rearrangements.restoreAfterPain(athlete, KNEE, 2, today, List.of(calf)).isEmpty()).isTrue();
        assertThat(status(sunday)).as("il polpaccio la carica ancora").isEqualTo("SKIPPED");
        assertThat(eases.droppedFor(athlete, new ForPain(BodyArea.CALF, BodyArea.Side.LEFT), today))
                .containsExactly(sunday);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }

    /**
     * Le sedute tolte da un momento in poi (07/11): quelle che «Riorganizza» dello stesso giorno propone di rimettere. Conta
     * quando la riga è nata: una tolta ieri no, anche se oggi un altro dolore le ha dato il suo nome; una riaperta no; una di
     * un altro atleta no; e di un giorno passato no.
     */
    @Test
    @DisplayName("le sedute tolte da oggi: solo quelle nate oggi, ancora tolte, sue, da oggi in avanti")
    void theSessionsDroppedTodayAreReadByWhenTheirRowWasBorn() {
        UUID athlete = ItUsers.insert(jdbc, "dolore-tolta-oggi");
        UUID other = ItUsers.insert(jdbc, "dolore-tolta-oggi-altrui");
        LocalDate today = LocalDate.now();
        java.time.Instant morning = java.time.Instant.now().minusSeconds(3600);
        UUID fresh = skipped(athlete, today.plusDays(2), "CHOSE_NOT_TO");
        UUID yesterday = skipped(athlete, today.plusDays(3), "CHOSE_NOT_TO");
        UUID past = skipped(athlete, today.minusDays(1), "CHOSE_NOT_TO");
        UUID reopened = session(athlete, today.plusDays(4), "7", "PLANNED");
        UUID theirs = skipped(other, today.plusDays(2), "CHOSE_NOT_TO");
        for (UUID id : List.of(fresh, yesterday, past, reopened)) {
            eases.rememberDrop(athlete, id, KNEE);
        }
        eases.rememberDrop(other, theirs, KNEE);
        jdbc.update("UPDATE planned_session_drops SET created_at = now() - interval '1 day' WHERE session_id = ?", yesterday);
        eases.blameDrop(athlete, yesterday, new ForPain(BodyArea.CALF, BodyArea.Side.LEFT));

        assertThat(eases.droppedSince(athlete, today, morning)).containsExactly(fresh);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }

    private int count(UUID session) {
        return jdbc.queryForObject("SELECT count(*) FROM planned_session_drops WHERE session_id = ?", Integer.class,
                session);
    }

    private String status(UUID session) {
        return jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, session);
    }

    private UUID skipped(UUID athlete, LocalDate day, String reason) {
        UUID id = session(athlete, day, "7", "SKIPPED");
        jdbc.update("UPDATE planned_sessions SET skip_reason = ? WHERE id = ?", reason, id);
        return id;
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
