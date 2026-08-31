package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import app.hybrx.model.OnboardingStep;

/**
 * The row of commands under a setup question, and the three ranks it has to keep.
 *
 * <p>Answering, going back one question, and leaving one for later are three different sizes of the
 * same decision, and they used to be drawn as though they were two: "back" and "leave the setup"
 * were the same bordered pill, the same width, side by side below the card — one of them steps back
 * a screen, the other ends the whole procedure. The two that belong to the question were also in two
 * different places, one inside the card and one outside it, so the thumb crossed the card to reach
 * the gentler of the two.
 *
 * <p>What is pinned here is the arrangement, because nothing about it errors when it breaks: back
 * and skip sit together on one row under the primary button, inside the card, and the way out is
 * alone below it.
 */
class OnboardingNavTest {

    private static final Path SHELL =
            Path.of("src/main/resources/templates/fragments/onboarding-shell.html");
    private static final Path STEPS = Path.of("src/main/resources/templates/onboarding");
    private static final Path SHEET = Path.of("src/main/resources/static/css/app.css");

    @ParameterizedTest
    @DisplayName("every question carries the row")
    @EnumSource(OnboardingStep.class)
    void everyQuestionHasIt(OnboardingStep step) throws IOException {
        if (!step.asksSomething()) {
            return;
        }
        assertThat(read(STEPS.resolve(step.id() + ".html")))
                .as("%s draws the commands under its question, not below the card", step)
                .contains("fragments/onboarding-shell :: nav(${stepId},");
    }

    @Test
    @DisplayName("back moved into the row, and the way out stayed behind alone")
    void theExitIsNoLongerBacksTwin() throws IOException {
        String shell = read(SHELL);

        int foot = shell.indexOf("class=\"onboarding-foot\"");
        int row = shell.indexOf("th:fragment=\"nav(");
        assertThat(foot).as("the foot below the card is still there").isGreaterThan(0);
        assertThat(row).as("and the row is a fragment of its own").isGreaterThan(0);

        String footBlock = shell.substring(foot, shell.indexOf("</div>", foot));
        assertThat(footBlock)
                .as("the foot holds the way out and nothing else: while back was beside it, two"
                        + " identical pills asked to be read as a pair")
                .contains("/welcome/close")
                .doesNotContain("onboarding-back");
        assertThat(shell.substring(row))
                .as("back belongs to the question now, so it is drawn with it")
                .contains("onboarding-back");
    }

    /**
     * The precedence trap, guarded at the one place it would have been easy to fall into.
     *
     * <p>{@code th:fragment} and {@code th:if} on the same tag is the shape this project has been
     * bitten by five times: the inclusion is processed at 100 and the condition at 300, so the
     * condition decides nothing and the row renders empty — an empty flex box with a top margin,
     * which is a gap on the first question and nothing anybody would call a bug report.
     */
    @Test
    @DisplayName("the row's condition is not on the fragment tag")
    void theConditionIsNotDefeatedByPrecedence() throws IOException {
        String shell = read(SHELL);
        int tag = shell.indexOf("th:fragment=\"nav(");
        String fragmentTag = shell.substring(tag, shell.indexOf('>', tag));

        assertThat(fragmentTag)
                .as("a th:if here would never run: th:fragment is on the tag th:replace lands on")
                .doesNotContain("th:if");
        assertThat(shell.substring(tag))
                .as("the condition goes on the element inside, which is free to disappear")
                .contains("class=\"onboarding-nav\" th:if=");
    }

    /**
     * Neither of the two is squeezed, which half-and-half could not manage.
     *
     * <p>Equal halves were the obvious split and the wrong one: "lo inserisco dopo" is twice the
     * label "indietro" is, and on half of a 390px screen — 154 pixels — it wrapped at every legible
     * size. Back is a circle with an arrow in it instead, which needs no word at all, and the long
     * label takes the width that frees up.
     *
     * <p>The word is still in the markup, hidden: an arrow on its own is a link with no name to
     * anybody navigating by voice.
     */
    @Test
    @DisplayName("back is a circle, and the long label gets the rest of the row")
    void neitherIsSqueezed() throws IOException {
        assertThat(read(SHEET))
                .as("a fixed circle, so what is left is genuinely left over")
                .contains("flex: 0 0 56px;")
                .as("and the other grows into it rather than holding half the row")
                .contains(".onboarding-nav > * { flex: 1 1 auto; min-width: 0; }")
                .as("the way out stops being stretched across the screen once it is alone")
                .contains(".onboarding-skip .btn {");

        assertThat(read(SHELL))
                .as("an arrow alone is a link without a name for a screen reader")
                .contains("class=\"sr-only\" th:text=\"#{onboarding.back}\"");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
