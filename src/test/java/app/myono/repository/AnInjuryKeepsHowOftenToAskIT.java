package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.model.AthleteInjury;

/**
 * La lettura di ogni quanti giorni chiedere com'è adesso un infortunio (16/11, V236) si scrive sulla riga dell'atleta e
 * solo sua, si rilegge con l'entità, e il database tiene l'intervallo da 2 a 30 anche contro un errore del server.
 */
@SpringBootTest
@RequiresDocker
class AnInjuryKeepsHowOftenToAskIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AthleteInjuryRepository injuries;

    @Test
    @DisplayName("la lettura si scrive e si rilegge; un altro atleta non scrive niente; 31 giorni il database li rifiuta")
    void writtenReadAndBounded() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.myono.ItUsers.insert(jdbc, "fractured");
        UUID other = app.myono.ItUsers.insert(jdbc, "other");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO athlete_injuries (id, user_id, name, started_on, note)
                VALUES (?, ?, 'Frattura del perone', DATE '2026-11-01', 'ingessato')
                """, id, athlete);
        String readOf = AthleteInjury.fingerprintOf("Frattura del perone", "ingessato");

        assertThat(injuries.findByIdAndUserId(id, athlete).orElseThrow().checkEvery(7)).as("non letto: sette").isEqualTo(7);

        assertThat(injuries.writeCheckInterval(id, other, (short) 2, "TENDINOPATHY", "SHIN", "NONE", readOf)).as("non sua").isZero();
        assertThat(injuries.writeCheckInterval(id, athlete, (short) 28, "TENDINOPATHY", "SHIN", "RIGHT", readOf)).isEqualTo(1);

        AthleteInjury read = injuries.findByIdAndUserId(id, athlete).orElseThrow();
        assertThat(read.checkIntervalIsCurrent()).isTrue();
        assertThat(read.checkEvery(7)).isEqualTo(28);
        // Dove sta (23/12, V300): il posto e il lato letti dal coach, solo dai due elenchi chiusi.
        assertThat(read.placeRead()).isEqualTo(app.myono.model.BodyPlace.SHIN);
        assertThat(read.sideRead()).isEqualTo(app.myono.model.BodyArea.Side.RIGHT);

        assertThat(injuries.writeCheckInterval(id, athlete, null, "TENDINOPATHY", "NOWHERE", "NONE", readOf)).as("letta, senza numero").isEqualTo(1);
        assertThat(injuries.findByIdAndUserId(id, athlete).orElseThrow().checkEvery(7)).isEqualTo(7);

        assertThatThrownBy(() -> injuries.writeCheckInterval(id, athlete, (short) 31, "TENDINOPATHY", "SHIN", "NONE", readOf))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> injuries.writeCheckInterval(id, athlete, (short) 1, "TENDINOPATHY", "SHIN", "NONE", readOf))
                .isInstanceOf(DataIntegrityViolationException.class);
        // La natura (30/11, V266): solo dall'elenco chiuso di InjuryNature.
        assertThat(injuries.findByIdAndUserId(id, athlete).orElseThrow().nature())
                .isEqualTo(app.myono.model.InjuryNature.TENDINOPATHY);
        assertThatThrownBy(() -> injuries.writeCheckInterval(id, athlete, (short) 7, "BROKEN_LEG", "SHIN", "NONE", readOf))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(injuries.findByIdAndUserId(id, athlete).orElseThrow().placeRead()).as("letto, e non è un posto").isNull();
        assertThatThrownBy(() -> injuries.writeCheckInterval(id, athlete, (short) 7, "TENDINOPATHY", "SPLEEN", "NONE", readOf))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> injuries.writeCheckInterval(id, athlete, (short) 7, "TENDINOPATHY", "SHIN", "UP", readOf))
                .isInstanceOf(DataIntegrityViolationException.class);
        for (app.myono.model.BodyPlace place : app.myono.model.BodyPlace.values()) {
            assertThat(injuries.writeCheckInterval(id, athlete, (short) 7, "TENDINOPATHY", place.name(), "BOTH", readOf))
                    .as(place.name()).isEqualTo(1);
        }
    }

    /** «Ci convivo» (30/11, V268): solo un infortunio aperto, e solo dell'atleta. */
    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("ci convivo si scrive solo sull'infortunio aperto dell'atleta")
    void onlyTheirOpenInjuryIsLivedWith() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "convive");
        UUID other = app.myono.ItUsers.insert(jdbc, "convive-altro");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_injuries (id, user_id, name, started_on) VALUES (?, ?, 'Ernia L5 S1', DATE '2026-01-10')",
                id, athlete);

        assertThat(injuries.markLivesWith(id, other)).as("non sua").isZero();
        assertThat(injuries.findByIdAndUserId(id, athlete).orElseThrow().livesWith()).isFalse();
        assertThat(injuries.markLivesWith(id, athlete)).isEqualTo(1);
        assertThat(injuries.findByIdAndUserId(id, athlete).orElseThrow().livesWith()).isTrue();
        jdbc.update("UPDATE athlete_injuries SET resolved_on = DATE '2026-11-01' WHERE id = ?", id);
        assertThat(injuries.markLivesWith(id, athlete)).as("guarito").isZero();
    }
}
