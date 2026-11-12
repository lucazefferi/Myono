package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import app.myono.model.OnboardingStep;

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

    /**
     * There is no way out of the setup from a question, and that is the point.
     *
     * <p>There used to be one under every question — "esci dalla configurazione" — and the same act
     * on the welcome screen under a second name, "portami alla dashboard". Both posted to
     * {@code /welcome/close}, both appeared only once the required questions were answered, so both
     * were correct and neither was useful: the walk is eight screens long and the optional ones are
     * one tap each.
     *
     * <p>Removed on the instruction that the setup is meant to be crossed: <em>"lo user deve
     * attraversare tutto, al massimo skippa le parti non obbligatorie"</em>. What is left on a
     * question moves through it — answer, back, or leave this one for later — and the way out is the
     * last screen, which is also the only place that can say what was skipped and what it costs.
     *
     * <p>The gate itself never was this button: {@code OnboardingService.close()} refuses to write
     * the done-date while a required question is open, and that is untouched.
     */
    @Test
    @DisplayName("no question offers a way out of the setup")
    void thereIsNoEscapeFromAQuestion() throws IOException {
        // Senza i commenti: questo file spiega perche' l'uscita non c'e' piu', e la spiegazione
        // nomina l'indirizzo che non deve piu' comparire. Un test che legge le parole invece del
        // markup fallisce sulla propria documentazione - e' gia' successo tre volte qui.
        assertThat(markupOf(SHELL))
                .as("the frame every question is drawn in cannot close the setup")
                .doesNotContain("/welcome/close")
                .doesNotContain("onboarding-foot");
        assertThat(markupOf(STEPS.resolve("welcome.html")))
                .as("nor can the screen before the first question, under its other name")
                .doesNotContain("/welcome/close");
        assertThat(read(STEPS.resolve("done.html")))
                .as("the last screen still closes it: that is where leaving belongs")
                .contains("/welcome/close");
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
                .as("and both are sized together, in one rule")
                .contains(".onboarding-nav .btn {");

        String rule = sheet.substring(sheet.indexOf(".onboarding-nav .btn {"));
        rule = rule.substring(0, rule.indexOf('}'));
        assertThat(rule)
                .as("same width and same height for both")
                .contains("width: 100%")
                .contains("min-height: 56px");

        // Il comando che porta avanti, su ogni schermata compresa l'ultima, ha una regola sola (taglio 10): era
        // .onboarding-done-go per l'ultima, e il suo margine sotto serviva alla tessera che non c'e' piu'.
        String go = sheet.substring(sheet.indexOf(".onboarding .onboarding-go {"));
        assertThat(go.substring(0, go.indexOf('}')))
                .as("the command that goes on is one size on every screen")
                .contains("min-height: 56px")
                .contains("margin-top: 24px");
    }

    /**
     * A template with its comments taken out.
     *
     * <p>Both Thymeleaf's {@code <!--/* … *}{@code /-->} and plain HTML comments end at the first
     * {@code -->}, so one non-greedy pattern removes either.
     */
    private static String markupOf(Path path) throws IOException {
        return read(path).replaceAll("(?s)<!--.*?-->", "");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
