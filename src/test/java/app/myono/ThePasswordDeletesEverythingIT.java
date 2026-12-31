package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.myono.service.AdminUsers;
import app.myono.service.GdprService;

/**
 * Cancellare l'account, su un database vero: dopo, dell'atleta non resta niente, e dell'altro tutto.
 *
 * <p>La garanzia più importante per un atleta - «i miei dati sono stati cancellati?» - era tenuta da
 * una scansione del testo delle migrazioni ({@code EveryTableGoesWithTheAccountTest}), e il suo
 * commento diceva che «la prova vera esiste dove c'è Docker»: non esisteva (scan, giro 3, S-177).
 * Qui c'è: una riga in ogni tabella per l'atleta A, qualcuna per lo spettatore B, la cancellazione
 * vera con la password vera, e poi due domande. Nessuna riga con lo {@code user_id} di A, in nessuna
 * tabella; e il marcatore di A in nessuna colonna di testo di nessuna tabella - che prende anche le
 * tabelle figlie senza {@code user_id} e i dispositivi ricordati per email.
 *
 * <p><b>E la stessa domanda per l'admin</b> (22/11, Luca: «la possibilità di eliminare account (droppa tutti i suoi
 * dati)»): l'eliminazione dalla pagina «Utenti» passa per la stessa strada ({@code GdprService.erase}), e qui si prova con
 * lo stesso fixture e le stesse due domande. Una copia della strada che dimenticasse una tabella sarebbe rossa qui.
 */
@SpringBootTest
@RequiresDocker
class ThePasswordDeletesEverythingIT extends DatabaseIntegrationTestBase {

    /**
     * Le tabelle senza {@code user_id}: l'account stesso, le figlie, che cadono con la madre, quelle che non sono di
     * un atleta per colonna, e il catalogo degli esercizi, che è lo stesso per tutti e lo riempie l'avvio. Una tabella
     * nuova senza {@code user_id} deve stare qui, con la sua riga nel fixture: la prova lo chiede, così non resta fuori
     * da tutte e due le domande.
     */
    private static final Set<String> WITHOUT_USER_ID = Set.of(
            "users", "flyway_schema_history", "persistent_logins",
            "training_plan_exercises", "training_plan_sets", "macro_cycle_feedback",
            "workout_exercise_notes", "workout_set_logs", "exercise_catalog",
            "planned_session_eases", "planned_session_drops", "workout_blocks",
            "workout_block_reps",
            // Il numero della versione accanto al logo (V202): una riga per rilascio, di nessun atleta; la scrive l'avvio.
            "app_releases",
            // I contatori della pagina «App» (V246): per funzione e giorno, senza chi.
            "feature_uses",
            // La spesa del modello di ogni giorno per la pagina «Costi» (V270, 01/12): una riga per giorno, senza chi.
            "ai_cost_days",
            // The accounts that opened by themselves, day by day (V311): a number, without whose.
            "signup_days");

    /**
     * Il testo che resta di proposito, con il perché: la prova degli accordi del test (V214, 07/11, Luca: «i dati di chi ha
     * accettato e quando devono rimanere anche a noi disponibili per tutelarci»), con l'email e il nome di chi li ha
     * accettati e lo {@code user_id} vuoto. Dieci anni, poi la pulizia notturna (TesterAgreements.purgeOld); l'informativa
     * privacy lo dice.
     */
    private static final Set<String> KEPT_ON_PURPOSE = Set.of("agreements.email", "agreements.first_name");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private GdprService gdpr;
    @Autowired
    private PasswordEncoder passwords;
    @Autowired
    private AdminUsers adminUsers;

    /** Chi cancella: l'atleta con la password, o un admin con l'email riscritta. */
    private interface Deleter {
        void delete(UUID athlete, String email);
    }

    @Test
    @DisplayName("dopo la cancellazione non resta niente dell'atleta, in nessuna tabella e in nessun testo")
    void nothingOfTheAthleteIsLeft() throws IOException {
        nothingIsLeftAfter((a, email) ->
                assertThat(gdpr.deleteAccount(a, "la-password")).isEqualTo(GdprService.Deletion.DELETED));
    }

    @Test
    @DisplayName("lo stesso quando elimina un admin dalla pagina «Utenti», con l'email riscritta")
    void nothingIsLeftWhenAnAdminDeletes() throws IOException {
        UUID admin = ItUsers.insert(jdbc, "admin-che-elimina");
        try {
            nothingIsLeftAfter((a, email) -> assertThat(adminUsers.deleteAccount(admin, a, email.toUpperCase()))
                    .isEqualTo(AdminUsers.Deletion.DELETED));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ?", Integer.class, admin))
                    .as("l'admin resta").isEqualTo(1);
        } finally {
            jdbc.update("DELETE FROM users WHERE id = ?", admin);
        }
    }

    private void nothingIsLeftAfter(Deleter deleter) throws IOException {
        String mark = "zz" + UUID.randomUUID().toString().substring(0, 8);
        String email = mark + ".atleta@example.test";
        UUID a = ItUsers.insert(jdbc, mark);
        UUID b = ItUsers.insert(jdbc, "spettatore");
        // L'indirizzo e il nome con il marcatore, e una password vera: la cancellazione la chiede.
        jdbc.update("UPDATE users SET email = ?, password_hash = ?, display_name = ? WHERE id = ?",
                email, passwords.encode("la-password"), mark, a);
        AccountFixture.seed(jdbc, a, b, email, mark);

        List<String> withUserId = jdbc.queryForList("""
                SELECT table_name FROM information_schema.columns
                 WHERE table_schema = 'public' AND column_name = 'user_id'""", String.class);
        for (String table : withUserId) {
            assertThat(countOf(table, a))
                    .as("%s ha uno user_id ma nessuna riga di A nel fixture: aggiungila in"
                            + " account-deletion/one-row-per-table.sql", table)
                    .isPositive();
        }
        Set<String> without = new TreeSet<>(jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                 WHERE table_schema = 'public' AND table_type = 'BASE TABLE'""", String.class));
        without.removeAll(withUserId);
        assertThat(without).as("le tabelle senza user_id sono quelle elencate, con la loro riga nel fixture")
                .isEqualTo(new TreeSet<>(WITHOUT_USER_ID));
        int bActivities = countOf("activities", b);

        deleter.delete(a, email);

        List<String> left = new ArrayList<>();
        for (String table : withUserId) {
            if (countOf(table, a) > 0) {
                left.add(table + ".user_id");
            }
        }
        for (Map<String, Object> column : jdbc.queryForList("""
                SELECT table_name, column_name FROM information_schema.columns
                 WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                   AND data_type IN ('text', 'character varying', 'jsonb', 'json')""")) {
            String table = (String) column.get("table_name");
            String name = (String) column.get("column_name");
            Integer n = jdbc.queryForObject("SELECT count(*) FROM \"%s\" WHERE \"%s\"::text ILIKE ?"
                    .formatted(table, name), Integer.class, "%" + mark + "%");
            if (n != null && n > 0) {
                left.add(table + "." + name);
            }
        }
        assertThat(left).as("la prova degli accordi resta, e solo lei").containsAll(KEPT_ON_PURPOSE);
        left.removeAll(KEPT_ON_PURPOSE);
        assertThat(left).as("righe o testo dell'atleta cancellato").isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM agreements WHERE first_name = ? AND user_id IS NULL",
                Integer.class, mark)).as("la prova dell'accordo, senza l'account").isEqualTo(1);
        assertThat(countOf("activities", b)).as("lo spettatore non perde niente").isEqualTo(bActivities)
                .isPositive();
        jdbc.update("DELETE FROM users WHERE id = ?", b);
    }

    private int countOf(String table, UUID athlete) {
        return jdbc.queryForObject("SELECT count(*) FROM \"%s\" WHERE user_id = ?".formatted(table),
                Integer.class, athlete);
    }
}
