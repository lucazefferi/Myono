package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni riga dice quando è nata e quando è stata toccata l'ultima volta.
 *
 * <p>Chiesto così: <i>«ogni record a db e ogni tabella deve avere createdate e modified date che si
 * deve aggiornare ad ogni modifica»</i>. Metà delle tabelle avevano {@code created_at} e undici su
 * quarantadue un {@code updated_at} — cioè la domanda «quando è cambiata questa riga?» aveva una
 * risposta diversa a seconda della tabella, e nessuno sapeva quale.
 *
 * <p><b>Il trigger e non l'annotazione.</b> {@code @PreUpdate} varrebbe per le entità scritte da
 * JPA, e qui metà delle scritture passano da {@code JdbcTemplate}: le serie spuntate, i contatori,
 * i purge notturni. Una regola che vale per metà delle strade non è una regola. Il database lo sa
 * comunque, e lo saprà anche per il writer che qualcuno aggiungerà il mese prossimo — che è
 * esattamente il caso per cui questa prova esiste.
 *
 * <p>È una scansione delle migrazioni, cioè lo strumento giusto per un fatto sul sorgente: quali
 * colonne e quali trigger il database dichiara. Legge nell'ordine in cui Flyway applica e tiene
 * conto di ciò che viene tolto per strada.
 */
class EveryTableSaysWhenTest {

    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");

    /**
     * Le tabelle che non hanno le due colonne, con il motivo.
     *
     * <p>Un elenco di eccezioni senza motivi diventa il posto dove si mette quello che non si ha
     * voglia di sistemare.
     */
    private static final Map<String, String> DELIBERATELY_WITHOUT = Map.of(
            "telemetry_samples",
            "la hypertable dei campioni: righe immutabili che hanno gia' la colonna `time`,"
                    + " inserite a migliaia per file e buttate da TimescaleDB a tredici mesi."
                    + " created_at sarebbe una copia di `time`, updated_at non cambierebbe mai, e"
                    + " sedici byte per riga su centinaia di milioni di righe sono disco e backup"
                    + " pagati ogni mese per un dato che non si legge",
            "signup_days", "la chiave e' il giorno, e la riga e' un contatore (V311)");

    @Test
    @DisplayName("ogni tabella ha created_at, updated_at e il trigger che lo tiene al passo")
    void everyTableSaysWhen() throws IOException {
        Schema schema = readTheMigrations();

        List<String> senzaCreated = new ArrayList<>();
        List<String> senzaUpdated = new ArrayList<>();
        List<String> senzaTrigger = new ArrayList<>();
        for (String table : schema.tables) {
            if (DELIBERATELY_WITHOUT.containsKey(table)) {
                continue;
            }
            if (!schema.hasColumn(table, "created_at")) {
                senzaCreated.add(table);
            }
            if (!schema.hasColumn(table, "updated_at")) {
                senzaUpdated.add(table);
            }
            if (!schema.triggers.contains(table)) {
                senzaTrigger.add(table);
            }
        }

        assertThat(schema.tables).as("il test guarda nella cartella giusta").isNotEmpty();
        assertThat(senzaCreated)
                .as("senza created_at non si sa quando una riga e' nata, e quella domanda arriva"
                        + " sempre: da un rimborso, da un difetto, da un'esportazione")
                .isEmpty();
        assertThat(senzaUpdated)
                .as("senza updated_at non si sa quando e' cambiata")
                .isEmpty();
        assertThat(senzaTrigger)
                .as("la colonna senza il trigger e' peggio che niente: resta ferma al giorno"
                        + " dell'inserimento e sembra una data vera. Serve"
                        + " `CREATE TRIGGER trg_<tabella>_updated_at BEFORE UPDATE ... EXECUTE"
                        + " FUNCTION set_updated_at()`")
                .isEmpty();
    }

    /**
     * La funzione è una sola, e non riempie le righe vecchie.
     *
     * <p>Le colonne nuove nascono NULL sulle righe che c'erano già, e vuol dire «prima di questa
     * migrazione». Riempirle con {@code now()} direbbe che sono tutte nate oggi — una data
     * sbagliata la si legge e ci si crede.
     */
    @Test
    @DisplayName("una funzione sola, e nessun UPDATE che inventi le date delle righe vecchie")
    void theBackfillDoesNotInventDates() throws IOException {
        String migration = Files.readString(
                MIGRATIONS.resolve("V104__every_row_says_when.sql"), StandardCharsets.UTF_8);
        String senzaCommenti = migration.replaceAll("(?m)^--[^\n]*", "");

        assertThat(senzaCommenti)
                .contains("CREATE OR REPLACE FUNCTION set_updated_at()")
                .as("il default si mette DOPO: ADD COLUMN con un default volatile riscrive la"
                        + " tabella riga per riga, e la migrazione gira all'avvio")
                .doesNotContain("ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL")
                .doesNotContain("ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL")
                .contains("ALTER COLUMN created_at SET DEFAULT now()")
                // A INIZIO RIGA, e non "UPDATE " nudo: "BEFORE UPDATE ON" ce l'ha dentro
                // quarantuno volte. E' la trappola dei controlli di assenza, che qui sarebbe stata
                // rossa su una migrazione giusta.
                .as("e nessuna riga vecchia si vede assegnare una data che non e' la sua")
                .doesNotContainPattern("(?m)^\\s*UPDATE\\s");
    }

    // ------------------------------------------------------------------ lo schema, dalle migrazioni

    private static final Pattern CREATE_TABLE =
            Pattern.compile("(?is)CREATE TABLE\\s+(?:IF NOT EXISTS\\s+)?(\\w+)\\s*\\(");
    private static final Pattern DROP_TABLE =
            Pattern.compile("(?is)DROP TABLE\\s+(?:IF EXISTS\\s+)?(\\w+)");
    private static final Pattern ADD_COLUMN = Pattern.compile(
            "(?is)ALTER TABLE\\s+(\\w+)\\s+ADD COLUMN\\s+(?:IF NOT EXISTS\\s+)?(\\w+)");
    private static final Pattern DROP_COLUMN = Pattern.compile(
            "(?is)ALTER TABLE\\s+(\\w+)\\s+DROP COLUMN\\s+(?:IF EXISTS\\s+)?(\\w+)");
    private static final Pattern CREATE_TRIGGER = Pattern.compile(
            "(?is)CREATE TRIGGER\\s+\\w+\\s+BEFORE UPDATE ON\\s+(\\w+)");

    private static final class Schema {
        private final Set<String> tables = new LinkedHashSet<>();
        private final Set<String> columns = new LinkedHashSet<>();
        private final Set<String> triggers = new LinkedHashSet<>();

        private boolean hasColumn(String table, String column) {
            return columns.contains(table + "." + column);
        }
    }

    private static Schema readTheMigrations() throws IOException {
        Schema schema = new Schema();
        for (Path file : migrationsInOrder()) {
            String sql = stripComments(Files.readString(file, StandardCharsets.UTF_8));

            Matcher created = CREATE_TABLE.matcher(sql);
            while (created.find()) {
                String table = created.group(1).toLowerCase();
                schema.tables.add(table);
                // Le colonne dichiarate dentro al CREATE: si leggono dal corpo fino alla parentesi
                // che lo chiude a inizio riga, che e' come sono scritte tutte qui dentro.
                int from = created.end();
                int to = sql.indexOf("\n);", from);
                String body = to < 0 ? sql.substring(from) : sql.substring(from, to);
                for (String line : body.split("\n")) {
                    Matcher column = Pattern.compile("^\\s*(\\w+)\\s+\\w").matcher(line);
                    if (column.find()) {
                        schema.columns.add(table + "." + column.group(1).toLowerCase());
                    }
                }
            }
            Matcher dropped = DROP_TABLE.matcher(sql);
            while (dropped.find()) {
                String table = dropped.group(1).toLowerCase();
                schema.tables.remove(table);
                schema.triggers.remove(table);
            }
            Matcher added = ADD_COLUMN.matcher(sql);
            while (added.find()) {
                schema.columns.add(added.group(1).toLowerCase() + "."
                        + added.group(2).toLowerCase());
            }
            Matcher removed = DROP_COLUMN.matcher(sql);
            while (removed.find()) {
                schema.columns.remove(removed.group(1).toLowerCase() + "."
                        + removed.group(2).toLowerCase());
            }
            Matcher trigger = CREATE_TRIGGER.matcher(sql);
            while (trigger.find()) {
                schema.triggers.add(trigger.group(1).toLowerCase());
            }
        }
        return schema;
    }

    /** I commenti via: una colonna nominata in un commento non e' una colonna. */
    private static String stripComments(String sql) {
        return sql.replaceAll("(?m)^--[^\n]*", "").replaceAll("(?s)/\\*.*?\\*/", "");
    }

    private static List<Path> migrationsInOrder() throws IOException {
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            return files.filter(path -> path.getFileName().toString().endsWith(".sql"))
                    .sorted(Comparator.comparingInt(EveryTableSaysWhenTest::version))
                    .toList();
        }
    }

    private static int version(Path file) {
        Matcher digits = Pattern.compile("^V(\\d+)__").matcher(file.getFileName().toString());
        return digits.find() ? Integer.parseInt(digits.group(1)) : 0;
    }
}
