package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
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
 * Cancellare l'account cancella tutto, e «tutto» vuol dire ogni tabella.
 *
 * <p>La promessa è scritta nell'informativa e la fa il database, non il codice: ogni tabella che
 * tiene qualcosa di un atleta cade per {@code ON DELETE CASCADE} da {@code users}, quindi nessun
 * percorso può dimenticarsene. È una garanzia forte proprio perché non dipende da chi scrive la
 * prossima riga di Java.
 *
 * <p>Ma <b>vale solo finché la tabella nuova ha la cascata</b>. Una tabella con un {@code user_id}
 * e senza chiave esterna non si cancella e non lo dice: nessun errore, nessun rosso, e la scoperta
 * arriva il giorno in cui qualcuno chiede «ma i miei dati sono stati davvero cancellati?».
 *
 * <p>Quindi si conta qui, ricostruendo il grafo dalle migrazioni: per ogni tabella viva, esiste una
 * catena di cascate che arriva a {@code users}? Se no, deve stare nell'elenco qui sotto <b>con
 * scritto chi la cancella e perché non c'è una cascata</b>. Nessuna terza possibilità.
 *
 * <p>È una scansione del testo, cioè lo strumento giusto: quali vincoli le migrazioni dichiarano è
 * un fatto sul sorgente. Che la cancellazione funzioni <i>davvero</i> lo dice solo un database
 * vero, e lo dice {@code ThePasswordDeletesEverythingIT} (scan, giro 3, S-177: fino al 24/09 qui
 * c'era scritto che esisteva, e non esisteva); questa impedisce che la prossima tabella nasca senza la
 * sua via d'uscita.
 */
public class EveryTableGoesWithTheAccountTest {

    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");

    /**
     * Le tabelle che non cadono per cascata, e chi le cancella al posto sua.
     *
     * <p>Scritto a mano, e una riga qui è una decisione: ogni voce dice perché la cascata non c'è.
     */
    private static final Map<String, String> CLEARED_BY_HAND = Map.of(
            // Ha lo username e non l'id: è la tabella di Spring Security.
            "persistent_logins", "UserService.deleteAccount, per email",
            // Il catalogo degli esercizi (V138): lo stesso per tutti, lo riempie l'avvio, e non si cancella mai.
            "exercise_catalog", "niente di personale: il catalogo degli esercizi, uguale per tutti",
            // Il numero della versione accanto al logo (V202, 04/11): una riga per rilascio del sito, di nessun atleta.
            "app_releases", "niente di personale: una riga per ogni versione del sito che parte",
            // La prova degli accordi del test (V214, 07/11): ON DELETE SET NULL di proposito, perché resti dopo l'account
            // (Luca: «devono rimanere anche a noi disponibili per tutelarci»); la toglie la pulizia dieci anni dopo.
            "agreements", "TesterAgreements.purgeOld, dieci anni dopo l'accettazione",
            // I contatori della pagina «App» (V246): per funzione e giorno, senza chi. Li toglie la notte a novanta giorni.
            "feature_uses", "niente di personale: contatori senza chi, FeatureUses.purgeAtNight a novanta giorni",
            // La spesa del modello di ogni giorno (V270, 01/12, la pagina «Costi»): somme di tutta l'app, senza chi.
            "ai_cost_days", "niente di personale: una riga al giorno di tutta l'app, che non si cancella",
            // Gli account attivati da soli, giorno per giorno (V311, 31/12): un numero, senza chi.
            "signup_days", "niente di personale: una riga al giorno di tutta l'app, che non si cancella");

    @Test
    @DisplayName("ogni tabella cade con l'account, o è nell'elenco di chi la cancella a mano")
    void nothingSurvivesTheAccount() throws IOException {
        Map<String, List<Link>> graph = foreignKeys();
        List<String> orphans = new ArrayList<>();

        for (String table : liveTables()) {
            if (table.equals("users") || CLEARED_BY_HAND.containsKey(table)) {
                continue;
            }
            if (!cascadesToUsers(table, graph, new LinkedHashSet<>())) {
                orphans.add(table);
            }
        }

        assertThat(orphans)
                .as("una tabella senza cascata verso users non si cancella e non lo dice: nessun"
                        + " errore, nessun rosso, e la scoperta arriva quando qualcuno chiede se i"
                        + " suoi dati sono stati davvero cancellati. O le si dà ON DELETE CASCADE,"
                        + " o entra in CLEARED_BY_HAND con scritto chi la svuota.")
                .isEmpty();
    }

    /** E l'elenco scritto a mano non tiene in vita nomi che non esistono più. */
    @Test
    @DisplayName("la prova vede una chiave aggiunta con la colonna e una aggiunta come vincolo")
    void theGuardSeesBothWaysOfAddingAKey() {
        for (String sql : List.of(
                "ALTER TABLE t ADD COLUMN owner UUID REFERENCES users(id) ON DELETE CASCADE;",
                "ALTER TABLE t\n    ADD CONSTRAINT fk_t_owner\n    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;")) {
            Matcher m = ADDED_REFERENCE.matcher(sql);
            assertThat(m.find()).as(sql).isTrue();
            assertThat(m.group(2)).isEqualTo("users");
            assertThat(m.group(3)).containsIgnoringCase("ON DELETE CASCADE");
        }
    }

    @Test
    @DisplayName("e l'elenco a mano nomina solo tabelle vive")
    void theHandWrittenListStaysHonest() throws IOException {
        Set<String> live = liveTables();

        assertThat(CLEARED_BY_HAND.keySet())
                .as("una riga che nomina una tabella cancellata è una spiegazione per qualcosa che"
                        + " non c'è, e la prossima persona la legge come se valesse")
                .allSatisfy(table -> assertThat(live).contains(table));
    }

    // ---------------------------------------------------------------------------------------

    /**
     * Le tabelle vive con una chiave diretta verso {@code users}, in qualunque forma sia scritta.
     *
     * <p>Serve anche ad {@code AccountResetTest}, che aveva un lettore suo delle stesse migrazioni e
     * non vedeva la chiave aggiunta come vincolo (scan, giro 3, S-189): due lettori dello stesso
     * schema sono due modi di sbagliarlo, e se ne corregge uno solo.
     */
    public static List<String> directlyUnderUsers() {
        try {
            Set<String> live = liveTables();
            return foreignKeys().entrySet().stream()
                    .filter(entry -> live.contains(entry.getKey()))
                    .filter(entry -> entry.getValue().stream().anyMatch(l -> l.references().equals("users")))
                    .map(Map.Entry::getKey)
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("Le migrazioni non si leggono: " + MIGRATIONS, e);
        }
    }

    private record Link(String references, boolean cascades) { }

    private static boolean cascadesToUsers(String table, Map<String, List<Link>> graph,
            Set<String> visiting) {
        if (table.equals("users")) {
            return true;
        }
        if (!visiting.add(table)) {
            return false;
        }
        return graph.getOrDefault(table, List.of()).stream()
                .filter(Link::cascades)
                .anyMatch(link -> cascadesToUsers(link.references(), graph, visiting));
    }

    private static final Pattern CREATE_TABLE =
            Pattern.compile("(?is)CREATE TABLE(?: IF NOT EXISTS)?\\s+(\\w+)\\s*\\(");
    private static final Pattern DROP_TABLE =
            Pattern.compile("(?is)DROP TABLE(?: IF EXISTS)?\\s+(\\w+)");
    private static final Pattern REFERENCES = Pattern.compile("(?is)REFERENCES\\s+(\\w+)");
    /**
     * Una chiave aggiunta dopo: con la colonna ({@code ADD COLUMN ... REFERENCES}) o da sola, come
     * vincolo ({@code ADD CONSTRAINT x FOREIGN KEY (...) REFERENCES}). La seconda forma la prova non
     * la vedeva, e la V91 la usa: {@code health_request_limits} risultava senza cascata, ed era
     * nell'elenco a mano con una DELETE ridondante e la frase «nessuna chiave esterna» (giro 3).
     */
    static final Pattern ADDED_REFERENCE = Pattern.compile(
            "(?is)ALTER TABLE\\s+(\\w+)\\s+ADD (?:COLUMN\\s+(?:IF NOT EXISTS\\s+)?\\w+"
                    + "|CONSTRAINT\\s+\\w+\\s+FOREIGN KEY)[^;]*?REFERENCES\\s+(\\w+)([^;]*)");

    private static Set<String> liveTables() throws IOException {
        Set<String> live = new LinkedHashSet<>();
        for (Path file : migrationsInOrder()) {
            String sql = stripComments(Files.readString(file));
            for (Matcher m = CREATE_TABLE.matcher(sql); m.find(); ) {
                live.add(m.group(1).toLowerCase());
            }
            for (Matcher m = DROP_TABLE.matcher(sql); m.find(); ) {
                live.remove(m.group(1).toLowerCase());
            }
        }
        assertThat(live).as("il test guarda nella cartella giusta").isNotEmpty();
        return live;
    }

    private static Map<String, List<Link>> foreignKeys() throws IOException {
        Map<String, List<Link>> graph = new LinkedHashMap<>();
        for (Path file : migrationsInOrder()) {
            String sql = stripComments(Files.readString(file));
            for (Matcher m = CREATE_TABLE.matcher(sql); m.find(); ) {
                String table = m.group(1).toLowerCase();
                // Spezzato alle virgole di PRIMO LIVELLO e non riga per riga: un vincolo composto
                // si scrive su tre righe - `CONSTRAINT x` / `FOREIGN KEY (a, b)` / `REFERENCES t(a,
                // b) ON DELETE CASCADE` - e una regex ancorata alla riga non lo vede. Ha dichiarato
                // orfana `activity_sources`, che la cascata ce l'ha eccome.
                for (String item : itemsOf(parenthesised(sql, m.end() - 1))) {
                    Matcher r = REFERENCES.matcher(item);
                    if (r.find()) {
                        graph.computeIfAbsent(table, t -> new ArrayList<>()).add(new Link(
                                r.group(1).toLowerCase(),
                                item.toUpperCase().contains("ON DELETE CASCADE")));
                    }
                }
            }
            for (Matcher m = ADDED_REFERENCE.matcher(sql); m.find(); ) {
                graph.computeIfAbsent(m.group(1).toLowerCase(), t -> new ArrayList<>()).add(new Link(
                        m.group(2).toLowerCase(),
                        m.group(3).toUpperCase().contains("ON DELETE CASCADE")));
            }
        }
        return graph;
    }

    /** Le definizioni di una CREATE TABLE: separate dalle virgole che non stanno dentro a parentesi. */
    private static List<String> itemsOf(String body) {
        List<String> items = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int depth = 0;
        for (char c : body.toCharArray()) {
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            }
            if (c == ',' && depth == 0) {
                items.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        items.add(current.toString());
        return items;
    }

    /** Il contenuto fra la parentesi aperta a {@code open} e la sua chiusa. */
    private static String parenthesised(String sql, int open) {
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

    /** Un commento che spiega una cascata non è una cascata. */
    private static String stripComments(String sql) {
        return sql.replaceAll("(?m)--[^\\n]*", "");
    }

    private static List<Path> migrationsInOrder() throws IOException {
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            return files.filter(path -> path.toString().endsWith(".sql"))
                    .sorted(Comparator.comparingInt(EveryTableGoesWithTheAccountTest::version))
                    .toList();
        }
    }

    private static int version(Path path) {
        Matcher m = Pattern.compile("^V(\\d+)__").matcher(path.getFileName().toString());
        return m.find() ? Integer.parseInt(m.group(1)) : Integer.MAX_VALUE;
    }
}
