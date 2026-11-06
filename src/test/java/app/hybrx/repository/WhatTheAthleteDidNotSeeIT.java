package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;

/**
 * La V210 rimette nuovi i messaggi del coach segnati visti dalla chat preparata in sottofondo (06/11, Davide: «No dovrebbero
 * essere segnati come letti visto che non ho aperto le chat apposta»): l'istruzione della migrazione, eseguita su tre
 * conversazioni. Una vista nella finestra del difetto torna al rilascio della V207; una vista dopo la v17.10 e una mai aperta
 * restano come sono.
 */
@SpringBootTest
@RequiresDocker
class WhatTheAthleteDidNotSeeIT extends DatabaseIntegrationTestBase {

    private static final Instant RELEASED = Instant.parse("2026-11-05T22:00:00Z");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ChatSeenRepository seen;

    private UUID conversation(String who, Instant seenAt) {
        UUID athlete = ItUsers.insert(jdbc, who);
        jdbc.update("INSERT INTO chat_conversations (id, user_id, title, coach_seen_at) VALUES (?, ?, 'chat', ?)",
                UUID.randomUUID(), athlete, seenAt == null ? null : Timestamp.from(seenAt));
        return athlete;
    }

    @Test
    @DisplayName("vista nella finestra del difetto: torna al rilascio; vista dopo o mai aperta: com'era")
    void theWindowComesBack() throws Exception {
        UUID inTheWindow = conversation("v210-finestra", Instant.parse("2026-11-06T05:12:00Z"));
        UUID afterTheFix = conversation("v210-dopo", Instant.parse("2026-11-06T07:20:00Z"));
        UUID never = conversation("v210-mai", null);
        UUID before = conversation("v210-prima", RELEASED);

        String sql = Files.readString(Path.of("src/main/resources/db/migration/V210__what_the_athlete_did_not_see.sql"));
        jdbc.update(sql.substring(sql.indexOf("UPDATE chat_conversations")).strip().replaceAll(";$", ""));

        assertThat(seen.seenUntil(inTheWindow)).contains(RELEASED);
        assertThat(seen.seenUntil(afterTheFix)).contains(Instant.parse("2026-11-06T07:20:00Z"));
        assertThat(seen.seenUntil(never)).contains(Instant.EPOCH);
        assertThat(seen.seenUntil(before)).contains(RELEASED);
    }
}
