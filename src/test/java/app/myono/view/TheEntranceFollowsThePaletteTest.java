package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'ingresso si colora con i gettoni, e con quelli che reggono le sette tavolozze nei due temi (taglio 10, 27/09).
 *
 * <p>Ogni regola che nomina {@code .onboarding…}, {@code .auth…} o la barra a trattini nata qui e diventata di tutta
 * l'app ({@code .dash-progress}, 04/10): nessun colore scritto a mano, nessun secondo
 * accento nudo, e l'accento pieno mai come inchiostro - testo, segno, bordo, contorno, riempimento di una barra. Con
 * volt nel chiaro l'accento pieno è un giallo chiaro su bianco: le barre fatte della configurazione erano proprio
 * questo, e l'icona delle vie di sincronizzazione era {@code --accent-2} nudo (critica della pagina, E8). L'accento
 * pieno resta dove è una luce - l'alone di una barra, dell'anello, del disegno del benvenuto - o una tinta sotto al
 * 12%, che nel chiaro regge.
 */
class TheEntranceFollowsThePaletteTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static final Pattern ENTRANCE = Pattern.compile("\\.(onboarding|auth|dash-progress)(?![\\w])[-\\w]*");
    private static final Pattern BARE_ACCENT = Pattern.compile("(?<![-\\w])var\\(\\s*--accent\\s*[,)]");
    private static final Pattern BARE_SECOND = Pattern.compile("var\\(\\s*--accent-[23]\\s*[,)]");
    private static final Pattern BY_HAND = Pattern.compile("#[0-9a-fA-F]{3,8}\\b|\\b(rgba?|hsla?)\\(");
    private static final Pattern TINT = Pattern.compile("color-mix\\(in srgb, var\\(--accent\\) (\\d+)%");
    private static final List<String> INK = List.of("color", "--ico-tint", "border", "border-color", "outline",
            "outline-color", "background", "background-color", "fill", "stroke");

    @Test
    @DisplayName("nessun colore a mano, nessun secondo accento nudo, l'accento pieno mai come inchiostro")
    void everyRuleUsesTheTokens() throws IOException {
        List<String> rules = entranceRules(Files.readString(CSS, StandardCharsets.UTF_8));
        assertThat(rules).as("le regole dell'ingresso ci sono").hasSizeGreaterThan(60);
        for (String rule : rules) {
            assertThat(problem(rule)).as(rule).isNull();
        }
    }

    @Test
    @DisplayName("e la guardia vede quello che deve vedere")
    void theGuardSees() {
        assertThat(problem(".onboarding .onboarding-progress li.is-done { background: var(--accent); }")).isNotNull();
        assertThat(problem(".auth .auth-other a { color: var(--accent, currentColor); }")).isNotNull();
        assertThat(problem(".onboarding-route .ico { color: var(--accent-2); }")).isNotNull();
        assertThat(problem(".auth .signup-lines { border: 1px solid #ff009f; }")).isNotNull();
        assertThat(problem(".onboarding .x { background: color-mix(in srgb, var(--accent) 60%, transparent); }")).isNotNull();
        assertThat(problem(".onboarding .x { box-shadow: 0 0 8px color-mix(in srgb, var(--accent) 60%, transparent); }")).isNull();
        assertThat(problem(".onboarding .x { background: color-mix(in srgb, var(--accent) 10%, var(--bg)); }")).isNull();
        assertThat(problem(".onboarding .x { color: var(--accent-text); border-color: var(--accent-line); }")).isNull();
    }

    /** La prima dichiarazione sbagliata della regola, o null. */
    static String problem(String rule) {
        String body = rule.substring(rule.indexOf('{') + 1, rule.lastIndexOf('}'));
        if (BY_HAND.matcher(body).find()) {
            return "un colore scritto a mano";
        }
        if (BARE_SECOND.matcher(body).find()) {
            return "il secondo o il terzo accento nudo";
        }
        for (String declaration : body.split(";")) {
            int colon = declaration.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String property = declaration.substring(0, colon).strip();
            String value = declaration.substring(colon + 1);
            if (!INK.contains(property) || !BARE_ACCENT.matcher(value).find()) {
                continue;
            }
            Matcher tint = TINT.matcher(value);
            boolean onlyTints = true;
            int bare = 0;
            Matcher any = BARE_ACCENT.matcher(value);
            while (any.find()) {
                bare++;
            }
            int tints = 0;
            while (tint.find()) {
                tints++;
                onlyTints &= Integer.parseInt(tint.group(1)) <= 12;
            }
            if (tints < bare || !onlyTints) {
                return property + " nell'accento pieno";
            }
        }
        return null;
    }

    private static List<String> entranceRules(String css) {
        List<String> rules = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css.replaceAll("(?s)/\\*.*?\\*/", ""));
        while (rule.find()) {
            if (ENTRANCE.matcher(rule.group(1)).find()) {
                rules.add(rule.group(1).strip() + " {" + rule.group(2) + "}");
            }
        }
        return rules;
    }
}
