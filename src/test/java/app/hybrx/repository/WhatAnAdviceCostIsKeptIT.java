package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.model.DashboardBox;

/**
 * Quanti token è costata la scrittura di un parere della home, sulla sua riga (V135, 04/10, per il debug):
 * scritto con il parere, riscritto con lui - anche a null, quando la scrittura nuova non lo sa - e null sui
 * pareri scritti prima della colonna.
 */
@SpringBootTest
@RequiresDocker
class WhatAnAdviceCostIsKeptIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private DashboardCommentRepository comments;

    @Test
    @DisplayName("il numero si scrive e si rilegge con il parere, e il parere nuovo lo sostituisce")
    void theFigureTravelsWithTheAdvice() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "advised");
        LocalDate day = LocalDate.of(2026, 10, 4);

        comments.write(athlete, DashboardBox.LOAD, day, "<p>Settimana solida.</p>", "f1", 2_100);
        assertThat(comments.advice(athlete).get(DashboardBox.LOAD).tokensUsed()).isEqualTo(2_100);

        comments.write(athlete, DashboardBox.LOAD, day, "<p>Ancora solida.</p>", "f2", null);
        assertThat(comments.advice(athlete).get(DashboardBox.LOAD).tokensUsed()).isNull();
    }

    @Test
    @DisplayName("un parere scritto prima della colonna si legge, senza numero")
    void anOlderRowHasNone() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "older");
        jdbc.update("""
                INSERT INTO dashboard_comments (user_id, box, comment, day, stale, writes_today, created_at)
                VALUES (?, 'load', '<p>Vecchio.</p>', DATE '2026-10-01', false, 1, now())
                """, athlete);

        assertThat(comments.advice(athlete).get(DashboardBox.LOAD).tokensUsed()).isNull();
        assertThat(comments.advice(athlete).get(DashboardBox.LOAD).html()).isEqualTo("<p>Vecchio.</p>");
    }
}
