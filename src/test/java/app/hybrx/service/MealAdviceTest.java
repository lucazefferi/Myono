package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.dto.MealEstimate;

/**
 * Two things asked for on the same day, both about the same reply.
 *
 * <p>First: an opinion. A plate photographed and answered with four numbers is a receipt, and nobody
 * photographs their lunch to be given a receipt. The coach now says something about the meal itself,
 * and it rides back on the completion that already counts it — so an opinion after every upload costs
 * no interaction the athlete was not already spending.
 *
 * <p>Second, reported: uploading several photographs of one meal estimated only the first. The images
 * were all being sent — the controller reads every part and the service attaches all of them — but the
 * prompt was written throughout in the singular, "one meal", "a plate of pasta", and a model handed
 * several images and no instruction about them answers about the first. Two changes, and the second
 * matters more: a paragraph about multiple photographs, and the count itself stated in the question.
 */
class MealAdviceTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/MealEstimateService.java");

    private static String source() throws IOException {
        return Files.readString(SERVICE, StandardCharsets.UTF_8);
    }

    private static MealEstimateService parser() {
        // Only parse() is under test here and it touches none of the collaborators, which is why
        // they are nulls rather than mocks: a mock would suggest they take part.
        return new MealEstimateService(null, null, null, new ObjectMapper(), null, new CoachTopicPolicy(), SecondChecks.off());
    }

    @Test
    @DisplayName("the advice comes back with the figures and is kept")
    void theOpinionIsParsed() {
        MealEstimate meal = parser().parse("""
                {"description":"150 g pollo, 60 g orzo","kcal":420,"carbsG":45,"proteinG":38,
                 "fatG":8,
                 "advice":"Proteine alte e grassi bassi: aggiungi verdura per saziarti."}
                """);

        assertThat(meal.isEstimated()).isTrue();
        assertThat(meal.hasAdvice()).isTrue();
        assertThat(meal.advice()).startsWith("Proteine alte");
    }

    /**
     * A reply without one is still a meal.
     *
     * <p>The figures are the part the day's totals depend on. Losing an entry because the model
     * skipped a sentence would trade the thing that matters for the thing that is nice to have.
     */
    @Test
    @DisplayName("a reply with no advice still logs the meal")
    void theFiguresDoNotDependOnIt() {
        MealEstimate meal = parser().parse(
                "{\"description\":\"Una mela\",\"kcal\":95,\"carbsG\":25}");

        assertThat(meal.isEstimated()).isTrue();
        assertThat(meal.hasAdvice()).isFalse();
        assertThat(meal.advice()).isNull();
    }

    /** Long enough for a sentence, cut rather than trusted. */
    @Test
    @DisplayName("an essay is trimmed to the ceiling")
    void theAdviceIsBounded() {
        String essay = "a".repeat(MealEstimate.MAX_ADVICE + 200);
        MealEstimate meal = parser().parse(
                "{\"description\":\"Pasta\",\"kcal\":600,\"advice\":\"" + essay + "\"}");

        assertThat(meal.advice()).hasSize(MealEstimate.MAX_ADVICE);
    }

    @Test
    @DisplayName("the prompt requires an opinion, about this meal and not about eating in general")
    void theOpinionIsAskedFor() throws IOException {
        String source = source();

        assertThat(source).contains("\"advice\" is REQUIRED on every answer");
        assertThat(source)
                .as("and it names the failure mode, which is a sentence that fits any plate")
                .contains("are not opinions, they are what is left");
        // Matched a line at a time: this reads the source, and the sentence is wrapped in it.
        assertThat(source)
                .as("still not a dietitian")
                .contains("No diagnosis,")
                .contains("no diet plan, no calorie prescription")
                .contains("see a qualified professional");
    }

    /** Room for the sentence: a reply cut mid-string is not JSON, and the whole estimate is lost. */
    @Test
    @DisplayName("the reply ceiling leaves room for it")
    void thereIsRoomForTheAnswer() throws IOException {
        assertThat(source()).contains("MAX_REPLY_TOKENS = 600");
    }

    /**
     * Several photographs are one meal, and every one of them has to be read.
     *
     * <p>The count in the question is the part that does the work. The paragraph tells the model what
     * to do with several images; the number tells it how many to look for, which is what turns "read
     * them all" from a principle into something it can check itself against.
     */
    @Test
    @DisplayName("several photographs are one meal, and the count is stated in the question")
    void everyPhotographIsRead() throws IOException {
        String source = source();

        assertThat(source).contains("MORE THAN ONE PHOTOGRAPH");
        assertThat(source)
                .as("same food twice is one portion; different dishes are a total")
                .contains("Do not count it twice")
                .contains("the figures are the TOTAL of them");
        assertThat(source).contains("Never answer from the first image alone");
        assertThat(source)
                .as("and the number itself travels with the question")
                .contains("photographs of this same meal are attached")
                .contains("media.size() > 1");
    }
}
