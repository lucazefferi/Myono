package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The eating card, and the four things about it that are invisible from a screenshot.
 *
 * <p>All four came out of the same request and they are about money rather than looks. Logging a meal
 * spends one of the athlete's daily AI interactions, so the card has to say so, has to offer the ways
 * of spending fewer, and must not send anybody down the expensive path by accident — which is exactly
 * what the old advice to "remove an entry to correct it" did, at the cost of a second interaction to
 * undo the first one's mistake.
 */
class NutritionCardTest {

    private static final Path CARD =
            Path.of("src/main/resources/templates/fragments/nutrition-card.html");
    private static final Path BOX =
            Path.of("src/main/resources/templates/fragments/box-comment.html");

    /**
     * The pencil, and that it posts to a route of its own.
     *
     * <p>The correction has to be its own action rather than a delete followed by a log: the second
     * calls a model, and the whole point is that fixing 150 g to 100 g is free.
     */
    @Test
    @DisplayName("every logged entry can be corrected without logging it again")
    void thePencilPostsToItsOwnRoute() throws IOException {
        String card = read(CARD);

        assertThat(card).contains("/correct'}");
        assertThat(card)
                .as("the description is editable too, or a row says 150 g while its figure says 100")
                .contains("name=\"description\"");
        assertThat(card).contains("name=\"kcal\"", "name=\"proteinG\"", "name=\"carbsG\"",
                "name=\"fatG\"", "name=\"waterMl\"");
    }

    /**
     * The correction form's bounds are in the markup as well as in Java.
     *
     * <p>Not instead of: the server drops anything out of range whatever the browser sends. These are
     * here so that a phone keyboard offers a number and a slip is caught before it is submitted.
     */
    @Test
    @DisplayName("the correction boxes carry the same ceilings the server enforces")
    void theFormDeclaresItsBounds() throws IOException {
        assertThat(read(CARD))
                .contains("name=\"kcal\" min=\"0\" max=\"10000\"")
                .contains("name=\"waterMl\" min=\"0\" max=\"20000\"");
    }

    /**
     * What each control costs, next to the control.
     *
     * <p>An athlete cannot economise on a budget nobody mentioned, and a limit met without warning
     * reads as the application breaking. So the meal input says what logging costs and the assessment
     * button says what pressing it costs — and the cost line names the two ways to spend less, because
     * a warning with no remedy is only a worry.
     */
    @Test
    @DisplayName("both controls that spend an interaction say so where they are")
    void theCostIsStatedAtThePointOfSpending() throws IOException {
        assertThat(read(CARD)).contains("#{nutrition.log.cost}");
        assertThat(read(BOX)).contains("#{nutrition.assessSoFar.cost}");

        Properties it = bundle("/messages_it.properties");
        assertThat(it.getProperty("nutrition.log.cost"))
                .as("the reminder has to name a way out, not only the price")
                .contains("una riga sola");
        assertThat(it.getProperty("nutrition.entry.edit.hint"))
                .as("and the free path has to say that it is free")
                .contains("nessuna interazione");
    }

    /**
     * The day the figures belong to, named above them.
     *
     * <p>A day of eating runs 05:00 to 05:00, so at one in the morning this card correctly shows what
     * the athlete would call yesterday. Without the day named, that is indistinguishable from a
     * counter that failed to reset — and it would be reported as one.
     */
    @Test
    @DisplayName("the counter says which day it is counting")
    void theDayIsNamed() throws IOException {
        assertThat(read(CARD)).contains("${nutritionDayName}");
    }

    @Test
    @DisplayName("the seven days before are there, with their macros, folded away")
    void theWeekBehindIsAvailable() throws IOException {
        String card = read(CARD);

        assertThat(card).contains("nutrition-history");
        assertThat(card).contains("${nutritionHistory}");
        // Amounts, not percentages: today's targets are not the ones that were in force on Tuesday.
        assertThat(card)
                .as("a bar here would compare last week's eating with this week's ceiling")
                .doesNotContain("nutrition-history-row\">\n            <span class=\"macro-track");
    }

    /**
     * The button that used to close the day is gone, and so are its two labels.
     *
     * <p>Asking for a verdict in the evening put the one actionable sentence at the only time of day
     * it was too late to act on. The reading of a finished day now arrives inside the next morning's
     * advice — one completion rather than two, and nothing for the athlete to remember. Leaving the
     * keys behind would leave the next person to wonder which of the two buttons was current.
     */
    @Test
    @DisplayName("nothing still refers to closing the day")
    void theCloseDayButtonIsFullyGone() throws IOException {
        assertThat(read(BOX)).doesNotContain("nutrition.closeDay");
        assertThat(read(CARD)).doesNotContain("nutrition.closeDay");
        assertThat(bundle("/messages_it.properties")).doesNotContainKey("nutrition.closeDay");
        assertThat(bundle("/messages.properties")).doesNotContainKey("nutrition.closeDay");
        assertThat(bundle("/messages.properties")).doesNotContainKey("nutrition.closeDay.again");
    }

    /**
     * The explainer must not still send people the expensive way round.
     *
     * <p>It ended with "remove an entry to correct it", which was true and is now the advice that
     * costs an extra interaction. Every key the card renders has to exist in both bundles, too: a
     * missing one is not a compile error, it is {@code ??explain.nutrition.cost_it??} on the athlete's
     * screen.
     */
    @Test
    @DisplayName("the explainer covers the whole mechanism, in both languages")
    void theExplainerIsCompleteAndCurrent() throws IOException {
        for (String bundle : new String[] {"/messages.properties", "/messages_it.properties"}) {
            Properties messages = bundle(bundle);
            assertThat(messages).containsKeys("explain.nutrition", "explain.nutrition.day",
                    "explain.nutrition.advice", "explain.nutrition.cost",
                    "nutrition.assessSoFar", "nutrition.assessSoFar.cost", "nutrition.log.cost",
                    "nutrition.entry.reused", "nutrition.entry.edit", "nutrition.entry.edit.save",
                    "nutrition.entry.edit.hint", "nutrition.entry.description",
                    "nutrition.history", "nutrition.history.nothing");
        }

        assertThat(bundle("/messages_it.properties").getProperty("explain.nutrition"))
                .as("the pencil exists now; sending them to delete and relog costs an interaction")
                .doesNotContain("rimuovila")
                .contains("matita");
        assertThat(bundle("/messages.properties").getProperty("explain.nutrition"))
                .doesNotContain("Remove an entry to correct it")
                .contains("pencil");
    }

    /** Every source the entry row can name has a label, including the one edits produce. */
    @Test
    @DisplayName("a corrected entry has something to call itself")
    void manualHasALabel() throws IOException {
        for (String bundle : new String[] {"/messages.properties", "/messages_it.properties"}) {
            assertThat(bundle(bundle))
                    .as("correcting an entry sets source=MANUAL, which the row then renders")
                    .containsKey("nutrition.source.manual");
        }
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static Properties bundle(String resource) throws IOException {
        Properties properties = new Properties();
        try (InputStream in = NutritionCardTest.class.getResourceAsStream(resource)) {
            assertThat(in).as("missing bundle %s", resource).isNotNull();
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
