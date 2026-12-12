package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Two reports from production, both about a screen that does not say what it is doing.
 *
 * <p>The first: <i>"quando scrollo in basso la barra rapida rimane bloccata a metà schermo e quando
 * scorro in alto torna a posto, mantenerla fissa sotto"</i>. The second: <i>"quando salvo un
 * esercizio o una scheda deve apparire 'esercizio salvato', 'scheda salvata'"</i>.
 */
class BottomBarAndSavedTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path TRACKER =
            Path.of("src/main/resources/templates/fragments/workout-tracker.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** Comments name the mistakes being avoided, so a search over the raw file matches the cure. */
    private static String withoutComments(String source) {
        return source
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?s)<!--.*?-->", "")
                .replaceAll("(?m)^\\s*//[^\n]*", "");
    }

    /**
     * The bar's offset counts the part of the page that hangs below what is on screen.
     *
     * <p>A phone has two viewports and only one of them is what the athlete sees. position: fixed is
     * defined against the other one - the box the page was laid out in - and that box does not grow
     * when the address bar slides away on a downward scroll. The bar stays on its old bottom edge,
     * part-way up the now-taller screen, and scrolling back up hides the difference again.
     *
     * <p>No CSS unit exposes the distance between the two, so it is measured and published as a
     * custom property. The fallback in the calc is what keeps the layout identical everywhere the
     * question does not arise.
     */
    @Test
    @DisplayName("the bottom bar is offset by the gap between the two viewports")
    void theBarFollowsTheVisibleBottom() throws IOException {
        String css = read(CSS);

        assertThat(css).contains(
                "bottom: calc(var(--barra-giu) + var(--viewport-bottom, 0px));");
        // I due si muovono INSIEME: il salva galleggia sopra la barra, e alzare solo la barra
        // gliela porterebbe addosso. E' la cosa che questo test sorveglia davvero.
        //
        // Sorvegliata meglio di prima, per caso. C'era un secondo salva - .plan-save-bar - che
        // ripeteva il numero della barra sommandoci il proprio stacco, quindi i due si muovevano
        // insieme solo finche' qualcuno si ricordava di cambiarli tutti e due; e' stato tolto con
        // il resto del foglio morto, perche' nessun elemento lo portava piu'. Quello vivo -
        // .save-float - non ripete niente: LEGGE --bar-h, cioe' l'altezza della barra, e ci somma
        // il suo stacco. Si muovono insieme per costruzione e non per memoria.
        assertThat(css)
                .as("the Save floats above the same bar and moves with it")
                .contains("bottom: calc(var(--bar-h) + 44px + var(--viewport-bottom, 0px) "
                        + "+ env(safe-area-inset-bottom, 0px));");
    }

    /**
     * And it is centred with margins rather than with a transform.
     *
     * <p>A transform on a fixed element is correct CSS and it also hands the element to the
     * compositor, which is what mobile browsers reposition a frame late during a scroll. Two auto
     * margins centre it with no layer at all.
     *
     * <p>Ha fermato un ridisegno: la barra inclinata era stata fatta con {@code skewX} sulla barra
     * stessa. L'inclinazione adesso la disegna {@code .bottom-bar::before}, che non e' fisso e non
     * consegna niente a nessuno — ed e' il motivo per cui questo test guarda <b>solo</b> il blocco
     * della barra e non il foglio intero.
     *
     * <p><b>Senza commenti</b>, e non e' pignoleria: il commento che spiega perche' qui dentro non
     * ci puo' essere un transform contiene, per forza, la parola "transform". E' la trappola scritta
     * in {@code CLAUDE.md}, e morde piu' forte proprio sulle verifiche di <em>assenza</em> — dove la
     * parola vietata e' esattamente quella che il commento deve pronunciare.
     */
    @Test
    @DisplayName("nothing hands the bar to the compositor")
    void theBarIsCentredWithoutATransform() throws IOException {
        String bar = withoutComments(read(CSS)).split("\\.bottom-bar \\{")[1].split("}")[0];

        assertThat(bar).contains("margin-inline: auto;").contains("left: 0;").contains("right: 0;");
        assertThat(bar).doesNotContain("transform");
    }

    /**
     * body clips its overflow rather than hiding it.
     *
     * <p>The two look identical - neither shows the overflow, neither offers a sideways scrollbar -
     * but {@code hidden} makes the element a scroll container, and a scroll container on body is
     * enough for several mobile browsers to stop honouring position: fixed on the page.
     */
    @Test
    @DisplayName("the horizontal guard on body does not make it a scroll container")
    void bodyClipsRatherThanHides() throws IOException {
        assertThat(withoutComments(read(CSS)))
                .contains("body { overflow-x: clip; }")
                .doesNotContain("body { overflow-x: hidden; }");
    }

    /**
     * The measurement itself: page coordinates on both edges, clamped at zero.
     *
     * <p>Taking both edges in page coordinates is what makes the scroll position cancel out. The
     * clamp is for pinch-zoom and for the elastic overscroll at the end of a page, either of which
     * can make the difference negative for a frame - and a negative offset pushes the bar off the
     * bottom of the screen, which is the bug rather than the fix.
     */
    @Test
    @DisplayName("the gap is measured from the visual viewport and never goes negative")
    void theGapIsMeasuredHonestly() throws IOException {
        String js = read(JS);

        assertThat(js).contains("var viewport = window.visualViewport;");
        assertThat(js)
                .as("a browser without the API keeps the layout that has always shipped")
                .contains("if (!viewport) {");
        assertThat(js).contains("viewport.pageTop + viewport.height");
        assertThat(js).contains("window.scrollY + document.documentElement.clientHeight");
        assertThat(js).contains("Math.max(0, Math.round(laidOut - seen))");
        assertThat(js)
                .as("published through the CSSOM: the CSP allows neither inline style nor inline script")
                .contains("document.documentElement.style.setProperty('--viewport-bottom'");
    }

    /**
     * Both saves say so, and both say so from the server.
     *
     * <p>The schedule's Save swaps the whole builder and the exercise's Save swaps the whole card, so
     * a confirmation the browser had put on screen would be swapped away with the thing that was
     * saved. It has to arrive in the same response.
     */
    @Test
    @DisplayName("saving a schedule and saving an exercise each say so")
    void bothSavesConfirm() throws IOException {
        assertThat(read(BUILDER))
                .contains("<span class=\"saved-flash\" th:if=\"${savedKey}\" role=\"status\"");
        assertThat(read(TRACKER))
                .contains("th:if=\"${savedExerciseId != null and savedExerciseId == exercise.id()}\"")
                .contains("th:text=\"#{saved.exercise}\"");

        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            assertThat(read(Path.of("src/main/resources/" + bundle)))
                    .as("%s has both", bundle)
                    .contains("saved.plan=")
                    .contains("saved.exercise=");
        }
    }

    /**
     * The exercise confirmation is scoped to the exercise, and only to a real Save.
     *
     * <p>Two failures in one test. Without the id, a page rendered whole - no scripting, so the save
     * is a redirect and every card is drawn again - would carry the message under all of them. And
     * without the toggle check, ticking a set would confirm too: four confirmations down one
     * exercise, for something that already answers by turning into a tick.
     */
    @Test
    @DisplayName("only the exercise that was saved confirms, and only when Salva was pressed")
    void theConfirmationIsScoped() throws IOException {
        String controller = read(
                Path.of("src/main/java/app/myono/controller/WorkoutSessionController.java"));

        assertThat(withoutComments(controller))
                // Dal 11/12 una serie ha anche le spunte del lato sinistro e del destro (un lato alla volta): nessuna conferma.
                .contains("if (toggle == null && toggleLeft == null && toggleRight == null) {")
                .contains("model.addAttribute(\"savedExerciseId\", exerciseId);")
                .as("and it survives the redirect a browser without scripting follows")
                .contains("redirect.addFlashAttribute(\"savedExerciseId\", exerciseId);");
    }

    @Test
    @DisplayName("every save confirmation uses the same green toast above the interface")
    void allSaveConfirmationsShareTheTopLayer() throws IOException {
        String css = withoutComments(read(CSS));
        String selector = ".alert-success,\n.note-saved,\n.saved-flash {";

        assertThat(css).contains(selector);
        int start = css.indexOf(selector);
        String toast = css.substring(start, css.indexOf('}', start));

        assertThat(toast)
                .contains("position: fixed;")
                .contains("z-index: 100;")
                .contains("color: var(--ok);")
                .contains("pointer-events: none;");
    }

    /**
     * Sotto la barra in alto anche nell'app (10/12, Luca con due catture del telefono: «Gli avvisi si vedono male» - «Seduta
     * eliminata.» e «I tuoi dati sono stati azzerati» tagliati in cima). Nell'app la barra prende dentro di sé la barra di stato
     * del telefono (`--safe-top`), e l'avviso stava a `--bar-h` + 10 dal bordo dello schermo: con 32 punti di barra di stato la
     * barra finiva a 93 e l'avviso cominciava a 80, sotto di lei (che sta sopra, z-index 30 contro il 2 del guscio). Nel
     * browser `--safe-top` è zero, e non si vedeva. Si chiede alla cascata, perché una regola scritta dopo può spostarlo.
     */
    @Test
    @DisplayName("l'avviso sta sotto la barra in alto anche con la barra di stato del telefono")
    void theToastClearsTheStatusBar() throws IOException {
        Cascade sheet = Cascade.app();
        for (String cls : List.of("div.alert.alert-success", "span.saved-flash", "p.note-saved")) {
            Cascade.Winner top = sheet.winner(Cascade.chain("html", "body", "main.app-shell", cls), "top",
                    Cascade.Context.PHONE);
            assertThat(top).as(cls).isNotNull();
            assertThat(top.value().replaceAll("\\s+", "")).as("vince «%s»", top.selector())
                    .isEqualTo("calc(var(--safe-top)+var(--bar-h)+10px)");
        }
    }

    /**
     * It goes away on its own: a confirmation that stays is furniture nobody reads.
     *
     * <p>The reduced-motion list has grown a fourth entry - the onboarding's "here is what I read in
     * your words", which is a toast that carries a list to check rather than one word to notice, and
     * stays seven and a half seconds. It is asserted separately rather than as one exact block, so
     * the next toast that joins the list does not break a test about these three.
     */
    @Test
    @DisplayName("the confirmation fades out, except for anybody who asked for less movement")
    void theConfirmationLeaves() throws IOException {
        String css = read(CSS);

        assertThat(css).contains("animation: saved-fade 4s ease-out forwards;");
        assertThat(css).contains("@keyframes saved-fade");

        int reduced = css.indexOf("@media (prefers-reduced-motion: reduce) {\n  .alert-success,");
        assertThat(reduced).as("the three of them stop for reduced motion").isGreaterThan(0);
        assertThat(css.substring(reduced, css.indexOf("\n}", reduced)))
                .contains(".alert-success,")
                .contains(".note-saved,")
                .contains(".saved-flash,")
                .contains("animation: none;");
    }
}
