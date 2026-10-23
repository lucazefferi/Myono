package app.hybrx;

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
import org.springframework.boot.bootstrap.DefaultBootstrapContext;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.DefaultResourceLoader;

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

    /** {@code `chiave = valore`}: una proprietà ({@code app.…}) o una costante ({@code Classe.COSTANTE}). */
    private static final Pattern SOURCE = Pattern.compile("`([A-Za-z][\\w.\\-]*) = ([0-9][0-9_]*)`");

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
            String actual = name.startsWith("app.") ? properties.get(name) : constant(name);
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
                        || key.matches("app\\.ai\\.(daily-[\\w-]+-cap|max-[\\w-]+)"))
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
        // Le due che il nome lo prendono da una costante.
        found.put("embed:form", "AiBudgetGuard.FORM_NOTE");
        found.put("advice:effectiveness", "WorkoutEffectivenessService.FEATURE");
        assertThat(found).as("le chiamate al modello si trovano davvero").hasSizeGreaterThanOrEqualTo(15);
        List<String> missing = found.entrySet().stream()
                .filter(call -> !page.contains("`" + call.getKey() + "`"))
                .map(call -> call.getKey() + " (" + call.getValue() + ")")
                .toList();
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

    @Test
    @DisplayName("la colonna «Produzione» dice i valori che la produzione legge")
    void theProductionColumnIsWhatProductionReads() throws IOException {
        ConfigurableEnvironment production = production();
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
                expected.add(name.startsWith("app.") ? production.getProperty(name) : constant(name));
            }
            if (expected.isEmpty()) {
                continue;
            }
            // «**10.000.000** (dal 24/09)», «30%», «10 / 20»: i numeri fuori dalle parentesi, senza i punti delle migliaia.
            List<String> written = Pattern.compile("\\d+(?:\\.\\d{3})*")
                    .matcher(last.replaceAll("\\([^)]*\\)", ""))
                    .results().map(number -> number.group().replace(".", "")).toList();
            if (!written.equals(expected)) {
                wrong.add(cells.getFirst().strip() + ": la pagina dice " + written + ", la produzione " + expected);
            }
            checked++;
        }
        assertThat(checked).as("le righe con la colonna «Produzione» si trovano davvero").isGreaterThanOrEqualTo(30);
        assertThat(wrong).as("colonna «Produzione» di docs/prodotto/LIMITI.md da aggiornare").isEmpty();
    }

    /**
     * L'ambiente della produzione: {@code application.properties} e {@code application-prod.properties} caricati da
     * Spring Boot con il profilo {@code prod}, come nel {@code Dockerfile}. Senza le variabili e le proprietà di
     * sistema di questa macchina: in produzione i limiti non vengono da lì.
     */
    private static ConfigurableEnvironment production() {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        ConfigDataEnvironmentPostProcessor.applyTo(
                environment, new DefaultResourceLoader(), new DefaultBootstrapContext(), "prod");
        return environment;
    }

    /** Le proprieta' con il loro valore di riserva: {@code ${VARIABILE:valore}} da' il valore. */
    private static Map<String, String> properties() throws IOException {
        Map<String, String> values = new TreeMap<>();
        for (String line : read(PROPERTIES).split("\n")) {
            Matcher entry = Pattern.compile("^(app\\.[\\w.\\-]+)=(.*)$").matcher(line.strip());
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
