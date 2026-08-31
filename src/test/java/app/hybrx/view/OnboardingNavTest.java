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
     * One size for every secondary command, and one rule that sets it.
     *
     * <p>Two per row was the arrangement this started from, and the labels would not have it: "lo
     * inserisco dopo" is twice the label "indietro" is, and on half of a 390px screen — 154 pixels —
     * it wrapped at every legible size. Worse than the wrap was the alternative: between two
     * commands side by side the wider one reads as the more important one, and the wider one would
     * have been whichever label happened to have more letters in the language being read.
     *
     * <p>Stacked, none of that applies. What is pinned is that the three secondary commands take
     * their size from a single declaration — three numbers written in three places become three
     * different sizes at the first edit — and that the hierarchy is carried by fill rather than by
     * size, which is the half that does not depend on translation.
     */
    @Test
    @DisplayName("the secondary commands are one column at one size")
    void oneColumnOneSize() throws IOException {
        String sheet = read(SHEET);

        assertThat(sheet)
                .as("stacked, so neither label is squeezed by the other")
                .contains("flex-direction: column;")
                .as("and back, skip and the way out are sized together, in one rule")
                .contains(".onboarding-nav .btn, .onboarding-skip .btn {");

        String rule = sheet.substring(sheet.indexOf(".onboarding-nav .btn, .onboarding-skip .btn {"));
        rule = rule.substring(0, rule.indexOf('}'));
        assertThat(rule)
                .as("same width and same height for all three")
                .contains("width: 100%")
                .contains("min-height: 56px");

        assertThat(sheet)
                .as("the last screen's button is not left resting on the edge of its card")
                .contains(".onboarding-done-go { margin: 24px 0 8px; }");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
