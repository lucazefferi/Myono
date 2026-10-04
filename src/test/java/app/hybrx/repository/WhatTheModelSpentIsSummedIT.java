package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;

/**
 * Le somme del contatore del menu, su un PostgreSQL vero (04/10, Luca: «un conteggio nel menu laterale di
 * token giornalieri spesi e token mensili spesi»).
 *
 * <p>Le righe stanno nel 2099, così il mese è solo loro: la somma di tutta l'app non vede le chiamate scritte
 * dalle altre prove.
 */
@SpringBootTest
@RequiresDocker
class WhatTheModelSpentIsSummedIT extends DatabaseIntegrationTestBase {

    private static final Instant MONTH = Instant.parse("2099-03-01T00:00:00Z");
    private static final Instant DAY = Instant.parse("2099-03-15T00:00:00Z");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AiCallRepository calls;

    private void call(UUID athlete, Instant at, String model, Integer in, Integer cached, Integer out) {
        jdbc.update("""
                INSERT INTO ai_calls (id, user_id, feature, created_at, input_tokens, cached_input_tokens,
                                      output_tokens, model)
                VALUES (?, ?, 'chat', ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), athlete, Timestamp.from(at), in, cached, out, model);
    }

    private static Map<String, AiCallRepository.ModelSpend> byModel(List<AiCallRepository.ModelSpend> rows) {
        return rows.stream().collect(Collectors.toMap(row -> String.valueOf(row.getModel()), Function.identity()));
    }

    @Test
    @DisplayName("oggi dentro al mese, per modello; le mie e quelle di tutti; prima del mese e le chiamate fallite no")
    void theDayIsInsideTheMonthPerModel() {
        UUID me = ItUsers.insert(jdbc, "consumo-io");
        UUID other = ItUsers.insert(jdbc, "consumo-altro");
        call(me, DAY.plusSeconds(3_600), "gpt-4.1-mini-2025-04-14", 1_000, 600, 100);
        call(me, DAY.minusSeconds(86_400 * 3), "gpt-4.1-mini-2025-04-14", 2_000, 0, 200);
        call(me, MONTH.plusSeconds(60), "gpt-4o-mini-2024-07-18", 500, 0, 50);
        call(me, DAY.plusSeconds(60), null, 300, null, 30);
        call(me, MONTH.minusSeconds(60), "gpt-4.1-mini-2025-04-14", 9_000, 0, 900);
        call(me, DAY.plusSeconds(120), "gpt-4.1-mini-2025-04-14", null, null, null);
        call(other, DAY.plusSeconds(7_200), "gpt-4.1-mini-2025-04-14", 4_000, 1_000, 400);

        Map<String, AiCallRepository.ModelSpend> mine = byModel(calls.spendByModelFor(me, MONTH, DAY));
        assertThat(mine).containsOnlyKeys("gpt-4.1-mini-2025-04-14", "gpt-4o-mini-2024-07-18", "null");
        AiCallRepository.ModelSpend mini = mine.get("gpt-4.1-mini-2025-04-14");
        assertThat(List.of(mini.getTodayInput(), mini.getTodayCached(), mini.getTodayOutput()))
                .containsExactly(1_000L, 600L, 100L);
        assertThat(List.of(mini.getMonthInput(), mini.getMonthCached(), mini.getMonthOutput()))
                .as("prima del primo del mese non conta").containsExactly(3_000L, 600L, 300L);
        AiCallRepository.ModelSpend older = mine.get("gpt-4o-mini-2024-07-18");
        assertThat(List.of(older.getTodayInput(), older.getMonthInput())).containsExactly(0L, 500L);
        assertThat(mine.get("null").getTodayInput()).isEqualTo(300L);

        AiCallRepository.ModelSpend everybody = byModel(calls.spendByModelAcrossAllUsers(MONTH, DAY))
                .get("gpt-4.1-mini-2025-04-14");
        assertThat(List.of(everybody.getTodayInput(), everybody.getTodayCached(), everybody.getMonthOutput()))
                .as("tutta l'app: anche l'altro atleta").containsExactly(5_000L, 1_600L, 700L);
    }
}
