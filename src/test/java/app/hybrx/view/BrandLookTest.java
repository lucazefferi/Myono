package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.model.Accent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The application's own face: the mark, the training icons, and the room behind the page.
 *
 * <p>Asked for in these words — replicate the official logo with a variant per palette, put the
 * training icons in the light blue of the logo, and give the background some personality instead of
 * one flat colour. What follows pins the parts of that which are quietly easy to break.
 *
 * <p>Three of them cost real debugging and are the reason this file exists rather than a screenshot
 * in a chat: a second brand colour that exists on one palette and not the others paints a mark half
 * in a colour the athlete never chose; {@code background-clip: text} with no fallback deletes the
 * letters it is applied to where it is unsupported; and {@code stop-color="var(--accent)"} as an SVG
 * presentation attribute is not honoured by every engine, whose fallback is black — an invisible mark
 * on a black bar.
 */
class BrandLookTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path LAYOUT = Path.of("src/main/resources/templates/fragments/brand.html");
    private static final Path ICONS = Path.of("src/main/resources/templates/fragments/icons.html");
    private static final Path DARK = Path.of("src/main/resources/static/img/arena-dark.svg");
    private static final Path LIGHT = Path.of("src/main/resources/static/img/arena-light.svg");

    /**
     * Every palette declares its own second colour.
     *
     * <p>The mark is a gradient from the accent to a cooler cousin of it. One missing value does not
     * fail anything: {@code var(--accent-2)} simply resolves to whatever the default set, so a green
     * athlete gets a mark that fades into the pink one — the same defect as the volume bars, in the
     * one place that is on every single screen.
     */
    @ParameterizedTest
    @DisplayName("every accent declares its own second brand colour")
    @EnumSource(Accent.class)
    void everyAccentHasASecondColour(Accent accent) throws IOException {
        String css = read(CSS);

        if (accent == Accent.PINK) {
            // The default, so it is declared on :root rather than under a data-accent selector.
            assertThat(css).containsPattern("\\n  --accent-2: #[0-9a-fA-F]{6};");
            return;
        }
        int start = css.indexOf(":root[data-accent=\"" + accent.messageSuffix() + "\"]");
        assertThat(start).as("the palette is declared at all").isGreaterThan(0);
        assertThat(css.substring(start, css.indexOf('}', start)))
                .as("and it sets both ends of the gradient, not only the accent")
                .contains("--accent-base:")
                .contains("--accent-2:");
    }

    /**
     * Il marchio è il file consegnato, e lo è ovunque.
     *
     * <p>Per un giorno questo frammento <b>disegnava</b> il marchio — un anello SVG e la parola come
     * testo vivo — così che prendesse l'accento scelto dall'atleta. È stato riferito quattro volte
     * che <i>"il logo non è ancora quello nuovo"</i>, e ogni volta la forma veniva ricontrollata ed
     * era giusta.
     *
     * <p>Le differenze erano tre e sono uscite una alla volta: i tagli, che non sono tacche radiali
     * ma cunei obliqui; i colori, derivati dall'accento invece che presi dal disegno; e alla fine il
     * <b>font</b> della parola, che non è nessuno dei tre caratteri che l'applicazione ha in casa.
     * Ricostruirlo voleva dire indovinare anche quello, e la cosa identica al file consegnato è il
     * file consegnato.
     *
     * <p>Da qui la regola che questo test tiene ferma: <b>un'immagine sola</b>, quella, e nessun
     * disegno che provi a rifarla. Un anello o una parola ridisegnati qui dentro sarebbero il
     * ritorno del difetto, non un miglioramento.
     */
    @Test
    @DisplayName("il marchio e' il file consegnato, e non un disegno che lo imita")
    void theMarkIsTheSuppliedFile() throws IOException {
        String layout = read(LAYOUT);

        assertThat(layout)
                .as("il file, con le sue misure per non far saltare quello che gli sta sotto")
                .contains("class=\"logo-mark\"")
                .contains("/img/hybrx-mark.png");
        assertThat(layout.replaceAll("(?s)<!--.*?-->", ""))
                .as("nessun anello e nessuna parola ridisegnati: e' il difetto a cui si torna")
                .doesNotContain("<svg")
                .doesNotContain("logo-word");
        assertThat(Path.of("src/main/resources/static/img/hybrx-mark.png"))
                .as("e il file c'e' davvero")
                .exists();
    }

    /**
     * L'anello della condizione fisica prende il colore scelto dall'atleta.
     *
     * <p>Per mezza giornata ha portato i colori campionati dal logo, scritti a mano. Era la
     * correzione di un difetto vero — il marchio a schermo e quello consegnato avevano colori
     * diversi — applicata pero' al posto sbagliato: l'anello del punteggio non e' il marchio.
     * <i>"L'anello deve prendere il gradiente come selezionato dall'utente."</i> Con l'accento
     * arancione restava rosa e viola, cioe' l'unica cosa sulla pagina che ignorava una scelta
     * appena fatta.
     *
     * <p>I token non si chiamano piu' {@code --mark-*}: il marchio e' un'immagine e non li tocca.
     */
    @Test
    @DisplayName("l'anello della condizione segue l'accento, e non i colori del marchio")
    void theGaugeRunFollowsTheAccent() throws IOException {
        String css = read(CSS);

        String tokens = css.substring(css.indexOf(":root {\n  --ring-1:"),
                css.indexOf("}", css.indexOf(":root {\n  --ring-1:")));
        assertThat(tokens)
                .as("i due capi sono l'accento e il suo secondo colore")
                .contains("--ring-1: var(--accent);")
                .contains("--ring-4: var(--accent-2);");
        assertThat(tokens)
                .as("nessun colore scritto a mano: sarebbe il ritorno del difetto")
                .doesNotContain("#");
        assertThat(stopColourOf(css, ".gauge .mark-stop-foot")).isEqualTo("var(--ring-1)");
        assertThat(stopColourOf(css, ".gauge .mark-stop-head")).isEqualTo("var(--ring-4)");
    }

    /**
     * Fuori dalla pagina il marchio tiene i suoi colori scritti, e li' deve tenerli.
     */
    @Test
    @DisplayName("nei file il marchio ha i colori scritti, che e' l'unico modo che hanno di averne")
    void theFilesKeepTheirOwnColours() throws IOException {
        String file = read(Path.of("src/main/resources/static/img/hybrx-logo.svg"));
        String favicon = read(Path.of("src/main/resources/static/favicon.svg"));
        for (String colour : new String[] {"#ff2d95", "#6ea8ff"}) {
            assertThat(file).as("the vector file uses %s", colour).contains(colour);
            assertThat(favicon).as("the favicon uses %s", colour).contains(colour);
        }
        // Comments stripped first: the note beside the gradient names the mistake it is avoiding,
        // so a plain doesNotContain over the file matches the explanation and fails on a correct one.
        // The same trap the ring test above walked into once.
        assertThat(favicon.replaceAll("(?s)<!--.*?-->", ""))
                .as("a favicon has no stylesheet around it, so a var() would resolve to black")
                .doesNotContain("var(--");
        assertThat(file)
                .as("and the word is outlines, so the file needs no font installed")
                .contains("<path d=")
                .doesNotContain("<text");
    }

    /**
     * The two icons that mean "a workout" take the second brand colour, as a family.
     *
     * <p>Through a tint token rather than a colour alone, and that is the part worth pinning. Written
     * as {@code .ico-training { color: ... }} it looked right in review and painted nothing: {@code
     * .card-title-row > .ico} and {@code .metric-label > .ico} are more specific, and between them
     * they cover most of the icons on the dashboard. Found by reading the computed colour in a
     * browser — every source-level rule about it was satisfied.
     */
    @Test
    @DisplayName("the training icons take the second brand colour, wherever they land")
    void trainingIconsAreTinted() throws IOException {
        String css = read(CSS);

        assertThat(css).contains("--ico-tint: var(--accent-2);");
        assertThat(css)
                .as("an icon with no tint set keeps the accent it always had")
                .contains(".card-title-row > .ico {\n  flex: 0 0 auto;\n  width: 21px;\n"
                        + "  height: 21px;\n  color: var(--ico-tint, var(--accent));\n}");
        // Every rule that paints an icon with the accent has to read the tint, or a training icon in
        // that position silently goes back to the accent. Counted rather than named, so a new one
        // added tomorrow is noticed here.
        assertThat(css.split("> \\.ico[ ,{][^}]*?color: var\\(--accent\\)", -1).length - 1)
                .as("no icon rule paints the raw accent without honouring the tint")
                .isZero();
        assertThat(read(ICONS))
                .as("both of them: the watch heartbeat and the barbell")
                .contains("th:case=\"'session'\" class=\"ico ico-training\"")
                .contains("th:case=\"'gym'\" class=\"ico ico-training\"");
    }

    /**
     * There is one logo, and every page renders the same one.
     *
     * <p>Reported from production with a photograph of the sign-in page. The bar drew the mark inline —
     * ring, the word's head in ink and its tail in a gradient — while the five pages that have no bar
     * drew the word alone with a gradient across all of it: no ring, and the head in the accent. Two
     * logos for one brand, and the one every visitor meets first was the wrong one.
     *
     * <p>So the markup lives in {@code fragments/brand} and both render it; the stylesheet decides the
     * size. The assertion that matters most is the last one: the hero must not put a gradient of its own
     * across the whole lockup, because {@code background-clip: text} needs transparent text and would
     * take the whole word with it.
     */
    @Test
    @DisplayName("one logo, rendered by the bar and by every page without a bar")
    void everyWordmarkMatchesTheMark() throws IOException {
        assertThat(read(Path.of("src/main/resources/templates/layout.html")))
                .as("the bar renders the fragment rather than a copy of it")
                .contains("~{fragments/brand :: mark}");

        for (String page : new String[] {"auth/login", "auth/register",
                "error/403", "error/404", "error/500"}) {
            assertThat(read(Path.of("src/main/resources/templates/" + page + ".html")))
                    .as("%s has no top bar, so the logo goes in its hero", page)
                    .contains("<h1 class=\"brand\">")
                    .contains("~{fragments/brand :: mark}");
        }

        // Il pie' di pagina era l'ultimo posto con un marchio scritto a mano: la parola in grassetto
        // con un gradiente dell'accento addosso, cioe' forma, carattere e colori diversi da quello
        // vero, nello stesso documento in cui il vero sta in cima. Adesso rende lo stesso frammento,
        // il che e' l'affermazione piu' forte che questo test possa fare: un logo solo per davvero.
        String frame = read(Path.of("src/main/resources/templates/layout.html"));
        assertThat(frame.split("~\\{fragments/brand :: mark\\}", -1).length - 1)
                .as("la barra e il pie' di pagina, dallo stesso frammento")
                .isEqualTo(2);
        assertThat(read(CSS))
                .as("e nessuna regola che riscriva il marchio a mano gli e' sopravvissuta")
                .doesNotContain(".footer-logo {");
    }

    /**
     * The artwork behind the page: present, quiet, and unable to take a tap.
     *
     * <p>Drawn rather than photographed — five kilobytes against three hundred on a phone over 4G,
     * and nothing in the repository whose licence we would have to prove. The size assertion is the
     * one that keeps that true: the day somebody swaps in a JPEG, this fails.
     */
    @Test
    @DisplayName("both themes have their own artwork, and it stays out of the way")
    void theRoomBehindThePage() throws IOException {
        String css = read(CSS);

        assertThat(Files.exists(DARK) && Files.exists(LIGHT)).isTrue();
        assertThat(Files.size(DARK)).as("vector, and small enough to be free").isLessThan(20_000L);
        assertThat(Files.size(LIGHT)).isLessThan(20_000L);

        int rule = css.indexOf("body::after {");
        assertThat(rule).isGreaterThan(0);
        String body = css.substring(rule, css.indexOf('}', rule));
        assertThat(body)
                .contains("url(\"/img/arena-dark.svg\")")
                .as("a decoration that can be tapped swallows a tap meant for a card")
                .contains("pointer-events: none")
                .as("behind the page, not over it")
                .contains("z-index: -1");
        assertThat(css)
                .as("the light theme gets the daylight version, not the dark one lightened")
                .contains(":root[data-theme=\"light\"] body::after {");
    }

    /**
     * Nothing in either drawing is loud.
     *
     * <p>The rule the artwork lives by: if you notice it, it is too strong. Held here by reading the
     * opacities out of the files — every white in them is at or under 10%, so text on top keeps the
     * contrast it was measured at.
     */
    @Test
    @DisplayName("no shape in the artwork is drawn above a whisper")
    void theArtworkIsAWhisper() throws IOException {
        for (Path file : new Path[] {DARK, LIGHT}) {
            String svg = read(file);
            java.util.regex.Matcher m =
                    java.util.regex.Pattern.compile("(?:stop-)?opacity=\"([0-9.]+)\"").matcher(svg);
            int shapes = 0;
            while (m.find()) {
                double value = Double.parseDouble(m.group(1));
                shapes++;
                // The black vignette is the one exception and it darkens rather than lights: it
                // deepens the existing background at the edges, which is what makes the middle read
                // as lit. Whites are the ones that eat contrast.
                boolean isBlack = svg.lastIndexOf("#000000", m.start()) > svg.lastIndexOf("#ffffff", m.start());
                assertThat(value)
                        .as("%s: %s is above a whisper", file.getFileName(), m.group())
                        .isLessThanOrEqualTo(isBlack ? 0.6 : 0.10);
            }
            assertThat(shapes).as("%s has shapes to check", file.getFileName()).isGreaterThan(4);
        }
    }

    /**
     * Il terzo colore si ricava, e non si dichiara per ogni tavolozza.
     *
     * <p>Le tavolozze sono sette e ognuna e' scritta in tre posti — i selettori per attributo, quelli
     * della scelta in corso e il blocco chiaro. Dichiarare a mano anche il terzo colore vorrebbe dire
     * ventun valori da tenere in riga, e la prima tavolozza nuova ne dimenticherebbe uno. Ricavarlo
     * dal secondo con una rotazione di tinta costa due righe per sempre.
     *
     * <p>Due righe e non una: la sintassi relativa non c'e' ovunque, quindi il valore di ripiego —
     * la mescola a meta' strada — va dichiarato <b>prima</b>, o dove non c'e' supporto la proprieta'
     * resta senza valore e ogni icona che la legge diventa nera.
     */
    @Test
    @DisplayName("il terzo colore si ricava dai due scelti, con un ripiego prima del valore vero")
    void theThirdColourIsDerived() throws IOException {
        String css = read(CSS);

        assertThat(css.split("--accent-3:", -1).length - 1)
                .as("il ripiego e il valore vero, e nient'altro: mai uno per tavolozza")
                .isEqualTo(2);
        assertThat(css.indexOf("--accent-3: color-mix"))
                .as("il ripiego viene prima, o senza supporto la proprieta' resta vuota")
                .isLessThan(css.indexOf("--accent-3: oklch"));
        assertThat(css.indexOf("@supports (color: oklch(from red l c h))"))
                .as("e il valore vero e' dietro alla domanda se si puo' usare")
                .isLessThan(css.indexOf("--accent-3: oklch"));

        // Nessuna tavolozza lo scrive a mano: sarebbe il ventunesimo valore da ricordare.
        for (String palette : new String[] {"green", "orange", "tiffany", "volt", "ice", "mono"}) {
            int at = css.indexOf("[data-accent=\"" + palette + "\"]");
            assertThat(at).as("la tavolozza %s e' dichiarata", palette).isGreaterThan(0);
            assertThat(css.substring(at, css.indexOf("}", at)))
                    .as("%s non scrive il terzo colore a mano", palette)
                    .doesNotContain("--accent-3");
        }
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
    /**
     * Il colore dichiarato per una fermata del gradiente, qualunque sia il gruppo in cui sta.
     *
     * <p>Legge il blocco che contiene quel selettore invece di pretendere una riga scritta in un
     * modo solo: le fermate sono condivise fra i tre disegni che portano la corsa del marchio, e un
     * test che pretende la formattazione si rompe al primo raggruppamento senza che niente sia
     * cambiato davvero.
     */
    private static String stopColourOf(String css, String selector) {
        int at = css.indexOf(selector);
        assertThat(at).as("%s is declared somewhere", selector).isGreaterThan(0);
        String block = css.substring(at, css.indexOf('}', at));
        int colour = block.indexOf("stop-color:");
        assertThat(colour).as("%s sets a stop-color", selector).isGreaterThan(0);
        return block.substring(colour + "stop-color:".length(), block.indexOf(';', colour)).strip();
    }

}
