package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il {@code CLAUDE.md} in radice resta corto, e la sua mappa dice il vero.
 *
 * <p>Deciso il 24/09: il file era arrivato a 962 righe, e Claude Code lo carica per intero a ogni
 * sessione - la trappola di Thymeleaf pesava quanto la regola sui segreti anche mentre si scriveva
 * una migrazione. Le regole di una parte del codice sono passate nel {@code CLAUDE.md} della sua
 * cartella, che si carica lavorando lì, e le procedure nelle skill. Questa prova tiene le tre cose
 * che fanno funzionare la divisione: la radice sotto le 250 righe, ogni {@code CLAUDE.md} e ogni
 * skill nominati dalla mappa (una regola che nessuno sa dove sta, per chi la cerca non c'è), e ogni
 * skill con il nome e la descrizione che Claude Code legge per decidere quando caricarla.
 */
class TheRootRulesStayShortTest {

    private static final Path ROOT_RULES = Path.of("CLAUDE.md");
    private static final int MOST_LINES = 250;
    private static final Path SKILLS = Path.of(".claude/skills");
    private static final Set<String> NOT_OURS = Set.of(".git", "node_modules", "target", "build",
            ".gradle", "Pods", ".idea");

    @Test
    @DisplayName("il CLAUDE.md in radice resta sotto le 250 righe")
    void theRootStaysShort() {
        long lines = read(ROOT_RULES).lines().count();
        assertThat(lines)
                .as("il CLAUDE.md in radice ha %d righe: una regola che morde in una cartella sola va"
                        + " nel CLAUDE.md di quella cartella, una procedura in una skill", lines)
                .isLessThanOrEqualTo(MOST_LINES);
    }

    @Test
    @DisplayName("ogni CLAUDE.md delle cartelle è nella mappa, e ogni file della mappa esiste")
    void everyRulesFileIsOnTheMap() throws IOException {
        String root = read(ROOT_RULES);
        List<String> unmapped = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("."))) {
            files.filter(path -> path.getFileName().toString().equals("CLAUDE.md"))
                    .filter(path -> path.getNameCount() > 2)
                    .filter(path -> NOT_OURS.stream().noneMatch(
                            skip -> path.toString().contains("/" + skip + "/")))
                    // The temporary copies of the repository Claude Code's agents work in.
                    .filter(path -> !path.toString().replace('\\', '/').contains("/.claude/worktrees/"))
                    .map(path -> Path.of(".").relativize(path).toString().replace('\\', '/'))
                    .filter(name -> !root.contains("`" + name + "`"))
                    .forEach(unmapped::add);
        }
        assertThat(unmapped).as("CLAUDE.md che la mappa in radice non nomina").isEmpty();

        List<String> ghosts = new ArrayList<>();
        Matcher mapped = Pattern.compile("`([\\w./-]+/CLAUDE\\.md)`").matcher(root);
        while (mapped.find()) {
            if (!Files.exists(Path.of(mapped.group(1)))) {
                ghosts.add(mapped.group(1));
            }
        }
        assertThat(ghosts).as("CLAUDE.md nominati dalla mappa che non esistono").isEmpty();
    }

    @Test
    @DisplayName("ogni skill è nella mappa, con il nome della sua cartella e una descrizione")
    void everySkillIsOnTheMapAndSaysWhatItIsFor() throws IOException {
        String root = read(ROOT_RULES);
        List<String> wrong = new ArrayList<>();
        List<Path> skills;
        try (Stream<Path> dirs = Files.list(SKILLS)) {
            skills = dirs.filter(Files::isDirectory).sorted().toList();
        }
        assertThat(skills).as("le skill esistono").isNotEmpty();
        for (Path dir : skills) {
            String name = dir.getFileName().toString();
            Path skill = dir.resolve("SKILL.md");
            if (!Files.exists(skill)) {
                wrong.add(name + ": manca SKILL.md");
                continue;
            }
            String text = read(skill);
            // Fine riga normalizzati: su un checkout Windows con autocrlf il file e' CRLF (03/10).
            text = text.replace("\r\n", "\n");
            if (!text.startsWith("---\n") || !text.contains("\nname: " + name + "\n")
                    || !Pattern.compile("\\ndescription: \\S.{40,}\\n").matcher(text).find()) {
                wrong.add(name + ": in cima servono name (uguale alla cartella) e una description");
            }
            if (!root.contains("`" + name + "`")) {
                wrong.add(name + ": la mappa del CLAUDE.md in radice non la nomina");
            }
        }
        assertThat(wrong).isEmpty();
    }

    @Test
    @DisplayName("l'hook prima del commit punta a uno script che c'è e si può eseguire")
    void theHookRunsAScriptThatExists() {
        String settings = read(Path.of(".claude/settings.json"));
        Matcher script = Pattern.compile("\\.claude/hooks/[\\w.-]+\\.sh").matcher(settings);
        assertThat(script.find()).as("l'hook nomina il suo script").isTrue();
        Path file = Path.of(script.group());
        assertThat(Files.isRegularFile(file)).as(file + " esiste").isTrue();
        assertThat(Files.isExecutable(file)).as(file + " è eseguibile").isTrue();
    }

    /**
     * Le regole per Claude Code stanno anche in {@code src/main/resources}, vicino ai template e al
     * CSS, e quella cartella finisce nel pacchetto dell'applicazione: un {@code CLAUDE.md} in
     * {@code static/} sarebbe servito dal sito. Il {@code pom.xml} li esclude; questa prova guarda il
     * classpath vero, quello che l'applicazione vede, non il {@code pom.xml}.
     */
    @Test
    @DisplayName("nessun CLAUDE.md finisce nel pacchetto dell'applicazione")
    void noRulesFileIsPackaged() throws IOException {
        Path resources = Path.of("src/main/resources");
        List<String> packaged = new ArrayList<>();
        try (Stream<Path> files = Files.walk(resources)) {
            files.filter(path -> path.getFileName().toString().equals("CLAUDE.md"))
                    .map(path -> "/" + resources.relativize(path).toString().replace('\\', '/'))
                    .filter(name -> TheRootRulesStayShortTest.class.getResource(name) != null)
                    .forEach(packaged::add);
        }
        assertThat(packaged)
                .as("CLAUDE.md sul classpath dell'applicazione: il pom.xml li deve escludere. Se li"
                        + " esclude già, target/ viene da una build di prima: mvn -o clean")
                .isEmpty();
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
