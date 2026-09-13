package app.hybrx.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Every accent can be named to a person, painted by the stylesheet, and stored by the database.
 *
 * <p>Three separate places have to agree about the same four ids, and none of them is Java: the
 * message bundles hold the labels, the stylesheet holds the palettes keyed by {@code data-accent},
 * and V16 holds a CHECK constraint. A fifth colour added to the enum and nowhere else compiles
 * perfectly and ships an athlete a swatch labelled {@code ??accent.purple_it??} that paints nothing
 * and is refused on save. That is what these tests are for.
 */
class AccentTest {

    private static final Path STYLESHEET = Path.of("src/main/resources/static/css/app.css");
    /**
     * The migration that holds the CHECK <em>now</em>.
     *
     * <p>V16 created it with the first four colours, V50 recreated it with six, V67 with seven.
     * Pointing at the newest one is the point di questo test: un colore aggiunto all'enum e non al
     * vincolo e' un colore che l'atleta puo' scegliere, che l'applicazione accetta, e che il database
     * poi rifiuta di salvare.
     *
     * <p><b>Trovata e non scritta a mano</b>, ed e' una correzione a questo stesso test. Il nome del
     * file era fissato - V67 - cioe' una costante che si muove: ogni volta che si aggiunge un colore
     * il vincolo si riscrive in una migrazione nuova, questo test continua a leggere quella vecchia e
     * fallisce per un motivo che non c'entra con il colore aggiunto. E il modo piu' rapido di
     * rimetterlo verde e' aggiornare il nome, cioe' rifare ogni volta un lavoro che la macchina fa
     * meglio. Qui si cerca l'ultima migrazione che nomina il vincolo, che e' per definizione quella
     * in vigore. */
    private static Path constraintMigration() throws IOException {
        try (var files = Files.list(Path.of("src/main/resources/db/migration"))) {
            return files
                    .filter(file -> file.getFileName().toString().endsWith(".sql"))
                    .filter(file -> {
                        try {
                            return Files.readString(file, StandardCharsets.UTF_8)
                                    .contains("users_preferred_accent_known");
                        } catch (IOException unreadable) {
                            return false;
                        }
                    })
                    .max(java.util.Comparator.comparingInt(AccentTest::version))
                    .orElseThrow(() -> new AssertionError(
                            "nessuna migrazione definisce users_preferred_accent_known"));
        }
    }

    /** Il numero della migrazione, per confrontare V9 con V80 come numeri e non come testo. */
    private static int version(Path file) {
        String name = file.getFileName().toString();
        return Integer.parseInt(name.substring(1, name.indexOf("__")));
    }

    @ParameterizedTest
    @DisplayName("every accent has an English label")
    @EnumSource(Accent.class)
    void hasEnglishLabel(Accent accent) {
        assertThat(bundle("/messages.properties")).containsKey("accent." + accent.messageSuffix());
    }

    @ParameterizedTest
    @DisplayName("every accent has an Italian label")
    @EnumSource(Accent.class)
    void hasItalianLabel(Accent accent) {
        assertThat(bundle("/messages_it.properties")).containsKey("accent." + accent.messageSuffix());
    }

    /**
     * Two coded values per colour, and the stylesheet derives everything else from them.
     *
     * <p>This used to require two hand-written palettes per accent, dark and light. That is exactly
     * the duplication that drifts: the first time somebody tunes the dark green and forgets the light
     * one, the application has two different greens and nobody notices for a month. So each accent is
     * a base and nothing else per mode — the light block darkens whichever base is in force, which is
     * what the last assertion here pins.
     *
     * <p>It became two values the day the mark was replicated from the official logo, which is a
     * gradient rather than a colour: {@code --accent-base} is its foot and {@code --accent-2} its
     * head. Two, and still exactly two — the rule this is really guarding is that a new accent is a
     * pair of hex codes in one place, not a hunt through the stylesheet.
     */
    @ParameterizedTest
    @DisplayName("every accent is two coded values, and only two")
    @EnumSource(Accent.class)
    void isPaintedFromASingleValue(Accent accent) throws IOException {
        String css = Files.readString(STYLESHEET, StandardCharsets.UTF_8);
        if (accent == Accent.DEFAULT) {
            // The shape, not the value: which two colours the default is belongs to
            // PaletteMatchesTheMarkTest, which measures them against the mark instead of copying them.
            assertThat(css).as("the default base lives in :root")
                    .containsPattern("\\n  --accent-base: #[0-9a-fA-F]{6};");
            assertThat(css).as("and so does the default head of the gradient")
                    .containsPattern("\\n  --accent-2: #[0-9a-fA-F]{6};");
        } else {
            assertThat(css).as("a base and a second colour for " + accent)
                    .containsPattern(":root\\[data-accent=\"" + accent.id() + "\"\\]\\s*\\{\\s*"
                            + "--accent-base: #[0-9a-fA-F]{6};\\s*"
                            + "--accent-2: #[0-9a-fA-F]{6};\\s*\\}");
            if (accent != Accent.MONO) {
                assertThat(css).as(accent + " must not hand-write a second, light-mode colour")
                        .doesNotContain(
                                ":root[data-theme=\"light\"][data-accent=\"" + accent.id() + "\"]");
            }
        }
    }

    /**
     * The accent is the same colour in both modes, glow included.
     *
     * <p>It was darkened by half in light mode and its glows dropped, for contrast reasons that are
     * still written down beside the light palette. The athlete asked for the opposite - one colour
     * that does not change when the surfaces do - so the only thing light mode may override is the
     * ink written on top of the accent, never the accent itself.
     */
    @Test
    @DisplayName("light mode does not redefine the accent or switch the glow off")
    void lightModeKeepsTheAccent() throws IOException {
        String css = Files.readString(STYLESHEET, StandardCharsets.UTF_8);
        int light = css.indexOf(":root[data-theme=\"light\"] {");
        assertThat(light).as("the light palette").isGreaterThan(0);
        String block = css.substring(light, css.indexOf("\n}", light));

        assertThat(block).as("the accent must not be recoloured for light mode")
                .doesNotContain("--accent:")
                .doesNotContain("--accent-base:");
        assertThat(block).as("the glow must not be switched off for light mode")
                .doesNotContain("--glow-accent: none");
    }

    /**
     * And the same colour is reachable before anybody has an account.
     *
     * <p>The vetrina and the registration form have no athlete to read a preference from, so they
     * cannot carry {@code data-accent}: the server writes that attribute, and there is nothing yet to
     * write. They use a group of radios and {@code :has()} instead, which sets the same two values on
     * {@code :root}.
     *
     * <p>Two copies of a pair of hex codes is exactly the drift this class exists to stop, so this
     * reads both rules and compares them. A fifth accent added to the enum and to the
     * {@code data-accent} block alone would ship a swatch on the public pages that paints nothing —
     * the same failure as a missing label, one page earlier.
     */
    @ParameterizedTest
    @DisplayName("the same accent is reachable from the public pages, with the same two values")
    @EnumSource(Accent.class)
    void isPickableBeforeSigningUp(Accent accent) throws IOException {
        String css = Files.readString(STYLESHEET, StandardCharsets.UTF_8);

        if (accent == Accent.DEFAULT) {
            // Il rosa e' :root: il suo radio non ha bisogno di nessuna regola, e scriverne una
            // sarebbe una terza copia degli stessi due valori.
            assertThat(css).doesNotContain(".accent-pick[value=\"" + accent.id() + "\"]:checked");
            return;
        }

        assertThat(css).as("nothing paints " + accent + " when it is picked before signing up")
                .contains(":root:has(.accent-pick[value=\"" + accent.id() + "\"]:checked)");
        assertThat(valuesOf(css, ":root:has(.accent-pick[value=\"" + accent.id() + "\"]:checked)"))
                .as("the public rule for " + accent + " has drifted from the signed-in one")
                .isEqualTo(valuesOf(css, ":root[data-accent=\"" + accent.id() + "\"]"));
    }

    /** The {@code --accent-base} and {@code --accent-2} declared by one rule, in order. */
    private static String valuesOf(String css, String selector) {
        int at = css.indexOf(selector);
        assertThat(at).as("rule " + selector).isGreaterThan(0);
        return css.substring(css.indexOf('{', at) + 1, css.indexOf('}', at)).strip();
    }

    /**
     * The two palettes that also move the surfaces reach the public pages whole.
     *
     * <p>Volt and ice are not an accent on the usual near-black: half of what they are is the ground
     * they stand on — volt on true black is a torch in a dark room, and mint wants slate. The vetrina
     * and the sign-up form have no {@code data-accent} to read, so if only the accent pair crossed
     * over they would preview a palette the application does not have.
     *
     * <p>One rule with both selectors rather than two rules with the same five values: five is
     * enough for a copy to drift.
     *
     * <p>The second selector carries one more guard than the first, and it has to: the vetrina's
     * light mode is a checkbox rather than an attribute, so on that page {@code data-theme} says
     * "dark" even when the page is white. Without {@code :not(:has(.lp-theme-light:checked))} these
     * two palettes would paint their dark ground over a light vetrina.
     */
    @Test
    @DisplayName("a palette that moves the surfaces moves them on the public pages too")
    void surfacesFollowTheAccentEverywhere() throws IOException {
        String css = Files.readString(STYLESHEET, StandardCharsets.UTF_8);

        // Navy e' l'unica rimasta a portare il fondo: volt e ice l'hanno perso con "cambia tutti
        // gli sfondi in antracite", e i loro blocchi - che riscrivevano l'antracite con l'antracite -
        // sono usciti insieme ai mezzi cerchi che lo annunciavano.
        for (String palette : new String[] {"navy"}) {
            assertThat(css)
                    .as(palette + " must carry its surfaces to both ways of choosing it")
                    .contains(":root:not([data-theme=\"light\"])[data-accent=\"" + palette + "\"],\n"
                            + ":root:not([data-theme=\"light\"]):not(:has(.lp-theme-light:checked))"
                            + ":has(.accent-pick[value=\"" + palette + "\"]:checked) {");
        }
        assertThat(css.split(":root\\[data-theme=\"light\"\\]\\[data-accent=", -1).length - 1)
                .as("only one accent may hand-write a light palette, and only because it is not a"
                        + " colour: see the mono block. For the other six the light they are standing"
                        + " in is a separate choice from the colour they like")
                .isEqualTo(1);
        assertThat(css).contains(":root[data-theme=\"light\"][data-accent=\"mono\"]");
    }

    @ParameterizedTest
    @DisplayName("every accent is allowed by the CHECK constraint")
    @EnumSource(Accent.class)
    void isStorable(Accent accent) throws IOException {
        assertThat(Files.readString(constraintMigration(), StandardCharsets.UTF_8))
                .as("the CHECK constraint would refuse to store " + accent)
                .contains("'" + accent.id() + "'");
    }

    /**
     * The reason both this and {@link Theme} are enums: the id is written into an attribute on the
     * {@code <html>} element, so anything unrecognised has to become the default rather than reach
     * the page.
     */
    @Test
    @DisplayName("an unrecognised value falls back to the brand colour")
    void unknownValuesFallBack() {
        assertThat(Accent.fromIdOrDefault("purple")).isEqualTo(Accent.PINK);
        assertThat(Accent.fromIdOrDefault(null)).isEqualTo(Accent.PINK);
        assertThat(Accent.fromIdOrDefault("\" onload=alert(1) x=\"")).isEqualTo(Accent.PINK);
        assertThat(Accent.fromId("nonsense")).isEmpty();
        // Case and padding are the athlete's browser, not an attack.
        assertThat(Accent.fromIdOrDefault(" TIFFANY ")).isEqualTo(Accent.TIFFANY);
    }

    private static Properties bundle(String resource) {
        Properties properties = new Properties();
        try (InputStream stream = AccentTest.class.getResourceAsStream(resource)) {
            assertThat(stream).as("bundle " + resource + " is on the classpath").isNotNull();
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AssertionError("could not read " + resource, e);
        }
        return properties;
    }
}
