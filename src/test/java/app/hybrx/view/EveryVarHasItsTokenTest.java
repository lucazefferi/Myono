package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Ogni {@code var(--x)} dei fogli di stile nomina un gettone che esiste.</b>
 *
 * <p>Il difetto da cui nasce: la data in cima alla home era {@code color: var(--muted)}, e
 * {@code --muted} non è mai esistito. Una {@code var()} senza ripiego su un gettone che non c'è rende
 * la dichiarazione «non valida al momento del calcolo», e su una proprietà ereditata vuol dire
 * {@code inherit}: la data usciva bianca come il saluto, mentre il commento accanto e DECISIONI la
 * dicevano grigia (verifiche del 26/09). Non va rosso niente e la pagina si rende: è la famiglia dei
 * difetti che sopravvivono più a lungo, quelli che si rendono. Lo stesso {@code var(--fg)} sul nome
 * delle righe di elenco.
 *
 * <p>Le due che restano, fuori da questo lavoro, sono in {@link #KNOWN} e in
 * {@code docs/lavoro/DA-FARE.md}: l'elenco può solo accorciarsi, e una {@code var()} con il suo
 * ripiego ({@code var(--x, …)}) è una scelta e non un difetto. I gettoni scritti da uno script
 * ({@code style.setProperty}) sono dichiarati lì e contano come dichiarati.
 */
class EveryVarHasItsTokenTest {

    private static final Path STATIC = Path.of("src/main/resources/static");

    /** Quelli che c'erano già il 26/09, fuori dal taglio della home: si tolgono, non si aggiungono. */
    // --txt se n'e' andato il 02/10, con il parere sul pasto che lo usava (.meal-advice).
    private static final Set<String> KNOWN = Set.of("--card2");

    @Test
    @DisplayName("nessun var() senza ripiego nomina un gettone che nessuno dichiara")
    void everyVarNamesADeclaredToken() throws IOException {
        StringBuilder css = new StringBuilder();
        StringBuilder scripts = new StringBuilder();
        try (Stream<Path> files = Files.walk(STATIC)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String name = file.toString();
                if (name.endsWith(".css")) {
                    css.append(Files.readString(file, StandardCharsets.UTF_8)).append('\n');
                } else if (name.endsWith(".js")) {
                    scripts.append(Files.readString(file, StandardCharsets.UTF_8)).append('\n');
                }
            }
        }
        Set<String> missing = undeclared(css.toString(), scripts.toString());
        assertThat(missing).as("gettoni usati e mai dichiarati").isEqualTo(KNOWN);
    }

    /** La guardia prova anche se stessa: quello che deve vedere, e quello che deve lasciar passare. */
    @Test
    @DisplayName("la guardia vede il gettone che manca e lascia passare ripieghi, commenti e gettoni degli script")
    void theGuardSeesEverySpelling() {
        String css = String.join("\n",
                ":root { --ink: #111; --mut2 :#222; }",
                ".a { color: var(--muted); }",
                ".b { color: var( --ink ); }",
                ".c { color: var(--nowhere, var(--ink)); }",
                "/* .d { color: var(--in-a-comment); } */",
                ".e { bottom: var(--viewport-bottom); }",
                ".f { color: var(--mut2); }");
        String js = "root.style.setProperty('--viewport-bottom', below + 'px');";
        assertThat(undeclared(css, js)).containsExactly("--muted");
    }

    private static Set<String> undeclared(String css, String scripts) {
        String sheet = css.replaceAll("(?s)/\\*.*?\\*/", "");
        Set<String> declared = new TreeSet<>();
        Matcher declaration = Pattern.compile("(--[\\w-]+)\\s*:").matcher(sheet);
        while (declaration.find()) {
            declared.add(declaration.group(1));
        }
        Matcher fromScript = Pattern.compile("setProperty\\(\\s*['\"](--[\\w-]+)['\"]").matcher(scripts);
        while (fromScript.find()) {
            declared.add(fromScript.group(1));
        }
        Set<String> missing = new TreeSet<>();
        Matcher use = Pattern.compile("var\\(\\s*(--[\\w-]+)\\s*\\)").matcher(sheet);
        while (use.find()) {
            if (!declared.contains(use.group(1))) {
                missing.add(use.group(1));
            }
        }
        return missing;
    }
}
