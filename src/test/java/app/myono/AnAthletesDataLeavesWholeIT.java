package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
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

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * L'export di un atleta, su un database vero: tutto di lui, niente di un altro, nessun segreto.
 *
 * <p><b>Scan S-034.</b> Il diritto di accesso e di portabilità (artt. 15 e 20) si esercita scrivendo
 * al contatto dell'informativa, e c'è un mese per rispondere; ma nel repository non c'era niente per
 * farlo, e il giorno della richiesta si sarebbero scritte query a mano su quaranta tabelle. Adesso c'è
 * {@code scripts/export-athlete.sql}, e questa prova lo esegue sul fixture di una riga per tabella
 * ({@link AccountFixture}) e fa quattro domande:
 * <ol>
 *   <li>ogni tabella che porta dati di un atleta è nell'export, con la sua riga: una tabella nuova
 *       che lo script non nomina è rossa qui, non dimenticata il giorno della richiesta;</li>
 *   <li>di ogni riga escono tutte le colonne, tranne quelle elencate in {@link #OMITTED} con il loro
 *       perché;</li>
 *   <li>niente dello spettatore, nemmeno nelle tabelle figlie che non hanno uno {@code user_id};</li>
 *   <li>niente che apra qualcosa: l'hash della password e i token restano nel database.</li>
 * </ol>
 */
@SpringBootTest
@RequiresDocker
class AnAthletesDataLeavesWholeIT extends DatabaseIntegrationTestBase {

    private static final Path SCRIPT = Path.of("scripts/export-athlete.sql");

    /**
     * Le tabelle che non escono, e il perché: non sono dati che l'atleta ci ha dato, o sono una chiave.
     * {@code persistent_logins} è il segreto del «ricordami», {@code exercise_catalog} il catalogo degli
     * esercizi, lo stesso per tutti, {@code app_releases} il numero delle versioni del sito (V202, 04/11),
     * {@code feature_uses} i contatori senza chi della pagina «App» (V246), {@code ai_cost_days} la spesa del modello di
     * ogni giorno della pagina «Costi», senza chi (V270, 01/12), {@code signup_days} gli account attivati da soli ogni giorno,
     * un numero (V311, 31/12).
     */
    private static final Set<String> NOT_EXPORTED = Set.of("flyway_schema_history", "persistent_logins",
            "exercise_catalog", "app_releases", "feature_uses", "ai_cost_days", "signup_days");

    /**
     * Le colonne che non escono. L'hash della password e il gettone di un lavoro di
     * importazione aprono qualcosa; il percorso sul disco è nostro (e il file non c'è più); il vettore
     * di una nota è la nota stessa ridotta a 1536 numeri, e la nota esce per intero.
     */
    private static final Map<String, Set<String>> OMITTED = Map.of(
            "users", Set.of("password_hash"),
            "import_jobs", Set.of("claim_token", "stored_path"),
            "ai_memory", Set.of("embedding"),
            // Chi ha cambiato il piano o lo stato (V246) è un admin, un'altra persona: la riga esce, il suo id no.
            "account_changes", Set.of("actor_id"),
            // Il codice di un telefono delle notifiche (V258) è l'indirizzo per mandargliene una: esce il telefono, non lui.
            "push_devices", Set.of("token"),
            // A flame given (V289) names someone else's workout: the row leaves, that workout's id does not.
            "workout_fires", Set.of("activity_id"));

    /** La colonna di una tabella figlia che nomina la madre, e la madre. */
    private record Parent(String column, String table) {
    }

    /**
     * Le tabelle figlie, che non hanno uno {@code user_id}: una loro riga è dell'atleta se la madre è
     * nell'export. Senza questo controllo una figlia presa tutta intera passava, perché le serie
     * dello spettatore sono numeri e non hanno testo da cercare.
     */
    private static final Map<String, Parent> CHILDREN = Map.of(
            "training_plan_exercises", new Parent("plan_id", "training_plans"),
            "training_plan_sets", new Parent("exercise_id", "training_plan_exercises"),
            "workout_exercise_notes", new Parent("session_id", "workout_sessions"),
            "workout_set_logs", new Parent("exercise_note_id", "workout_exercise_notes"),
            "workout_blocks", new Parent("session_id", "workout_sessions"),
            "workout_block_reps", new Parent("block_id", "workout_blocks"),
            "macro_cycle_feedback", new Parent("cycle_id", "macro_cycles"),
            "planned_session_eases", new Parent("session_id", "planned_sessions"),
            "planned_session_drops", new Parent("session_id", "planned_sessions"));

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = app.myono.TestJson.mapper();

    @Test
    @DisplayName("tutto dell'atleta, niente dello spettatore, nessun segreto")
    void theExportIsWholeAndOnlyHis() throws IOException {
        String mark = "zz" + UUID.randomUUID().toString().substring(0, 8);
        UUID a = ItUsers.insert(jdbc, mark);
        UUID b = ItUsers.insert(jdbc, "spettatore");
        AccountFixture.seed(jdbc, a, b, mark + ".atleta@example.test", mark);

        List<String> lines = export(a);

        Map<String, List<JsonNode>> byTable = new HashMap<>();
        for (String line : lines) {
            JsonNode row = json.readTree(line);
            byTable.computeIfAbsent(row.get("table").asString(""), t -> new java.util.ArrayList<>())
                    .add(row.get("row"));
        }
        Set<String> tables = new TreeSet<>(jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                 WHERE table_schema = 'public' AND table_type = 'BASE TABLE'""", String.class));
        tables.removeAll(NOT_EXPORTED);

        Set<String> exported = new TreeSet<>(byTable.keySet());
        exported.remove("export");
        assertThat(exported).as("ogni tabella dei dati di un atleta, e nessun'altra").isEqualTo(tables);
        assertThat(byTable.get("export")).singleElement()
                .satisfies(head -> assertThat(head.get("athlete").asString("")).isEqualTo(a.toString()));

        for (String table : tables) {
            Set<String> columns = new HashSet<>(jdbc.queryForList("""
                    SELECT column_name FROM information_schema.columns
                     WHERE table_schema = 'public' AND table_name = ?""", String.class, table));
            columns.removeAll(OMITTED.getOrDefault(table, Set.of()));
            for (JsonNode row : byTable.get(table)) {
                Set<String> keys = new TreeSet<>();
                keys.addAll(row.propertyNames());
                assertThat(keys).as("le colonne di %s", table).isEqualTo(new TreeSet<>(columns));
                if (row.has("user_id")) {
                    assertThat(row.get("user_id").asString("")).as("una riga di %s", table).isEqualTo(a.toString());
                } else if (!table.equals("users")) {
                    Parent parent = CHILDREN.get(table);
                    assertThat(parent).as("%s non ha user_id: va in CHILDREN con la sua madre", table).isNotNull();
                    assertThat(idsOf(byTable.get(parent.table())))
                            .as("la madre di una riga di %s è nell'export", table)
                            .contains(row.get(parent.column()).asString(""));
                }
            }
        }

        String all = String.join("\n", lines);
        assertThat(all).as("il marcatore di A c'è").contains(mark);
        assertThat(all).as("niente dello spettatore").doesNotContain(b.toString()).doesNotContain("spettatore");
        assertThat(all).as("né l'hash né i token").doesNotContain("cifrato").doesNotContain("$2a$")
                .doesNotContain("password_hash");

        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", a, b);
    }

    @Test
    @DisplayName("un id che non c'è non esporta niente, e non tutto")
    void anUnknownAthleteExportsNothing() throws IOException {
        UUID someone = ItUsers.insert(jdbc, "qualcuno");

        assertThat(export(UUID.randomUUID())).as("un file vuoto: l'id è sbagliato").isEmpty();
        jdbc.update("DELETE FROM users WHERE id = ?", someone);
    }

    private static Set<String> idsOf(List<JsonNode> rows) {
        Set<String> ids = new HashSet<>();
        rows.forEach(row -> ids.add(row.get("id").asString("")));
        return ids;
    }

    /** Lo script come lo lancia chi risponde alla richiesta, con l'id al posto della variabile di psql. */
    private List<String> export(UUID athlete) throws IOException {
        String sql = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        assertThat(sql).contains(":'uid'");
        return jdbc.queryForList(sql.replace(":'uid'", "'" + athlete + "'"), String.class);
    }
}
