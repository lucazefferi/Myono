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
     * A palette is its colours and its ground, in one rule (Luca, 29/09: «sostituisci le attuali palette con queste, coi seguenti
     * codici colore; per ora disabilita la scelta dello sfondo chiaro o scuro»).
     *
     * <p>Before, an accent was two hex codes and nothing else - and this test forbade a ground - because a ground attached to an
     * accent had been generalised to all of them three times. That rule was reviewed by the person who decides: each palette now
     * carries the ground it is drawn on, and the theme follows it ({@link Accent#theme()}). What stays is the reason the rule was
     * written: <b>one place per palette</b>, and the same values for the signed-in attribute and the public radio - two copies of
     * the same hex codes are the drift that ships a swatch painting something the application does not have.
     *
     * <p>The default (atomic) lives in {@code :root}, as the pink did; the other three are one rule each, with the two colours, the
     * ground and the ink written on a filled accent.
     */
    @ParameterizedTest
    @DisplayName("every palette is its two colours and its ground, in one rule")
    @EnumSource(Accent.class)
    void isPaintedByOneRule(Accent accent) throws IOException {
        String css = Files.readString(STYLESHEET, StandardCharsets.UTF_8);
        if (accent == Accent.DEFAULT) {
            assertThat(css).as("the default lives in :root")
                    .containsPattern("\\n  --accent-base: #[0-9a-fA-F]{6};")
                    .containsPattern("\\n  --accent-2: #[0-9a-fA-F]{6};")
                    .containsPattern("\\n  --bg: #[0-9a-fA-F]{6};");
            return;
        }
        String rule = valuesOf(css, ":root[data-accent=\"" + accent.id() + "\"]");
        assertThat(rule).as("%s: two colours, a ground and an ink for a filled accent", accent)
                .containsPattern("--accent-base: #[0-9a-fA-F]{6};")
                .containsPattern("--accent-2: #[0-9a-fA-F]{6};")
                .containsPattern("--bg: #[0-9a-fA-F]{6};")
                .containsPattern("--on-accent: #[0-9a-fA-F]{6};");
    }

    /** The ground follows the palette: two dark, two light - and the light ones are the ones named in the brief. */
    @Test
    @DisplayName("the ground belongs to the palette: atomic and chrome dark, lime and blueberry light")
    void theGroundFollowsThePalette() {
        assertThat(Accent.ATOMIC.theme()).isEqualTo(Theme.DARK);
        assertThat(Accent.CHROME.theme()).isEqualTo(Theme.DARK);
        assertThat(Accent.LIME.theme()).isEqualTo(Theme.LIGHT);
        assertThat(Accent.BLUEBERRY.theme()).isEqualTo(Theme.LIGHT);
        assertThat(Accent.DEFAULT.theme()).as("the default has to be the ground :root paints").isEqualTo(Theme.DEFAULT);
    }

    /**
     * The four hex codes of each palette are the ones Luca sent, and nobody has tuned them by eye since.
     */
    @Test
    @DisplayName("the palettes carry the codes from the brief")
    void theCodesAreTheBriefs() throws IOException {
        String css = Files.readString(STYLESHEET, StandardCharsets.UTF_8);
        assertThat(css).containsIgnoringCase("\n  --bg: #0d0e15;").containsIgnoringCase("\n  --accent-base: #ff5c23;")
                .containsIgnoringCase("\n  --accent-2: #c8f3ff;");
        assertThat(valuesOf(css, ":root[data-accent=\"lime\"]")).containsIgnoringCase("--bg: #f4f6f0;")
                .containsIgnoringCase("--accent-base: #c8ff00;").containsIgnoringCase("--accent-2: #06110d;");
        assertThat(valuesOf(css, ":root[data-accent=\"blueberry\"]")).containsIgnoringCase("--bg: #f0f3f9;")
                .containsIgnoringCase("--accent-base: #1c2459;").containsIgnoringCase("--accent-2: #f5ff67;");
        assertThat(valuesOf(css, ":root[data-accent=\"chrome\"]")).containsIgnoringCase("--bg: #0b0a14;")
                .containsIgnoringCase("--accent-base: #5f2cff;").containsIgnoringCase("--accent-2: #dff6ff;");
    }

    /**
     * And the same palette is reachable before anybody has an account.
     *
     * <p>The vetrina and the registration form have no athlete to read a preference from, so they cannot carry
     * {@code data-accent}: they use a group of radios and {@code :has()} instead. This reads both rules and compares them.
     */
    @ParameterizedTest
    @DisplayName("the same palette is reachable from the public pages, with the same values")
    @EnumSource(Accent.class)
    void isPickableBeforeSigningUp(Accent accent) throws IOException {
        String css = Files.readString(STYLESHEET, StandardCharsets.UTF_8);
        if (accent == Accent.DEFAULT) {
            assertThat(css).as("the default is :root: its radio needs no rule of its own")
                    .doesNotContain(":root:has(.accent-pick[value=\"" + accent.id() + "\"]:checked) {");
            return;
        }
        String signedIn = ":root[data-accent=\"" + accent.id() + "\"],\n:root:has(.accent-pick[value=\"" + accent.id() + "\"]:checked) {";
        assertThat(css).as("the public radio and the signed-in attribute are one rule, so they cannot drift: " + accent)
                .contains(signedIn);
    }

    /** The declarations of the rule that starts with this selector. */
    private static String valuesOf(String css, String selector) {
        int at = css.indexOf(selector);
        assertThat(at).as("rule " + selector).isGreaterThan(0);
        return css.substring(css.indexOf('{', at) + 1, css.indexOf('}', at)).strip();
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
    @DisplayName("an unrecognised value - including the seven that are gone - falls back to the default palette")
    void unknownValuesFallBack() {
        assertThat(Accent.fromIdOrDefault("pink")).isEqualTo(Accent.ATOMIC);
        assertThat(Accent.fromIdOrDefault(null)).isEqualTo(Accent.ATOMIC);
        assertThat(Accent.fromIdOrDefault("\" onload=alert(1) x=\"")).isEqualTo(Accent.ATOMIC);
        assertThat(Accent.fromId("nonsense")).isEmpty();
        // Case and padding are the athlete's browser, not an attack.
        assertThat(Accent.fromIdOrDefault(" CHROME ")).isEqualTo(Accent.CHROME);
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
