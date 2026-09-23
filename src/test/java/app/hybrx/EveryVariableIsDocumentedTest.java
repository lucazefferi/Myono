package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni variabile d'ambiente che l'applicazione legge è scritta dove un operatore la cerca.
 *
 * <p><b>Scan S-036.</b> Ventisei variabili lette da {@code application.properties} mancavano da
 * {@code .env.example}, e cinque da {@code OPERAZIONI.md} - tre di quelle impostate su Railway fra
 * queste. Una variabile che nessun documento nomina è una manopola che solo chi ha letto il codice sa
 * che esiste, e il giorno che serve si cerca nel posto sbagliato.
 *
 * <p>Un fatto sui file, e leggere i file è il modo giusto di guardarlo: i nomi fra {@code ${...}}
 * in {@code application.properties} contro quelli scritti negli altri due, con i confini di parola
 * (un nome dentro a un nome più lungo non conta). E il rovescio per {@code .env.example}: una riga
 * che nessuno legge è una manopola che gira e non fa niente.
 */
class EveryVariableIsDocumentedTest {

    private static final Pattern READ = Pattern.compile("\\$\\{([A-Z][A-Z0-9_]*)");
    private static final Pattern LISTED = Pattern.compile("(?m)^#? ?([A-Z][A-Z0-9_]+)=");

    private static Set<String> readByTheApplication() throws IOException {
        Set<String> names = new TreeSet<>();
        Matcher found = READ.matcher(read("src/main/resources/application.properties"));
        while (found.find()) {
            names.add(found.group(1));
        }
        return names;
    }

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    private static boolean names(String text, String variable) {
        return Pattern.compile("\\b" + variable + "\\b").matcher(text).find();
    }

    @Test
    @DisplayName("ogni variabile letta è in .env.example")
    void everyVariableIsInTheExample() throws IOException {
        String example = read(".env.example");
        assertThat(readByTheApplication())
                .as("aggiungile a .env.example, anche commentate, con una riga che dice cosa fanno")
                .allMatch(variable -> names(example, variable));
    }

    @Test
    @DisplayName("ogni variabile letta è in OPERAZIONI.md")
    void everyVariableIsInTheOperatorGuide() throws IOException {
        String guide = read("OPERAZIONI.md");
        Set<String> missing = new TreeSet<>(readByTheApplication());
        missing.removeIf(variable -> names(guide, variable));
        assertThat(missing).as("mancano da OPERAZIONI.md").isEmpty();
    }

    @Test
    @DisplayName("ogni riga di .env.example è una variabile che qualcuno legge")
    void nothingInTheExampleIsDead() throws IOException {
        Set<String> listed = new TreeSet<>();
        Matcher found = LISTED.matcher(read(".env.example"));
        while (found.find()) {
            listed.add(found.group(1));
        }
        listed.removeAll(readByTheApplication());
        assertThat(listed).as("in .env.example ma non lette da application.properties").isEmpty();
    }
}
