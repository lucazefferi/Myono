package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

import app.hybrx.dto.MealEstimate;

/**
 * A meal is counted, not commented on: the reply is the figures and the description, and nothing else.
 *
 * <p>Until 02/10 the coach said a sentence about every meal, in the same reply as the figures - Davide
 * had asked for an opinion after every upload. Luca took it out, with the screenshot of «Piatto ricco di
 * carboidrati, ideale per energia»: <i>«Elimina questo commento automatico che parte a ogni caricamento
 * di un pasto [...] dovrebbe costare meno a noi in token. Se utente vuole un commento clicca il bottone
 * "come sto andando"»</i>. Every meal paid for the sentence (a third of the reply) and for the second
 * check that read it before the athlete did.
 *
 * <p>And, reported: uploading several photographs of one meal estimated only the first. The images
 * were all being sent — the controller reads every part and the service attaches all of them — but the
 * prompt was written throughout in the singular, "one meal", "a plate of pasta", and a model handed
 * several images and no instruction about them answers about the first. Two changes, and the second
 * matters more: a paragraph about multiple photographs, and the count itself stated in the question.
 */
class AMealIsCountedNotCommentedTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/MealEstimateService.java");

    private static String source() throws IOException {
        return Files.readString(SERVICE, StandardCharsets.UTF_8);
    }

    private static MealEstimateService parser() {
        // Only parse() is under test here and it touches none of the collaborators, which is why
        // they are nulls rather than mocks: a mock would suggest they take part.
        return new MealEstimateService(null, null, null, app.hybrx.TestJson.mapper(), null, new CoachTopicPolicy(), null);
    }

    /**
     * A model that still writes a sentence - an old habit, a prompt cached somewhere - does not lose the
     * meal, and the sentence goes nowhere: there is no field to put it in.
     */
    @Test
    @DisplayName("a reply that still carries an opinion logs the meal, and the opinion is dropped")
    void aStrayOpinionIsDropped() {
        MealEstimate meal = parser().parse("""
                {"description":"150 g pollo, 60 g orzo","kcal":420,"carbsG":45,"proteinG":38,
                 "fatG":8,
                 "advice":"Proteine alte e grassi bassi: aggiungi verdura per saziarti."}
                """);

        assertThat(meal.isEstimated()).isTrue();
        assertThat(meal.kcal()).isEqualTo(420);
        assertThat(meal.toString()).doesNotContain("Proteine alte");
    }

    @Test
    @DisplayName("the prompt asks for the figures and no comment, and its examples carry none")
    void noOpinionIsAskedFor() throws IOException {
        String source = source();
        String prompt = source.substring(source.indexOf("INSTRUCTIONS = \"\"\""),
                source.indexOf("\"\"\";", source.indexOf("INSTRUCTIONS = \"\"\"")));

        assertThat(prompt).doesNotContain("\"advice\"");
        assertThat(prompt).contains("No comment on the meal and no advice");
        assertThat(source)
                .as("the second check read the sentence: with the sentence gone, nothing is left for it here")
                .doesNotContain("secondCheck");
    }

    /**
     * The ceiling of the figures and the foods (03/11): the opinion is not back, the list of foods is - up to fifteen,
     * about forty tokens each, and a reply cut short would lose the whole meal.
     */
    @Test
    @DisplayName("the reply ceiling is the figures' and the foods', not an opinion's")
    void theReplyIsShort() throws IOException {
        assertThat(source()).contains("MAX_REPLY_TOKENS = 1_000;");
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
