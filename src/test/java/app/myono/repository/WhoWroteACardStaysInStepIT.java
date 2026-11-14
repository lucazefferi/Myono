package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * <b>Durante il rilascio di V229 le due colonne di «l'ha scritta Myono» restano in pari</b> (14/11): l'istanza di prima
 * scrive la colonna di prima, quella nuova scrive {@code myono_wrote}, e ognuna deve leggere il vero. Il nome della
 * colonna di prima la prova lo legge dalla migrazione, l'unico posto dove resta scritto fino al rilascio dopo.
 */
@SpringBootTest
@RequiresDocker
class WhoWroteACardStaysInStepIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("chi scrive una colonna sola la ritrova nell'altra, all'inserimento e alla modifica, sulle due tabelle")
    void theTwoColumnsFollowEachOther() throws Exception {
        String before = theColumnBefore();
        UUID athlete = ItUsers.insert(jdbc, "who-wrote");
        UUID fromBefore = UUID.randomUUID();
        UUID fromNow = UUID.randomUUID();
        UUID nobody = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO training_plans (id, user_id, name, " + before + ") VALUES (?, ?, 'A', TRUE)",
                    fromBefore, athlete);
            jdbc.update("INSERT INTO training_plans (id, user_id, name, myono_wrote) VALUES (?, ?, 'B', TRUE)",
                    fromNow, athlete);
            jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'C')", nobody, athlete);

            assertThat(both(before, fromBefore)).as("l'istanza di prima").isEqualTo(Map.of("old", true, "now", true));
            assertThat(both(before, fromNow)).as("l'istanza nuova").isEqualTo(Map.of("old", true, "now", true));
            assertThat(both(before, nobody)).isEqualTo(Map.of("old", false, "now", false));

            jdbc.update("UPDATE training_plans SET name = 'C2' WHERE id = ?", nobody);
            assertThat(both(before, nobody)).as("una modifica d'altro non cambia niente")
                    .isEqualTo(Map.of("old", false, "now", false));
            jdbc.update("UPDATE training_plans SET " + before + " = TRUE WHERE id = ?", nobody);
            assertThat(both(before, nobody)).as("modificata dall'istanza di prima").isEqualTo(Map.of("old", true, "now", true));
            jdbc.update("UPDATE training_plans SET myono_wrote = FALSE WHERE id = ?", nobody);
            assertThat(both(before, nobody)).as("modificata dalla nuova").isEqualTo(Map.of("old", false, "now", false));

            assertThat(jdbc.queryForObject("""
                    SELECT count(*) FROM pg_trigger t JOIN pg_proc p ON p.oid = t.tgfoid
                     WHERE p.proname = 'keep_who_wrote_in_step' AND NOT t.tgisinternal
                    """, Integer.class)).as("anche macro_cycle_cards").isEqualTo(2);
        } finally {
            jdbc.update("DELETE FROM training_plans WHERE user_id = ?", athlete);
        }
    }

    @Test
    @DisplayName("il riempimento della colonna nuova non sposta updated_at: le schede di Myono non salgono in cima all'elenco")
    void theBackfillKeepsTheTimeOfACard() throws Exception {
        String before = theColumnBefore();
        UUID athlete = ItUsers.insert(jdbc, "who-wrote-time");
        UUID plan = UUID.randomUUID();
        java.sql.Timestamp then = java.sql.Timestamp.from(java.time.Instant.parse("2026-11-01T10:00:00Z"));
        // Una scheda com'era prima di V229: la colonna di prima vera, quella nuova al suo default. Il trigger che le tiene
        // in pari si spegne per scriverla così, e quello di updated_at per fissarle l'ora.
        jdbc.execute("ALTER TABLE training_plans DISABLE TRIGGER training_plans_who_wrote");
        jdbc.execute("ALTER TABLE training_plans DISABLE TRIGGER trg_training_plans_updated_at");
        try {
            jdbc.update("INSERT INTO training_plans (id, user_id, name, " + before + ", updated_at) VALUES (?, ?, 'A', TRUE, ?)",
                    plan, athlete, then);
        } finally {
            jdbc.execute("ALTER TABLE training_plans ENABLE TRIGGER trg_training_plans_updated_at");
            jdbc.execute("ALTER TABLE training_plans ENABLE TRIGGER training_plans_who_wrote");
        }
        try {
            jdbc.execute(theBackfill());

            Map<String, Object> row = jdbc.queryForMap("SELECT myono_wrote, updated_at FROM training_plans WHERE id = ?", plan);
            assertThat(row.get("myono_wrote")).isEqualTo(true);
            assertThat(row.get("updated_at")).as("l'ora della scheda resta la sua").isEqualTo(then);
            jdbc.update("UPDATE training_plans SET name = 'B' WHERE id = ?", plan);
            assertThat(jdbc.queryForObject("SELECT updated_at FROM training_plans WHERE id = ?", java.sql.Timestamp.class,
                    plan)).as("e dopo il trigger di updated_at è di nuovo acceso").isAfter(then);
        } finally {
            jdbc.update("DELETE FROM training_plans WHERE user_id = ?", athlete);
        }
    }

    /** Le istruzioni del riempimento, lette dalla migrazione fra i suoi due segni. */
    private static String theBackfill() throws Exception {
        String sql = theMigration();
        int from = sql.indexOf("-- riempimento: da qui");
        int to = sql.indexOf("-- riempimento: fino a qui");
        assertThat(from).as("la migrazione segna il riempimento").isPositive();
        return sql.substring(from, to);
    }

    private Map<String, Object> both(String before, UUID plan) {
        return jdbc.queryForMap("SELECT " + before + " AS old, myono_wrote AS now FROM training_plans WHERE id = ?", plan);
    }

    /** La colonna che il trigger copia, letta da {@code NEW.…_wrote} nella migrazione. */
    private static String theColumnBefore() throws Exception {
        String sql = theMigration();
        Matcher column = Pattern.compile("NEW\\.([a-z]+_wrote)").matcher(sql);
        while (column.find()) {
            if (!column.group(1).equals("myono_wrote")) {
                return column.group(1);
            }
        }
        throw new AssertionError("la migrazione non nomina la colonna di prima");
    }

    private static String theMigration() throws Exception {
        return new ClassPathResource("db/migration/V229__who_wrote_a_card_says_myono.sql")
                .getContentAsString(StandardCharsets.UTF_8);
    }
}
