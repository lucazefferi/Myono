package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * {@code docs/prodotto/LIMITI.md} dice i limiti come sono nel codice, e li dice tutti.
 *
 * <p>Chiesto da Luca il 23/10: <i>«prepara un file con le due tabelle da mettere nel repo che deve essere aggiornato
 * quando si cambia qualcosa»</i>. La stessa sera la risposta in chat su quei limiti aveva tre imprecisioni (il limite al
 * minuto non vale per i commenti della home, il tetto di una risposta non è 700 dappertutto, il tetto in token
 * dell'applicazione conta anche embedding e controlli): una tabella scritta a mano e non confrontata invecchia nello
 * stesso modo.
 *
 * <p>Sono fatti sul sorgente - il valore di una costante, il valore di riserva di una proprietà, il nome di una funzione
 * nel registro - e si leggono dal sorgente. Tre controlli: ogni {@code `chiave = valore`} del documento è il valore del
 * codice; ogni limite di {@code application.properties} è nel documento; ogni funzione che chiama il modello compare
 * con il suo nome nel registro. E ogni classe che conta richieste con il {@code RateLimiter} è nel documento, o legge il
 * suo limite da una proprietà che c'è.
 *
 * <p>E la colonna «Produzione» dal 23/10 (DA-FARE §44): i valori di produzione non sono più variabili su Railway ma
 * {@code application-prod.properties}, e si leggono come li legge la produzione - Spring Boot con il profilo
 * {@code prod} - perché una chiave scritta male in quel file non cambia niente, e il testo del file lo direbbe giusto.
 */
class TheLimitsPageIsCurrentTest {

    private static final Path PAGE = Path.of("docs/prodotto/LIMITI.md");
    private static final Path PROPERTIES = Path.of("src/main/resources/application.properties");
    private static final Path MAIN = Path.of("src/main/java");

    /**
     * {@code `chiave = valore`}: una proprietà ({@code app.…}, {@code server.tomcat.…}, {@code spring.servlet.multipart.…})
     * o una costante ({@code Classe.COSTANTE}). Il valore di una proprietà di Spring può avere la sua unità, come nel file:
     * {@code 20s}, {@code 48MB}; e i decimali di un tetto in euro, {@code 0.20} (22/11, lotto 4).
     */
    private static final Pattern SOURCE = Pattern.compile("`([A-Za-z][\\w.\\-]*) = ([0-9][0-9_]*(?:\\.[0-9]+)?(?:[A-Za-z]+)?)`");

    /**
     * Le proprietà che sono limiti del server, oltre a quelle {@code app.}: il connettore di Tomcat e le misure del
     * multipart (14/11, «uno solo non riempie lo spool, non tiene le connessioni»). Fino ad allora la pagina non le
     * nominava, e chi abbassava {@code server.tomcat.max-connections} lo faceva senza una riga qui.
     */
    private static final Pattern SERVER_LIMIT =
            Pattern.compile("server\\.tomcat\\.[\\w-]+|spring\\.servlet\\.multipart\\.max-[\\w-]+");

    @Test
    @DisplayName("ogni valore scritto nella pagina dei limiti e' quello del codice")
    void everyValueIsTheCodes() throws IOException {
        String page = read(PAGE);
        Map<String, String> properties = properties();
        List<String> wrong = new ArrayList<>();
        int checked = 0;
        Matcher source = SOURCE.matcher(page);
        while (source.find()) {
            String name = source.group(1);
            String written = source.group(2).replace("_", "");
            String actual = isProperty(name) ? properties.get(name) : constant(name);
            if (actual == null) {
                wrong.add(name + ": non c'e' nel codice");
            } else if (!actual.equals(written)) {
                wrong.add(name + ": la pagina dice " + written + ", il codice " + actual);
            }
            checked++;
        }
        assertThat(checked).as("i valori della pagina si trovano davvero").isGreaterThanOrEqualTo(30);
        assertThat(wrong).as("docs/prodotto/LIMITI.md da aggiornare").isEmpty();
    }

    @Test
    @DisplayName("ogni limite di application.properties e' nella pagina")
    void everyLimitIsOnThePage() throws IOException {
        String page = read(PAGE);
        List<String> missing = properties().keySet().stream()
                .filter(key -> key.startsWith("app.ratelimit.")
                        || key.matches("app\\.ai\\.((free|pro|premium)\\.)?((daily|weekly|monthly)-[\\w-]+-cap|max-[\\w-]+)")
                        || key.startsWith("app.ai.month-usd.")
                        || SERVER_LIMIT.matcher(key).matches())
                .filter(key -> !page.contains("`" + key + " = "))
                .toList();
        assertThat(missing).as("limiti nuovi da scrivere in docs/prodotto/LIMITI.md").isEmpty();
    }

    @Test
    @DisplayName("ogni funzione che chiama il modello e' nella pagina, con il suo nome nel registro")
    void everyModelCallIsOnThePage() throws IOException {
        String page = read(PAGE);
        Map<String, String> found = new TreeMap<>();
        Map<Pattern, String> callers = Map.of(
                Pattern.compile("budget\\.reserve\\(userId, \"([a-z-]+)\""), "",
                Pattern.compile("budget\\.reserveService\\(userId, \"([a-z-]+)\""), "service:",
                Pattern.compile("budget\\.reserveNoteRead\\(userId, \"([a-z-]+)\""), "notes:",
                Pattern.compile("budget\\.reservePhoto\\(userId, AiBudgetGuard\\.PHOTO_PREFIX \\+ \"([a-z-]+)\""), "photo:",
                Pattern.compile("budget\\.recordCall\\(userId, AiBudgetGuard\\.UNCAPPED_PREFIX \\+ \"([a-z-]+)\""), "embed:",
                // Le foto delle schede passano il nome a un metodo di casa, e il tracker lo passa all'OneShotCoach.
                Pattern.compile("call\\(userId, [^;]*?\"([a-z]+-scan)\"\\)"), "photo:",
                Pattern.compile("ask\\(userId, \"([a-z]+-[a-z-]+)\""), "");
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String code = read(file);
                for (var caller : callers.entrySet()) {
                    Matcher call = caller.getKey().matcher(code);
                    while (call.find()) {
                        found.put(caller.getValue() + call.group(1), file.getFileName().toString());
                    }
                }
            }
        }
        // Quelle che il nome lo prendono da una costante.
        found.put("embed:form", "AiBudgetGuard.FORM_NOTE");
        found.put("embed:edit", "AiBudgetGuard.EDITED_NOTE");
        assertThat(found).as("le chiamate al modello si trovano davvero").hasSizeGreaterThanOrEqualTo(15);
        List<String> missing = found.entrySet().stream()
                .filter(call -> !page.contains("`" + call.getKey() + "`"))
                .map(call -> call.getKey() + " (" + call.getValue() + ")")
                .toList();
        assertThat(missing).as("funzioni del modello da scrivere in docs/prodotto/LIMITI.md").isEmpty();
    }

    /** The readers that keep the name of their lane in a constant: until 28/12 the test above did not see them. */
    @Test
    @DisplayName("e anche quelle che il nome nel registro lo tengono in una costante FEATURE")
    void everyLaneInAConstantIsOnThePage() throws IOException {
        String page = read(PAGE);
        Pattern lane = Pattern.compile("static final String FEATURE = \"([a-z-]+)\"");
        List<String> missing = new ArrayList<>();
        int found = 0;
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                Matcher constant = lane.matcher(read(file));
                while (constant.find()) {
                    found++;
                    if (!Pattern.compile("`(?:[a-z]+:)?" + constant.group(1) + "`").matcher(page).find()) {
                        missing.add(constant.group(1) + " (" + file.getFileName() + ")");
                    }
                }
            }
        }
        assertThat(found).as("le costanti si trovano davvero").isGreaterThanOrEqualTo(5);
        assertThat(missing).as("funzioni del modello da scrivere in docs/prodotto/LIMITI.md").isEmpty();
    }

    @Test
    @DisplayName("ogni classe che conta richieste ha il suo limite nella pagina")
    void everyCounterIsOnThePage() throws IOException {
        String page = read(PAGE);
        List<String> missing = new ArrayList<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String code = read(file);
                String name = file.getFileName().toString().replace(".java", "");
                if (!code.contains(".tryConsume") || name.endsWith("RateLimiter")) {
                    continue;
                }
                boolean byProperty = Pattern.compile("Value\\(\"\\$\\{(app\\.(ratelimit|ai)\\.[\\w-]+)")
                        .matcher(code).results().anyMatch(key -> page.contains("`" + key.group(1) + " = "));
                if (!byProperty && !page.contains("`" + name + ".")) {
                    missing.add(name);
                }
            }
        }
        assertThat(missing).as("contatori da scrivere in docs/prodotto/LIMITI.md").isEmpty();
    }

    /**
     * Un semaforo è un tetto come un contatore (14/11): quante decodifiche di foto, quante ricerche della settimana, quanti
     * KB nello spool insieme. Ognuno ha il suo numero nella pagina, scritto come costante o come proprietà.
     */
    @Test
    @DisplayName("ogni semaforo del codice ha il suo numero nella pagina")
    void everySemaphoreIsOnThePage() throws IOException {
        String page = read(PAGE);
        List<String> missing = new ArrayList<>();
        int seen = 0;
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String code = withoutComments(read(file));
                String name = file.getFileName().toString().replace(".java", "");
                for (String permits : semaphoresIn(code)) {
                    seen++;
                    String problem = semaphoreProblem(name, permits, code, page);
                    if (problem != null) {
                        missing.add(problem);
                    }
                }
            }
        }
        assertThat(seen).as("i semafori si trovano davvero").isGreaterThanOrEqualTo(2);
        assertThat(missing).as("semafori da scrivere in docs/prodotto/LIMITI.md").isEmpty();
    }

    @Test
    @DisplayName("la ricerca dei semafori vede ogni grafia, e non i commenti")
    void theSemaphoreGuardSeesEverySpelling() {
        String code = """
                private final Semaphore a = new Semaphore(SLOTS);
                private final Semaphore b = new java.util.concurrent.Semaphore( Other.KB , true);
                this.c = new Semaphore(maxConcurrentCalls);
                Semaphore d = new Semaphore(3);
                // new Semaphore(IN_A_COMMENT)
                /* new Semaphore(IN_A_BLOCK) */ String path = "/css/**";
                String after = "dopo la stringa"; Semaphore e = new Semaphore(LAST, true);
                """;
        assertThat(semaphoresIn(withoutComments(code)))
                .containsExactly("SLOTS", "Other.KB", "maxConcurrentCalls", "3", "LAST");
        assertThat(semaphoreProblem("X", "3", "", "")).as("un numero nella chiamata non ha un nome da cercare")
                .isNotNull();
        assertThat(semaphoreProblem("X", "SLOTS", "", "`X.SLOTS = 2`")).isNull();
        assertThat(semaphoreProblem("X", "SLOTS", "", "`Y.SLOTS = 2`")).isNotNull();
        assertThat(semaphoreProblem("X", "Other.KB", "", "`Other.KB = 1`")).isNull();
        assertThat(semaphoreProblem("X", "n", "@Value(\"${app.ai.max-x:3}\") int n", "`app.ai.max-x = 3`")).isNull();
        assertThat(semaphoreProblem("X", "n", "int n", "")).isNotNull();
    }

    @Test
    @DisplayName("la colonna «Produzione» dice i valori che la produzione legge")
    void theProductionColumnIsWhatProductionReads() throws IOException {
        ConfigurableEnvironment production = ProductionSettings.environment();
        List<String> wrong = new ArrayList<>();
        int checked = 0;
        boolean underProduction = false;
        for (String line : read(PAGE).split("\n")) {
            if (!line.startsWith("|")) {
                underProduction = false;
                continue;
            }
            List<String> cells = List.of(line.substring(1, line.lastIndexOf('|')).split("\\|"));
            String last = cells.getLast().strip();
            if (last.equals("Produzione")) {
                underProduction = true;
                continue;
            }
            if (!underProduction) {
                continue;
            }
            List<String> expected = new ArrayList<>();
            Matcher source = SOURCE.matcher(String.join("|", cells.subList(0, cells.size() - 1)));
            while (source.find()) {
                String name = source.group(1);
                // «20s» nel file, «20 s» nella colonna: il numero, senza l'unità che la riga dice a parole.
                expected.add(isProperty(name) ? withoutUnit(production.getProperty(name)) : constant(name));
            }
            if (expected.isEmpty()) {
                continue;
            }
            // «**10.000.000** (dal 24/09)», «30%», «10 / 20», «0,20 €»: i numeri fuori dalle parentesi, senza i punti delle
            // migliaia, con la virgola dei decimali che diventa il punto del file.
            List<String> written = Pattern.compile("\\d+(?:\\.\\d{3})*(?:,\\d+)?")
                    .matcher(last.replaceAll("\\([^)]*\\)", ""))
                    .results().map(number -> number.group().replace(".", "").replace(",", ".")).toList();
            if (!written.equals(expected)) {
                wrong.add(cells.getFirst().strip() + ": la pagina dice " + written + ", la produzione " + expected);
            }
            checked++;
        }
        assertThat(checked).as("le righe con la colonna «Produzione» si trovano davvero").isGreaterThanOrEqualTo(30);
        assertThat(wrong).as("colonna «Produzione» di docs/prodotto/LIMITI.md da aggiornare").isEmpty();
    }

    /** Il primo argomento di ogni {@code new Semaphore(…)}: il numero dei permessi, come è scritto. */
    static List<String> semaphoresIn(String code) {
        return Pattern.compile("new\\s+(?:java\\.util\\.concurrent\\.)?Semaphore\\(\\s*([^,)]+?)\\s*[,)]")
                .matcher(code).results().map(found -> found.group(1)).toList();
    }

    /**
     * Perché un semaforo non è nella pagina, o null se c'è. Una costante ({@code NOME} della classe, o
     * {@code Classe.NOME}) si scrive {@code `Classe.NOME = n`}; un valore che arriva da una proprietà si scrive con la
     * proprietà; un numero dentro la chiamata non si può cercare, e prende un nome.
     */
    static String semaphoreProblem(String type, String permits, String code, String page) {
        if (permits.matches("[0-9_]+")) {
            return type + ": new Semaphore(" + permits + ") - un numero senza nome, che la pagina non sa cercare";
        }
        if (permits.matches("([A-Z]\\w*\\.)?[A-Z][A-Z0-9_]*")) {
            String qualified = permits.contains(".") ? permits : type + "." + permits;
            return page.contains("`" + qualified + " = ") ? null : qualified;
        }
        boolean byProperty = Pattern.compile("Value\\(\"\\$\\{(app\\.[\\w.-]+)").matcher(code).results()
                .anyMatch(key -> page.contains("`" + key.group(1) + " = "));
        return byProperty ? null : type + ": new Semaphore(" + permits + ") senza la sua proprietà nella pagina";
    }

    /**
     * Il codice senza i commenti, con le stringhe lasciate come sono: {@code "/css/**"} apre un commento solo per chi non
     * guarda le virgolette ({@code src/test/CLAUDE.md}). Un blocco di testo è tre stringhe vuote di fila, e il suo
     * contenuto resta: a questa prova basta.
     */
    static String withoutComments(String code) {
        StringBuilder kept = new StringBuilder(code.length());
        int i = 0;
        while (i < code.length()) {
            char c = code.charAt(i);
            if (c == '"' || c == '\'') {
                int end = i + 1;
                while (end < code.length() && code.charAt(end) != c && code.charAt(end) != '\n') {
                    end += code.charAt(end) == '\\' ? 2 : 1;
                }
                end = Math.min(code.length() - 1, end);
                kept.append(code, i, end + 1);
                i = end + 1;
            } else if (code.startsWith("//", i)) {
                int end = code.indexOf('\n', i);
                i = end < 0 ? code.length() : end;
            } else if (code.startsWith("/*", i)) {
                int end = code.indexOf("*/", i + 2);
                i = end < 0 ? code.length() : end + 2;
            } else {
                kept.append(c);
                i++;
            }
        }
        return kept.toString();
    }

    private static boolean isProperty(String name) {
        return name.startsWith("app.") || name.startsWith("server.") || name.startsWith("spring.");
    }

    private static String withoutUnit(String value) {
        return value == null ? null : value.replaceAll("[A-Za-z]+$", "");
    }

    /** Le proprieta' con il loro valore di riserva: {@code ${VARIABILE:valore}} da' il valore. */
    private static Map<String, String> properties() throws IOException {
        Map<String, String> values = new TreeMap<>();
        for (String line : read(PROPERTIES).split("\n")) {
            Matcher entry = Pattern.compile("^((?:app\\.|server\\.tomcat\\.|spring\\.servlet\\.multipart\\.)[\\w.\\-]+)=(.*)$")
                    .matcher(line.strip());
            if (!entry.matches()) {
                continue;
            }
            String value = entry.group(2).strip();
            Matcher fallback = Pattern.compile("^\\$\\{[A-Z_]+:([^${}]*)}$").matcher(value);
            values.put(entry.group(1), fallback.matches() ? fallback.group(1) : value);
        }
        return values;
    }

    /** {@code Classe.COSTANTE}: il numero assegnato alla costante nel suo file, o null. */
    private static String constant(String name) throws IOException {
        int dot = name.lastIndexOf('.');
        String type = name.substring(0, dot);
        String field = name.substring(dot + 1);
        try (Stream<Path> files = Files.walk(MAIN)) {
            Path file = files.filter(f -> f.getFileName().toString().equals(type + ".java")).findFirst().orElse(null);
            if (file == null) {
                return null;
            }
            Matcher value = Pattern.compile("\\b" + Pattern.quote(field) + "\\s*=\\s*([0-9][0-9_]*)\\s*;")
                    .matcher(read(file));
            return value.find() ? value.group(1).replace("_", "") : null;
        }
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
