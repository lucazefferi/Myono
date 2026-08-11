package app.koraei.view;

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
        for (String figure : new String[] {"history-fact", "plan-card-count", "tile-value",
                "volume-value", "planned-figure", "nutrition-kcal-value", "macro-amount"}) {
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
                .as("only a plain integer, so no figure is reformatted by a locale guess")
                .contains("!/^\\d+$/.test(element.textContent.trim())");
        assertThat(js)
                .as("and it finishes exactly on the value it read")
                .contains("element.textContent = String(target);");
        assertThat(js)
                .as("once per element: the hero is swapped in again on every import poll")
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
     * <p>Not a detail: the module above it returns early on every page without a proposed week, and the
     * first version of this sat inside it and therefore animated nothing anywhere. It looked exactly like
     * a feature that had never been written.
     */
    @Test
    @DisplayName("the count-up does not live inside a module that returns early")
    void itRunsOnEveryPage() throws IOException {
        String js = Files.readString(JS, StandardCharsets.UTF_8);
        int dragGuard = js.indexOf("var week = document.querySelector('.proposal-week');");
        int countUp = js.indexOf("function countUp(");

        assertThat(dragGuard).isGreaterThan(0);
        assertThat(countUp).as("the count-up comes after the drag module has closed")
                .isGreaterThan(dragGuard);
        assertThat(js.substring(dragGuard, countUp))
                .as("and there is a closing brace between them, so it is a module of its own")
                .contains("})();");
    }
}
