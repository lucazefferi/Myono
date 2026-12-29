package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The animations shown while the coach is thinking, and the three rules they live under.
 *
 * <p>They are decoration, so most of what they look like is taste. What is not taste: they must
 * work with the content security policy, they must stop for somebody who has asked their system to
 * stop motion, and they must not appear on waits that are over before anybody notices them.
 */
class WaitingAnimationTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path FRAGMENT = Path.of("src/main/resources/templates/fragments/waiting.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * {@code script-src 'self'} and {@code style-src 'self'} with no unsafe-inline. An animation
     * driven by a style attribute or a script tag would be blocked in production and work perfectly
     * in every test that does not load a browser - which {@code NoTemplateCarriesInlineCodeTest}
     * refuses for every template. What is left here is the animation's own shape.
     */
    @Test
    @DisplayName("nothing is animated by SMIL, and the wait takes the colour of its card")
    void survivesTheContentSecurityPolicy() throws IOException {
        String fragment = read(FRAGMENT);

        // No inline style and no script: NoTemplateCarriesInlineCodeTest, for every template. Here
        // only what that guard does not know: SMIL - <animate> inside SVG is a different mechanism
        // that cannot be turned off by prefers-reduced-motion, which is the next rule down.
        assertThat(fragment).doesNotContain("<animate");
        assertThat(fragment)
                .as("monochrome, so each wait inherits the colour of the card it sits in")
                .contains("fill=\"currentColor\"")
                .as("niente maschere: un buco nel foglio e' un pezzo dentro al disegno, e su iPhone si ferma")
                .doesNotContain("<mask");
        assertThat(fragment)
                .as("decoration beside a sentence that already says what is happening")
                .contains("aria-hidden=\"true\"");
    }

    @Test
    @DisplayName("motion stops for anyone who has asked for less of it, without hiding the shape")
    void respectsReducedMotion() throws IOException {
        String css = read(CSS);

        int rule = css.indexOf(".waiting *, .waiting { animation: none !important; }");
        assertThat(rule).as("the reduced-motion override should exist").isNotNegative();

        String preceding = css.substring(Math.max(0, rule - 400), rule);
        assertThat(preceding).contains("prefers-reduced-motion: reduce");
        // Not display:none. Somebody who dislikes movement still needs to know the coach is working.
        assertThat(css.substring(rule - 400, rule + 200)).doesNotContain("display: none");
    }

    /**
     * Ogni animazione dei tre disegni muove un elemento intero - un {@code <svg>} o il corpo dell'omino -
     * e mai un pezzo dentro a un disegno (Luca, 06/10: «l'omino rimane fermo, non è animato»). Le attese
     * che partono da un modulo normale aspettano una pagina nuova, e su iPhone Safari non ridisegna piu'
     * quella vecchia: continua solo cio' che il telefono muove da se', un elemento intero. Un
     * {@code <g>} o un {@code <path>} animato restava al primo fotogramma.
     *
     * <p>Per ogni regola del foglio di stile che anima qualcosa dentro un'attesa, la classe che nomina
     * per ultima deve stare su un {@code <svg>} del frammento (o sul {@code <span class="corpo">}).
     */
    @Test
    @DisplayName("ogni animazione muove un svg intero, mai un pezzo dentro al disegno")
    void everyMovingPartIsAWholeElement() throws IOException {
        String css = read(CSS).replaceAll("(?s)/\\*.*?\\*/", "");
        String fragment = read(FRAGMENT);
        java.util.regex.Matcher rule = java.util.regex.Pattern
                .compile("(\\.waiting-(?:runner|wok|sheet)[^{}]*)\\{([^{}]*animation[^{}]*)\\}").matcher(css);
        int seen = 0;
        while (rule.find()) {
            for (String selector : rule.group(1).split(",")) {
                String[] parts = selector.strip().split("\\s+");
                String last = parts[parts.length - 1].replaceAll("^\\.", "").replaceAll("[:\\[].*$", "");
                if (last.startsWith("waiting-")) {
                    continue;
                }
                seen++;
                assertThat(fragment)
                        .as("«." + last + "» si anima: deve essere un <svg> intero, non un pezzo del disegno")
                        .containsPattern("<(svg|span) [^>]*class=\"[^\"]*\\b" + java.util.regex.Pattern.quote(last) + "\\b");
                assertThat(fragment)
                        .as("e nessun pezzo dentro a un disegno porta la stessa classe")
                        .doesNotContainPattern("<(g|path|rect|circle) [^>]*class=\"[^\"]*\\b"
                                + java.util.regex.Pattern.quote(last) + "\\b");
            }
        }
        assertThat(seen).as("le regole delle tre attese ci sono").isGreaterThan(10);
    }

    /**
     * The waits that get an animation are the ones measured in seconds: a model call. Every other
     * pending state in the application is a swap of a fifth of a second, and drawing attention to a
     * wait nobody noticed makes an application feel slower, not friendlier.
     */
    /**
     * <p><b>La lettura della foto ha cambiato pagina, e l'animazione non l'ha seguita.</b>
     * L'importazione di una scheda stava nel costruttore, dove il modulo era un {@code hx-post} e
     * l'indicatore lo accendeva HTMX da solo; e' passata alla libreria come modulo normale, e un
     * modulo normale non ha nessun indicatore. Venti secondi di pagina ferma, che e' il difetto che
     * questa regola esiste per non riavere.
     *
     * <p>Questa prova ha fatto il suo mestiere: e' fallita sul trasloco. Quello che e' cambiato qui
     * e' solo dove guarda - e il meccanismo, perche' fuori da HTMX l'attesa si scopre con
     * {@code data-waiting}, come fa gia' il piano alimentare. E di nuovo il 26/09: la foto e' la terza
     * strada della creazione guidata, e il suo modulo sta in {@code plan/new.html}. La prova e'
     * fallita anche su questo trasloco, e guarda di la'.
     */
    @Test
    @DisplayName("only the model calls get an animation; fast swaps keep their sentence")
    void onlyTheSlowWaits() throws IOException {
        assertThat(read(Path.of("src/main/resources/templates/plan/new.html")))
                .as("reading a photo is a model call and gets one")
                .contains("waiting :: wait('runner'")
                .as("e qualcuno deve pur scoprirla: dal 06/10 il modulo parte con HTMX, ed e' il suo hx-indicator")
                .contains("hx-indicator=\"#plan-import-wait\"")
                .contains("waiting-wrap htmx-indicator\" id=\"plan-import-wait\"");
        assertThat(read(Path.of("src/main/resources/templates/fragments/plan-builder.html")))
                .as("salvare una scheda e' un post e non aspetta nessun modello:"
                        + " niente animazione, e la conferma arriva dal server a cose fatte")
                .doesNotContain("waiting :: wait(")
                .contains("class=\"saved-flash\" th:if=\"${savedKey}\" role=\"status\"");
    }

    /**
     * Themed rather than one mascot everywhere: the animation says what is being waited for. That is
     * the difference between craft and decoration, and it is easy to lose by copying a call site.
     * Dal 05/10 sono i tre disegni di Luca: l'omino quando Myono legge, la padella per il cibo, il
     * foglio quando scrive. Scarpe, bilanciere e forchetta non ci sono piu', ne' nel frammento ne'
     * nel foglio di stile.
     */
    @Test
    @DisplayName("each wait is themed to what is being waited for")
    void eachWaitIsThemed() throws IOException {
        assertThat(read(Path.of("src/main/resources/templates/chat/index.html")))
                .contains("wait('sheet'");
        assertThat(read(Path.of("src/main/resources/templates/fragments/nutrition-card.html")))
                .contains("wait('wok'");
        assertThat(read(Path.of("src/main/resources/templates/fragments/last-session.html")))
                .contains("wait('runner'");
        // Era il tracker, con «Chiedi al coach» sotto ogni esercizio (tolto il 02/11), poi il foglio di quando Myono
        // scrive la scheda nuova: dal 05/12 quella attesa è una schermata sua, con la scheda che si scrive da sola
        // (`fragments/proposal-wait`, TheProposalWaitsOnItsOwnScreenTest). Lo stesso tema, più grande.
        assertThat(read(Path.of("src/main/resources/templates/plan/new.html")))
                .contains("fragments/proposal-wait :: screen('plan-create-wait')");
        assertThat(read(FRAGMENT))
                .contains("th:case=\"'runner'\"", "th:case=\"'wok'\"", "th:case=\"'sheet'\"")
                .doesNotContain("th:case=\"'shoes'\"", "th:case=\"'barbell'\"", "th:case=\"'fork'\"");
        assertThat(read(CSS)).doesNotContain(".waiting-shoes", ".waiting-barbell", ".waiting-fork");
    }

    /**
     * A wait is hidden until there is something to wait for. This is the regression that shipped.
     *
     * <p>{@code .waiting-wrap { display: flex }} sits below {@code .htmx-indicator { display: none }}
     * in the stylesheet with the same specificity — one class each — so it won, and every indicator
     * was permanently on screen. The nutrition card said "sto stimando" beside an animating fork
     * with nothing uploaded; the chat said the coach was writing with nobody writing. An animation
     * that never stops is not a loading state.
     *
     * <p>Asserted as an ordering rather than as the presence of a rule, because presence was never
     * the problem: the hidden state has to be restated <em>after</em> the flex, at a specificity
     * that beats it.
     */
    @Test
    @DisplayName("a wait is hidden until something is actually in flight")
    void hiddenWhenIdle() throws IOException {
        String css = read(CSS);

        int flex = css.indexOf(".waiting-wrap { display: flex;");
        int hidden = css.indexOf(".htmx-indicator.waiting-wrap { display: none; }");
        int shown = css.indexOf(".htmx-request .waiting-wrap.htmx-indicator");

        assertThat(flex).as("the flex row should exist").isNotNegative();
        assertThat(hidden).as("the idle state must be restated at two classes").isNotNegative();
        assertThat(shown).as("the in-flight state must be restated at three").isNotNegative();

        assertThat(hidden)
                .as("same specificity as .waiting-wrap would not win; it must also come after")
                .isGreaterThan(flex);
        assertThat(shown)
                .as("and the shown state has to outrank the hidden one")
                .isGreaterThan(hidden);
    }
}
