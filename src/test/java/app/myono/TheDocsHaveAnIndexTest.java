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
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * I documenti hanno un indice, e l'indice dice il vero.
 *
 * <p>Deciso il 24/09, quando i documenti erano venti file sparsi: la stessa cosa detta in tre posti e
 * due analisi del 13/09 che dicevano il falso - i file {@code .FIT} «mai cancellati», una fonte esterna «da cui
 * partire» - senza che niente lo segnalasse. L'indice è {@code docs/README.md}; questa prova ne tiene
 * le tre promesse: ogni documento di {@code docs/} è elencato, ogni link porta a un file che c'è, e
 * un documento vivo non nomina un {@code .md} che non esiste più - che è la forma in cui un file
 * rinominato lascia indietro un riferimento.
 *
 * <p>Fatti sui file, e leggere i file è il modo giusto di guardarli. Fuori dal terzo controllo, con il
 * perché: l'archivio (fotografie, non si ritoccano), le migrazioni (una migrazione applicata è
 * immutabile, commenti compresi) e {@code DECISIONI.md}, il registro, che racconta anche i nomi di
 * ieri.
 */
class TheDocsHaveAnIndexTest {

    private static final Path DOCS = Path.of("docs");
    private static final Path INDEX = DOCS.resolve("README.md");

    /** A markdown link: {@code [testo](destinazione)}, senza l'ancora. */
    private static final Pattern LINK = Pattern.compile("\\]\\(([^)\\s#]+)(?:#[^)]*)?\\)");

    /** A file name ending in {@code .md}, with or without a path in front. */
    private static final Pattern MD_MENTION =
            Pattern.compile("(?<![\\w.*-])([A-Za-z0-9_./-]*[A-Za-z0-9_-]\\.md)\\b");

    /** Where the third check looks: what describes the application today. */
    private static final List<String> LIVE_ROOTS =
            List.of("README.md", "CLAUDE.md", "OPERAZIONI.md", "docs", "src", "mobile", ".github",
                    "tools", ".claude", "Dockerfile", ".env.example");

    /**
     * Where it does not, and why - see the class comment. {@code .claude/worktrees/} holds the
     * temporary copies of the repository that Claude Code's agents work in: the first run with
     * eight of them open found every document "missing" eight times over.
     */
    /**
     * Not scanned. The skill {@code security-audit} (23/11) is Cloudflare's, copied as it is from Fedelix: its pages name
     * the report files a run writes outside the repository, which never exist here. So is {@code hook-generator} (06/12),
     * Charlie Hills's: it names the profile and voice files of its author, which Myono does not have.
     */
    private static final List<String> NOT_LIVE =
            List.of("docs/archivio/", "src/main/resources/db/migration/", "docs/DECISIONI.md",
                    "node_modules/", "/target/", "/build/", ".claude/worktrees/", ".claude/skills/security-audit/", ".claude/skills/hook-generator/");

    /** Names of a convention rather than of a file: the rules describe them before one exists. */
    private static final Set<String> CONVENTION_NAMES = Set.of("SKILL.md", "CLAUDE.local.md");

    @Test
    @DisplayName("ogni documento in docs/ compare nell'indice")
    void everyDocumentIsListed() throws IOException {
        String index = read(INDEX);
        Set<String> linked = new TreeSet<>();
        Matcher link = LINK.matcher(index);
        while (link.find()) {
            linked.add(DOCS.resolve(link.group(1)).normalize().toString());
        }
        List<String> missing = new ArrayList<>();
        try (Stream<Path> files = Files.walk(DOCS)) {
            files.filter(path -> path.toString().endsWith(".md"))
                    .filter(path -> !path.equals(INDEX))
                    .map(path -> path.normalize().toString())
                    .filter(path -> !linked.contains(path))
                    .forEach(missing::add);
        }
        assertThat(missing).as("aggiungi questi documenti a docs/README.md, con il tipo e cosa c'è")
                .isEmpty();
    }

    @Test
    @DisplayName("ogni link dell'indice porta a un file che c'è")
    void everyLinkLeadsSomewhere() {
        List<String> broken = new ArrayList<>();
        Matcher link = LINK.matcher(read(INDEX));
        while (link.find()) {
            String target = link.group(1);
            if (!target.matches("[a-z]+:.*") && !Files.exists(DOCS.resolve(target).normalize())) {
                broken.add(target);
            }
        }
        assertThat(broken).as("link di docs/README.md a file che non esistono").isEmpty();
    }

    @Test
    @DisplayName("un documento vivo non nomina un .md che non esiste più")
    void noLiveFileNamesAMissingDocument() throws IOException {
        Set<String> existing = new TreeSet<>();
        List<Path> live = new ArrayList<>();
        for (String root : LIVE_ROOTS) {
            Path start = Path.of(root);
            if (!Files.exists(start)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(start)) {
                files.filter(Files::isRegularFile).forEach(path -> {
                    String name = path.toString().replace('\\', '/');
                    if (name.endsWith(".md")) {
                        existing.add(path.getFileName().toString());
                    }
                    if (NOT_LIVE.stream().noneMatch(name::contains) && isText(name)) {
                        live.add(path);
                    }
                });
            }
        }
        // The archive and the register are not scanned, but their names still exist.
        try (Stream<Path> files = Files.walk(DOCS)) {
            files.filter(path -> path.toString().endsWith(".md"))
                    .forEach(path -> existing.add(path.getFileName().toString()));
        }

        List<String> stale = new ArrayList<>();
        for (Path file : live) {
            Matcher mention = MD_MENTION.matcher(read(file));
            while (mention.find()) {
                String named = mention.group(1);
                if (named.contains("*") || CONVENTION_NAMES.contains(named)) {
                    continue;
                }
                boolean found = named.contains("/")
                        ? Files.exists(Path.of(named.replaceFirst("^\\./", "")))
                                || Files.exists(file.getParent() == null ? Path.of(named)
                                        : file.getParent().resolve(named).normalize())
                        : existing.contains(named);
                if (!found) {
                    stale.add(file + " → " + named);
                }
            }
        }
        assertThat(stale)
                .as("riferimenti a documenti che non esistono: un file rinominato o tolto ha lasciato"
                        + " indietro il suo nome")
                .isEmpty();
    }

    private static boolean isText(String name) {
        return name.matches(".*\\.(md|java|html|js|mjs|css|yml|yaml|properties|py|txt|sql|xml|json|sh)$")
                || name.endsWith("Dockerfile") || name.endsWith(".env.example");
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
