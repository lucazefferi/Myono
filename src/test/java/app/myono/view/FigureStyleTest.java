package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * How this application prints and animates a number.
 *
 * <p>Two small decisions, one of which can cost accessibility if it is got wrong.
 *
 * <p><b>Tabular numerals.</b> In a proportional face a 1 is narrower than an 8, so a column of distances
 * down a list wobbles and a counter ticking 9 to 10 shifts the text beside it sideways. One rule listing
 * every figure class, because it is one typographic decision — spread across fourteen rules it is
 * fourteen places for the next figure to be forgotten.
 *
 * <p><b>The count-up.</b> Half a second on the two numbers a page is about. Three properties keep it from
 * costing anything, and all three are pinned here: the real value is in the markup, so a browser with
 * scripts blocked shows the number; {@code prefers-reduced-motion} switches it off entirely, because
 * animated numbers are a genuine problem for vestibular disorders; and only a plain integer is animated,
 * so nothing with a decimal separator is reformatted by a guess at the athlete's locale.
 */
class FigureStyleTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path HERO = Path.of("src/main/resources/templates/fragments/readiness-hero.html");
    private static final Path NUTRITION =
            Path.of("src/main/resources/templates/fragments/nutrition-card.html");

    @Test
    @DisplayName("every figure on the page uses tabular numerals")
    void figuresLineUp() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        int rule = css.indexOf(".gauge-score,");
        assertThat(rule).as("the grouped rule exists").isGreaterThan(0);
        String group = css.substring(rule, css.indexOf('}', rule));

        assertThat(group).contains("font-variant-numeric: tabular-nums");
        // Il conto della libreria delle schede («5 esercizi · 15 serie») era .plan-card-count; dal
        // 26/09 la riga della libreria e' una riga di elenco, e il conto e' la sua .record-sub.
        for (String figure : new String[] {"record-time", "record-sub", "plan-entry-count",
                "tile-value",
                "planned-figure", "nutrition-kcal-value", "macro-ring-amount"}) {
            assertThat(group).as("%s is a figure", figure).contains("." + figure);
        }
    }

    /**
     * The animation is off for anybody who asked for less motion, and the real number is the markup.
     *
     * <p>The reduced-motion check is before the loop rather than inside the animation: what has to be
     * true is that nothing moves at all, not that it moves more gently.
     */
    @Test
    @DisplayName("the count-up honours reduced motion and degrades to the plain number")
    void theCountUpIsPolite() throws IOException {
        String js = Files.readString(JS, StandardCharsets.UTF_8);

        assertThat(js).contains("'(prefers-reduced-motion: reduce)'");
        int animate = js.indexOf("function animateFigures(");
        assertThat(animate).isGreaterThan(0);
        String body = js.substring(animate, js.indexOf("\n  }", animate));
        assertThat(body)
                .as("the check comes first and returns: nothing is animated, not animated slower")
                .containsSubsequence("prefers-reduced-motion", "return;", "querySelectorAll");

        assertThat(js)
                .as("a value with a thousands separator is left alone, so no figure is reformatted "
                        + "by a guess at the athlete's language - see everyCounterCounts for the rest")
                .contains("(\\d+(?:[.,]\\d)?)");
        assertThat(js)
                .as("and it finishes exactly on the value it read")
                .contains("scrivi(element, parti, parti.target);");
        assertThat(js)
                .as("once per element: an HTMX swap can reach a figure that was already counted")
                .contains("element.dataset.countupDone");
    }

    /**
     * Marked in the markup, on the numbers a page is about, with the true value written out.
     *
     * <p>Which is what makes the whole thing free: with scripts unavailable, or with the animation
     * switched off, the figure is simply there — rendered by the server, as it was before.
     */
    @Test
    @DisplayName("the two big figures carry their real value in the markup")
    void theMarkupHoldsTheTruth() throws IOException {
        assertThat(Files.readString(HERO, StandardCharsets.UTF_8))
                .contains("data-countup")
                .contains("th:text=\"${summary.readiness()}\"");
        assertThat(Files.readString(NUTRITION, StandardCharsets.UTF_8))
                .contains("data-countup")
                .contains("th:text=\"${nutrition.totalKcal()}\"");
    }

    /**
     * Every counter counts, not only the two that are plain integers.
     *
     * <p>"Ogni contatore, che sia di percentuale che sia numerico a calorie eccetera, non deve avere
     * il valore fisso ma deve avere un contatore come quello che ha il cerchio."
     *
     * <p>The reason it was only two is that the old reader accepted {@code ^\d+$} and nothing else,
     * and almost no figure on screen is a bare integer: they are "47%", they are "78,4", they carry
     * their unit beside them. So the text is split into what comes before the number, the number,
     * and what comes after; only the middle is counted, and the other two are put back on every
     * frame — which is how the per cent sign stays put while the figure climbs.
     *
     * <p>Two things stay deliberately out. A value with a thousands separator is left alone, because
     * rewriting it each frame means deciding whether this athlete writes 2.909 or 2,909 — guessing a
     * language the page already knows and this script does not. And a zero does not animate: there
     * is nothing to travel, and a zero that "arrives" is a zero that flickers.
     */
    @Test
    @DisplayName("percentages, decimals and figures with a unit all count up; separators do not")
    void everyCounterCounts() throws IOException {
        String js = Files.readString(JS, StandardCharsets.UTF_8);

        // Prima, il numero, dopo: e' quella la forma che rende contabile "47%" e "78,4".
        assertThat(js).contains("var NUMERO = /^([^\\d-]*?)(\\d+(?:[.,]\\d)?)(\\D*)$/;");
        assertThat(js)
                .as("the separator it puts back is the one it found, so 78,4 never becomes 78.4")
                .contains("separatore: pezzi[2].indexOf(',') >= 0 ? ',' : '.',");
        assertThat(js)
                .as("nothing to travel, nothing to animate")
                .contains("if (!(target > 0)) {");

        // E i contatori che l'atleta guarda per primi lo dichiarano.
        String hero = Files.readString(HERO, StandardCharsets.UTF_8);
        // «Questa settimana», con la sua percentuale, dal 06/12 non c'è più (il carosello di «Oggi»).
        assertThat(hero)
                .as("what today's training burned")
                .contains("<b data-countup th:text=\"${energy.trainedKcal()}\">");
        // The span may carry other attributes - since 25/09 the class that turns the number orange
        // past its target - so the counter is found by its two attributes, not by the tag whole.
        String nutrition = Files.readString(NUTRITION, StandardCharsets.UTF_8);
        assertThat(nutrition)
                .as("the amount eaten of each macro - the target beside it is a limit, and a still "
                        + "number next to a moving one is what makes the moving one readable")
                .containsPattern("<span data-countup\\b[^>]*th:text=\"\\$\\{macro\\.rounded\\(\\)\\}\">");
        assertThat(nutrition)
                .as("and the effective calories, the big figure over the bar (since 01/12 the bar of the eaten is gone)")
                .containsPattern("<span class=\"nutrition-kcal-value\" data-countup\\b[^>]*\\s+th:text=\"\\$\\{nutritionBalance\\.netKcal\\(\\)\\}\">");
    }

    /**
     * A counter starts when it is looked at, not when the page opens.
     *
     * <p>"Falle lente perché quando carico la pagina sono più giù e quindi non riesco a vederle" —
     * said circling the two training-load tiles, which sit below the fold.
     *
     * <p>Slowing them down alone does not fix it, and that is the part worth writing down: a figure
     * that is off screen when the page opens will have finished before the eye gets there whatever
     * its duration. What is needed is that it does not start at all until it is in view.
     *
     * <p>Two rules keep it honest. Only what starts BELOW the band is zeroed and deferred — a figure
     * already inside it, or above it, counts straight away, because blanking a number somebody is
     * reading is worse than not animating it, and a figure above the band never comes back to it.
     * And it must be rendered, not merely invisible: a figure inside a closed fold never enters the
     * viewport at all, so zeroing it would leave it at zero for good.
     *
     * <p><b>The line was the bottom of the screen and is now the bottom of the central band.</b>
     * "TUTTE le animazioni devono partire quando sono circa a centro schermo, o in alto se presenti
     * già in apertura, altrimenti rischiamo che l'utente non le veda e avvengano fuori schermo."
     * The old test caught the figures below the fold and missed the whole middle class — the ones on
     * screen at load but near the bottom edge, which finish before anybody scrolls to them. Same
     * predicate for the counters and for the drawings, so the two cannot drift.
     */
    @Test
    @DisplayName("a figure below the central band waits to be scrolled to, one inside or above it does not")
    void countersWaitToBeSeen() throws IOException {
        String js = Files.readString(JS, StandardCharsets.UTF_8);

        assertThat(js)
                .as("sotto la fascia centrale, e disegnata - non semplicemente invisibile")
                .contains("return box.top > altezza * (1 - FASCIA);")
                .contains("if (box.width <= 0) {");
        assertThat(js)
                .as("anything else counts immediately, as it always did")
                .contains("var cifreAttese = cifre.map(function (element, i) { return cifreAccanto[i] || daAspettare(element); });")
                .contains("if (!osservatore || !aspetta) {");
        assertThat(js)
                .as("la stessa prova governa anche i disegni, o le due strade divergono")
                .contains("return figureAccanto[i] || (!!osservatoreFigure && daAspettare(element));");
        assertThat(js)
                .as("prima tutte le misure, poi tutte le scritture: una misura dopo una scrittura reimpagina la "
                        + "pagina intera, a ogni cifra (01/10, il cambio di pagina lento)")
                .contains("cifre.forEach(function (element, i) { guarda(element, cifreAttese[i]); });");
        assertThat(js.indexOf("var figureAttese = "))
                .as("e le misure delle figure vengono prima della prima scrittura")
                .isPositive()
                .isLessThan(js.indexOf("cifre.forEach(function (element, i) { guarda(element, cifreAttese[i]); });"));
        assertThat(js)
                .as("the real value is kept on the element before the text is zeroed: it is the only "
                        + "copy left, and it has to survive an observer that never fires")
                .contains("element.dataset.countupTo = element.textContent.trim();");
        assertThat(js)
                .as("half of it in view, or it counts while still on the bottom edge - unseen again")
                .contains("osservatoreCon({ threshold: 0.5 }, countUp)");
        assertThat(js)
                .as("and it counts once: the observer lets go the moment it fires")
                .contains("chi.unobserve(voce.target);");
    }

    /**
     * The readings of a finished session do not count. They are readings.
     *
     * <p>"Queste cifre lasciale fisse altrimenti si crea troppa confusione" — said with a screenshot
     * of the last session: 2,1 km, 9:38/km, Zona 2 · 122 bpm, 15 serie, 1h 1min.
     *
     * <p>They never did, and this test is here so they never start. The line it draws is the one
     * worth having: a counter animates something that ACCUMULATES — the score being reached today,
     * the calories eaten so far, the percentage of the week done. These are measurements of
     * something already over, and winding them up says the walk is getting longer while you look at
     * it. Some of them cannot even be counted honestly: a pace of 9:38/km climbing from zero is a
     * pace that was never run, and "Zona 2 · 122 bpm" and "1h 1min" carry two numbers each.
     */
    @Test
    @DisplayName("the figures of a finished session stay still, because they are not progress")
    void aFinishedSessionDoesNotCount() throws IOException {
        Path lastSession = Path.of("src/main/resources/templates/fragments/last-session.html");
        Path history = Path.of("src/main/resources/templates/fragments/workout-history.html");

        for (Path fragment : new Path[] {lastSession, history}) {
            assertThat(Files.readString(fragment, StandardCharsets.UTF_8))
                    .as(fragment.getFileName() + " reports a session that is over, not a total "
                            + "still growing: nothing in it may be wound up from zero")
                    .doesNotContain("data-countup");
        }
    }

    /**
     * A validation message goes away when the field is right.
     *
     * <p>Reported from production with a photograph of the sign-in page: press the button with the form
     * empty, get "Compila questo campo" under both fields, then type an email and a password — and both
     * messages are still sitting under two fields that are now perfectly valid. The form appears broken
     * at the exact moment the athlete has done what it asked, and the only thing that cleared them was
     * another submit.
     *
     * <p>Three details in the fix, all of them load-bearing: it is cleared per field, so filling one of
     * two does not hide the complaint about the other; it listens for {@code change} as well as
     * {@code input}, because a checkbox, a select and an autofilled field do not always report input;
     * and it only removes {@code field-error-live} notes, so a message the server rendered stays.
     */
    @Test
    @DisplayName("a validation message clears as soon as its own field becomes valid")
    void messagesDoNotLinger() throws IOException {
        String js = Files.readString(JS, StandardCharsets.UTF_8);

        assertThat(js).contains("['input', 'change'].forEach(function (kind) {");
        int listener = js.indexOf("['input', 'change'].forEach(function (kind) {");
        String block = js.substring(listener, js.indexOf("\n  });", listener));
        assertThat(block)
                .as("only a field that was marked invalid and is now valid")
                .contains("aria-invalid")
                .contains("field.checkValidity()")
                .as("its own message, found through the link the marker left")
                .contains("aria-describedby")
                .as("and only the live one: a server-rendered error is not ours to remove")
                .contains("note.classList.contains('field-error-live')");
    }

    /**
     * The count-up is its own module.
     *
     * <p>Not a detail: a module that returns early on pages without its own element takes everything
     * inside it along. The first version of this sat inside the proposed week's drag module (gone since
     * 09/10, L7) and therefore animated nothing anywhere. It looked exactly like a feature that had never
     * been written. So the module that holds it opens right above it and has no early return of its own.
     */
    @Test
    @DisplayName("the count-up does not live inside a module that returns early")
    void itRunsOnEveryPage() throws IOException {
        String js = Files.readString(JS, StandardCharsets.UTF_8);
        int countUp = js.indexOf("function countUp(");
        int module = js.lastIndexOf("(function () {", countUp);
        int previous = js.lastIndexOf("})();", countUp);

        assertThat(countUp).isGreaterThan(0);
        assertThat(module).as("its own module, opened after the one before it closed").isGreaterThan(previous);
        assertThat(returnsOutsideAFunction(js.substring(module + "(function () {".length(), countUp)))
                .as("and the module itself does not return before the count-up is defined")
                .isFalse();
    }

    /**
     * Whether the text - the body of a module up to a point - has a {@code return} that belongs to the module
     * and not to a function declared inside it. Braces are counted: a block opened by {@code function} is a
     * function's, any other ({@code if}, {@code for}) is the module's. Comments and strings are dropped first.
     */
    private static boolean returnsOutsideAFunction(String body) {
        String code = body.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "")
                .replaceAll("'(?:[^'\\\\\\n]|\\\\.)*'", "''");
        java.util.Deque<Boolean> functions = new java.util.ArrayDeque<>();
        java.util.regex.Matcher token = java.util.regex.Pattern.compile("\\bfunction\\b|\\breturn\\b|[{}]").matcher(code);
        boolean functionOpening = false;
        while (token.find()) {
            switch (token.group()) {
                case "function" -> functionOpening = true;
                case "{" -> {
                    functions.push(functionOpening);
                    functionOpening = false;
                }
                case "}" -> functions.poll();
                default -> {
                    if (!functions.contains(Boolean.TRUE)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
