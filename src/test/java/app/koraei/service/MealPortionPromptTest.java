package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Why a photograph of a plate comes back reading low, and what the prompt now says about it.
 *
 * <p>Reported from use: the estimates undercount. It is the known failure of this task rather than
 * anything specific to us, and it has three causes — a model asked how much pasta is on a plate
 * answers with a reference serving instead of with the plate; it counts the ingredients it can see
 * and not the oil they were cooked in; and where the amount is ambiguous it takes the small end,
 * because a small number sounds like the careful answer.
 *
 * <p>Asserted against the prompt source rather than by calling a model, for the reason the other
 * prompt tests give: what reaches the prompt is checkable, what a model then does with it is not,
 * and a test that mocks the provider tests the mock. The value here is that each rule is pinned to
 * the failure it was written for, so removing one is a visible decision.
 */
class MealPortionPromptTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/koraei/service/MealEstimateService.java");

    private static String source() throws IOException {
        return Files.readString(SERVICE, StandardCharsets.UTF_8);
    }

    /**
     * The plate, not the serving suggestion.
     *
     * <p>Without a scale to judge against, "how much is this" has no answer from a photograph, and
     * the model falls back on what a portion of that dish usually is — which is exactly the number
     * the athlete could have looked up without us.
     */
    @Test
    @DisplayName("it is told to read the portion actually shown, with objects to measure it against")
    void thePortionIsTheOneOnThePlate() throws IOException {
        String source = source();

        assertThat(source).contains("Estimate WHAT IS ON THE PLATE, not a standard serving");
        assertThat(source)
                .as("a scale it can use, or 'read the portion' is an instruction with no method")
                .contains("a dinner plate is about 27 cm across");
        assertThat(source)
                .as("and permission to report an unusual amount, which is when this matters most")
                .contains("even when it is much more or much less than a normal portion");
    }

    /**
     * The oil, which is the biggest single number missing from these estimates.
     *
     * <p>Ten to twenty-five grams of fat is ninety to two hundred and twenty-five calories, on a
     * plate where nothing in the photograph shows it. It is the difference between an estimate that
     * is roughly right and one that is a third short.
     */
    @Test
    @DisplayName("it is told to count the fat a photograph cannot show")
    void theInvisibleFatIsCounted() throws IOException {
        String source = source();

        assertThat(source).contains("COUNT THE FAT YOU CANNOT SEE");
        assertThat(source).contains("10-25 g of added fat");
        assertThat(source)
                .as("and when not to add it, or every boiled egg gains a spoon of oil")
                .contains("unless the food is\n              visibly plain");
    }

    /**
     * The middle of the range, and the explicit refusal to solve this by inflating.
     *
     * <p>The obvious fix for "the numbers read low" is to tell the model to read high, and it is the
     * wrong one: the same bug pointing the other way, and an athlete who cannot trust the figure in
     * either direction is worse off than one who knows it is conservative.
     */
    @Test
    @DisplayName("ambiguity resolves to the middle of the range, never upward")
    void ambiguityGoesToTheMiddle() throws IOException {
        String source = source();

        assertThat(source).contains("take the MIDDLE of the plausible range, not the");
        assertThat(source)
                .as("stated to the model, not only in the comment above it")
                .contains("Do not inflate");
    }

    /**
     * Cooked or dry, said once.
     *
     * <p>Pasta triples in weight when cooked. A model that reads "200 g of pasta" off a plate and
     * prices it as 200 g dry is out by a factor of three in the direction nobody notices, because
     * the number still looks like a plausible meal.
     */
    @Test
    @DisplayName("the cooked-weight convention is stated, and named in the description")
    void cookedWeightIsPinnedDown() throws IOException {
        String source = source();

        assertThat(source).contains("roughly triple in weight when cooked");
        assertThat(source)
                .as("the athlete has to see which assumption was made to be able to correct it")
                .contains("name the portion you assumed");
    }

    /**
     * A second example, because one example is an anchor.
     *
     * <p>The prompt had exactly one worked reply in it: a weighed, lean, 420 kcal plate. Every
     * estimate had something to drift toward, and it drifted downward. The second is an ordinary
     * home-cooked plate at 610.
     */
    @Test
    @DisplayName("two worked examples, so neither reads as the typical meal")
    void thereAreTwoExamples() throws IOException {
        String source = source();

        assertThat(source).contains("so the first is not read as a typical size");
        assertThat(source).contains("\"kcal\":610");
    }

    /**
     * A weighed amount beats a guess.
     *
     * <p>The athlete typing "100 g di pasta" has information the model does not, and the pencil that
     * corrects an entry exists for the same reason. Overriding them with a reading off a photograph
     * would make both pointless.
     */
    @Test
    @DisplayName("an amount the athlete states is used as given")
    void theAthletesOwnFigureWins() throws IOException {
        assertThat(source())
                .contains("If the athlete states an amount, use theirs");
    }
}
