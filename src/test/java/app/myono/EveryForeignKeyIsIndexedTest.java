package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Una chiave esterna senza indice e' una scansione completa PER OGNI RIGA CANCELLATA.
 *
 * <p>PostgreSQL indicizza da solo il lato referenziato — la chiave primaria che si punta — e mai
 * quello che referenzia. Quindi quando la riga puntata viene cancellata, il controllo di integrita'
 * deve cercare chi la puntava, e senza un indice su quella colonna quella ricerca legge la tabella
 * intera: di tutti gli atleti, una volta per ogni riga cancellata.
 *
 * <p>Misurato prima di scrivere questo, su un PostgreSQL vero: venti cancellazioni, con la tabella
 * che referenzia a mezzo milione di righe, sono <b>566 ms senza indice e 1,5 ms con</b>. E non si
 * incontra mai provando, perche' in prova si cancella una riga per volta da tabelle che ne hanno
 * tre: il difetto arriva intero il giorno che c'e' abbastanza roba dentro.
 *
 * <p>Ne sono state trovate cinque in una volta sola (V95), e la peggiore era indiretta: cancellare
 * una scheda cancella in cascata i suoi quaranta esercizi, e ognuno di quei quaranta faceva partire
 * una scansione di {@code workout_exercise_notes}, che cresce con ogni seduta di palestra di ogni
 * atleta. Quaranta scansioni di una tabella grande, per un bottone.
 *
 * <p>Sorveglia anche l'altra meta': <b>ogni tabella con una colonna user_id ha un indice che parte
 * da user_id</b>. E' la forma di ogni lettura di questa applicazione — l'appartenenza sta dentro
 * alla query — e una tabella senza quell'indice fa pagare a un atleta i dati di tutti gli altri.
 * Ne mancava una, {@code chat_conversations}, letta a ogni apertura della chat: 200.000
 * conversazioni lette per restituirne una, 19,8 ms contro 0,040 ms.
 *
 * <p>E' una scansione del testo, cioe' lo strumento giusto per un fatto sul sorgente — quali
 * colonne e quali indici le migrazioni dichiarano — e per niente altro. Legge le migrazioni
 * nell'ordine in cui Flyway le applica e tiene conto di cio' che viene tolto per strada, perche'
 * una tabella cancellata nella V11 non deve essere ancora qui a chiedere un indice.
 */
class EveryForeignKeyIsIndexedTest {

    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");

    /** Una colonna che referenzia un'altra tabella, con il nome della tabella che la contiene. */
    private record ForeignKey(String table, String column) {
        @Override
        public String toString() {
            return table + "." + column;
        }
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("ogni chiave esterna ha un indice che parte da quella colonna")
    void everyForeignKeyColumnLeadsAnIndex() throws IOException {
        Schema schema = replay();

        List<String> unindexed = schema.foreignKeys.stream()
                .filter(fk -> !schema.leadingColumns(fk.table()).contains(fk.column()))
                .map(ForeignKey::toString)
                .sorted()
                .toList();

        assertThat(unindexed)
                .as("senza indice, cancellare una riga puntata scandisce l'intera tabella che la"
                        + " punta, una volta per riga cancellata. Serve un indice su questa colonna"
                        + " (parziale, WHERE ... IS NOT NULL, se la colonna e' quasi sempre nulla).")
                .isEmpty();
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("e ogni tabella con user_id si legge per atleta senza scandirla tutta")
    void everyTenantTableIsReadableByAthlete() throws IOException {
        Schema schema = replay();

        List<String> unindexed = schema.tablesWithAUserColumn().stream()
                .filter(table -> !schema.leadingColumns(table).contains("user_id"))
                .sorted()
                .toList();

        assertThat(unindexed)
                .as("l'appartenenza sta dentro alla query in tutta l'applicazione: una tabella con"
                        + " user_id e nessun indice che parta da user_id fa leggere le righe di"
                        + " tutti gli atleti per restituire quelle di uno")
                .isEmpty();
    }

    // ---------------------------------------------------------------------------------------
    // Lo schema, ricostruito applicando le migrazioni nell'ordine in cui le applica Flyway.
    // ---------------------------------------------------------------------------------------

    /**
     * Cio' che serve sapere dello schema, e nient'altro: quali colonne referenziano, quali colonne
     * aprono un indice, e quali tabelle sono ancora vive.
     */
    private static final class Schema {
        private final Set<String> tables = new LinkedHashSet<>();
        private final Set<ForeignKey> foreignKeys = new LinkedHashSet<>();
        private final Set<String> userColumns = new LinkedHashSet<>();
        /** Nome dell'indice o del vincolo -> tabella e colonna di testa, per poterlo togliere. */
        private final Map<String, ForeignKey> indexes = new LinkedHashMap<>();
        private final Map<String, Set<String>> anonymousLeading = new HashMap<>();

        Set<String> leadingColumns(String table) {
            Set<String> columns = new HashSet<>(anonymousLeading.getOrDefault(table, Set.of()));
            indexes.values().stream()
                    .filter(index -> index.table().equals(table))
                    .forEach(index -> columns.add(index.column()));
            return columns;
        }

        List<String> tablesWithAUserColumn() {
            return userColumns.stream().filter(tables::contains).toList();
        }

        void dropTable(String table) {
            tables.remove(table);
            userColumns.remove(table);
            foreignKeys.removeIf(fk -> fk.table().equals(table));
            indexes.values().removeIf(index -> index.table().equals(table));
            anonymousLeading.remove(table);
        }
    }

    /**
     * Le istruzioni che contano, riconosciute dove stanno e applicate in ordine di documento.
     *
     * <p>Non spezza il file in istruzioni: dentro c'e' un corpo di funzione fra {@code $$} e ci
     * sono stringhe con dentro dei punti e virgola, e uno {@code split(";")} le taglierebbe a meta'.
     * Cerca le forme che gli servono e le ordina per posizione, che e' la stessa cosa senza il
     * pezzo fragile.
     */
    private static Schema replay() throws IOException {
        Schema schema = new Schema();
        for (Path file : migrationsInOrder()) {
            apply(schema, stripComments(Files.readString(file)));
        }
        assertThat(schema.tables).as("il test guarda nella cartella giusta").isNotEmpty();
        return schema;
    }

    private static final Pattern CREATE_TABLE =
            Pattern.compile("(?is)CREATE TABLE\\s+(?:IF NOT EXISTS\\s+)?(\\w+)\\s*\\(");
    private static final Pattern DROP_TABLE =
            Pattern.compile("(?is)DROP TABLE\\s+(?:IF EXISTS\\s+)?(\\w+)");
    private static final Pattern CREATE_INDEX = Pattern.compile(
            "(?is)CREATE\\s+(?:UNIQUE\\s+)?INDEX\\s+(?:CONCURRENTLY\\s+)?(?:IF NOT EXISTS\\s+)?"
                    + "(\\w+)\\s+ON\\s+(\\w+)\\s*\\(\\s*([^,)\\s]+)");
    private static final Pattern DROP_INDEX =
            Pattern.compile("(?is)DROP INDEX\\s+(?:IF EXISTS\\s+)?(\\w+)");
    private static final Pattern ADD_COLUMN = Pattern.compile(
            "(?is)ALTER TABLE\\s+(?:ONLY\\s+)?(\\w+)\\s+ADD COLUMN\\s+(?:IF NOT EXISTS\\s+)?"
                    + "(\\w+)\\s+[^;]*?(REFERENCES\\s+\\w+)?[;,]");
    private static final Pattern DROP_COLUMN = Pattern.compile(
            "(?is)ALTER TABLE\\s+(?:ONLY\\s+)?(\\w+)\\s+DROP COLUMN\\s+(?:IF EXISTS\\s+)?(\\w+)");
    private static final Pattern ADD_CONSTRAINT = Pattern.compile(
            "(?is)ALTER TABLE\\s+(?:ONLY\\s+)?(\\w+)\\s+ADD CONSTRAINT\\s+(\\w+)\\s+"
                    + "(?:PRIMARY KEY|UNIQUE)\\s*\\(\\s*([^,)\\s]+)");
    private static final Pattern DROP_CONSTRAINT = Pattern.compile(
            "(?is)ALTER TABLE\\s+(?:ONLY\\s+)?(\\w+)\\s+DROP CONSTRAINT\\s+(?:IF EXISTS\\s+)?(\\w+)");

    private static void apply(Schema schema, String sql) {
        record Step(int at, Runnable action) { }
        List<Step> steps = new ArrayList<>();

        for (Matcher m = CREATE_TABLE.matcher(sql); m.find(); ) {
            String table = m.group(1).toLowerCase();
            String body = bodyOf(sql, m.end() - 1);
            steps.add(new Step(m.start(), () -> createTable(schema, table, body)));
        }
        for (Matcher m = DROP_TABLE.matcher(sql); m.find(); ) {
            String table = m.group(1).toLowerCase();
            steps.add(new Step(m.start(), () -> schema.dropTable(table)));
        }
        for (Matcher m = CREATE_INDEX.matcher(sql); m.find(); ) {
            String name = m.group(1).toLowerCase();
            String table = m.group(2).toLowerCase();
            String column = leadingName(m.group(3));
            steps.add(new Step(m.start(), () -> schema.indexes.put(name, new ForeignKey(table, column))));
        }
        for (Matcher m = DROP_INDEX.matcher(sql); m.find(); ) {
            String name = m.group(1).toLowerCase();
            steps.add(new Step(m.start(), () -> schema.indexes.remove(name)));
        }
        for (Matcher m = ADD_CONSTRAINT.matcher(sql); m.find(); ) {
            String name = m.group(2).toLowerCase();
            String table = m.group(1).toLowerCase();
            String column = leadingName(m.group(3));
            steps.add(new Step(m.start(), () -> schema.indexes.put(name, new ForeignKey(table, column))));
        }
        for (Matcher m = DROP_CONSTRAINT.matcher(sql); m.find(); ) {
            String name = m.group(2).toLowerCase();
            steps.add(new Step(m.start(), () -> schema.indexes.remove(name)));
        }
        for (Matcher m = ADD_COLUMN.matcher(sql); m.find(); ) {
            String table = m.group(1).toLowerCase();
            String column = m.group(2).toLowerCase();
            boolean references = m.group(3) != null;
            steps.add(new Step(m.start(), () -> {
                if (references) {
                    schema.foreignKeys.add(new ForeignKey(table, column));
                }
                if (column.equals("user_id")) {
                    schema.userColumns.add(table);
                }
            }));
        }
        for (Matcher m = DROP_COLUMN.matcher(sql); m.find(); ) {
            String table = m.group(1).toLowerCase();
            String column = m.group(2).toLowerCase();
            steps.add(new Step(m.start(), () -> {
                schema.foreignKeys.remove(new ForeignKey(table, column));
                if (column.equals("user_id")) {
                    schema.userColumns.remove(table);
                }
            }));
        }

        steps.stream().sorted(Comparator.comparingInt(Step::at))
                .forEach(step -> step.action().run());
    }

    private static final Pattern COLUMN = Pattern.compile("(?m)^\\s*(\\w+)\\s+\\w[^\\n]*");
    /** Le parole con cui comincia un vincolo, che non sono nomi di colonna. */
    private static final Set<String> RESERVED =
            Set.of("constraint", "primary", "unique", "foreign", "check", "references", "exclude");

    /**
     * Una chiave esterna scritta in fondo alla tabella invece che sulla colonna — e che puo' avere
     * piu' di una colonna, come {@code FOREIGN KEY (user_id, activity_id)}. Conta la prima: e' la
     * sola che un indice debba aprire perche' il controllo di integrita' la trovi.
     */
    private static final Pattern TABLE_FK =
            Pattern.compile("(?is)FOREIGN KEY\\s*\\(\\s*([^,)\\s]+)");

    private static final Pattern TABLE_LEVEL = Pattern.compile(
            "(?is)(?:PRIMARY KEY|UNIQUE)\\s*\\(\\s*([^,)\\s]+)");

    /** Le colonne di una CREATE TABLE: quali referenziano, quali sono chiave o uniche da sole. */
    private static void createTable(Schema schema, String table, String body) {
        schema.tables.add(table);
        for (Matcher m = COLUMN.matcher(body); m.find(); ) {
            String column = m.group(1).toLowerCase();
            if (RESERVED.contains(column)) {
                continue;
            }
            String rest = m.group();
            if (rest.toUpperCase().contains("REFERENCES")) {
                schema.foreignKeys.add(new ForeignKey(table, column));
            }
            if (Pattern.compile("(?is)\\b(PRIMARY KEY|UNIQUE)\\b").matcher(rest).find()) {
                schema.anonymousLeading.computeIfAbsent(table, t -> new LinkedHashSet<>()).add(column);
            }
            if (column.equals("user_id")) {
                schema.userColumns.add(table);
            }
        }
        for (Matcher m = TABLE_FK.matcher(body); m.find(); ) {
            schema.foreignKeys.add(new ForeignKey(table, leadingName(m.group(1))));
        }
        // I vincoli scritti in fondo, con o senza nome: PRIMARY KEY (a, b), UNIQUE (a).
        for (Matcher m = TABLE_LEVEL.matcher(body); m.find(); ) {
            schema.anonymousLeading.computeIfAbsent(table, t -> new LinkedHashSet<>())
                    .add(leadingName(m.group(1)));
        }
    }

    /** Il corpo fra la parentesi aperta a {@code open} e la sua chiusa. */
    private static String bodyOf(String sql, int open) {
        int depth = 0;
        for (int i = open; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return sql.substring(open + 1, i);
                }
            }
        }
        return sql.substring(open + 1);
    }

    /** {@code lower(email)} apre un indice su un'espressione, non su una colonna: resta com'e'. */
    private static String leadingName(String raw) {
        return raw.trim().toLowerCase().replaceAll("[(\"]", "");
    }

    /**
     * Via i commenti prima di cercare qualunque cosa: qui dentro un commento spiega perche' una
     * colonna referenzia, e un setaccio ingenuo lo conterebbe come una dichiarazione.
     */
    private static String stripComments(String sql) {
        return sql.replaceAll("(?m)--[^\\n]*", "");
    }

    private static List<Path> migrationsInOrder() throws IOException {
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            return files.filter(path -> path.getFileName().toString().endsWith(".sql"))
                    .sorted(Comparator.comparingInt(EveryForeignKeyIsIndexedTest::version))
                    .toList();
        }
    }

    private static int version(Path path) {
        Matcher m = Pattern.compile("^V(\\d+)__").matcher(path.getFileName().toString());
        return m.find() ? Integer.parseInt(m.group(1)) : Integer.MAX_VALUE;
    }
}
