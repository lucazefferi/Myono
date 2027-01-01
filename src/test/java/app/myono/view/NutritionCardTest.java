package app.myono.view;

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
 * spends one of the athlete's daily AI interactions, so the card's «?» says so, and the card must not
 * send anybody down the expensive path by accident — which is exactly what the old advice to "remove an
 * entry to correct it" did, at the cost of a second interaction to undo the first one's mistake. (The
 * cost line under the meal input, with the ways of spending fewer, was struck out by Luca on 16/11.)
 */
class NutritionCardTest {

    private static final Path CARD =
            Path.of("src/main/resources/templates/fragments/nutrition-card.html");
    private static final Path BOX =
            Path.of("src/main/resources/templates/fragments/box-comment.html");

    /**
     * The pencil corrects the words, and nothing but the words.
     *
     * <p>It used to carry a box for the calories and one for each macronutrient, filled in by hand.
     * Davide, of that dialog: <i>"deve permettermi solo di modificare grammatura totale e testo, i
     * macro deve poi ricalcolarli lui. Nessuna modifica da solo i macro assunti se usa l'app apposta
     * per calcolarli"</i>. Nobody knows what 150 g of grilled beef is in grams of protein, and working
     * it out is what the application is for — so asking the athlete for it was asking them for the
     * answer they had opened the pencil to get.
     *
     * <p>Its own route rather than a delete followed by a log, still: this way the entry keeps its
     * place in the day, and words the athlete has logged before cost nothing to correct into.
     */
    @Test
    @DisplayName("the correction form takes the description and no figures")
    void thePencilCorrectsTheWordsOnly() throws IOException {
        String card = read(CARD);

        assertThat(card).contains("/correct'}");
        assertThat(card)
                .as("the grammage travels in the words: a meal is often several foods with a weight each")
                .contains("name=\"description\"");
        assertThat(card).doesNotContain("name=\"kcal\"").doesNotContain("name=\"proteinG\"")
                .doesNotContain("name=\"carbsG\"").doesNotContain("name=\"fatG\"")
                .doesNotContain("name=\"waterMl\"");
    }

    /**
     * And it is a textarea, because the thing being corrected is a sentence.
     *
     * <p>"150 g di carne di manzo grigliata e 100 g di hamburger di pollo" is 62 characters. In a
     * one-line box on a 390px phone that showed about half, and the half it cut was the end — where
     * the second food and its weight are.
     */
    @Test
    @DisplayName("the description field holds a whole meal, not half of one")
    void theDescriptionFieldFitsASentence() throws IOException {
        assertThat(read(CARD)).contains("<textarea name=\"description\"");
    }

    /**
     * The price of a meal is no longer written under «Registra un pasto».
     *
     * <p>It was, from the start: the cost line under the meal input said that logging spends an AI interaction and named
     * the two ways to spend less, because a limit met without warning reads as the application breaking. On 16/11 Luca
     * struck the paragraph out on a screenshot of the Home and wrote <i>«limita quel testo dalla sezione inserire nuovo
     * pasto»</i>: the form keeps «Con le quantità, anche a occhio.» and nothing else, in the Home fold and in the sheet of
     * {@code /diet} (one form, {@code mealForm}). The price is still said where it is asked about - the «?» of the card
     * ({@code explain.nutrition.cost}) - and the correction still says when it costs nothing. The coach tile lost its own
     * cost line on 29/09.
     */
    @Test
    @DisplayName("il modulo del pasto non dice piu' il costo; il «?» e la correzione si'")
    void theMealFormNoLongerStatesTheCost() throws IOException {
        assertThat(read(CARD)).as("la frase del costo sotto «Registra un pasto» e' tolta (Luca, 16/11)")
                .doesNotContain("nutrition.log.cost").doesNotContain("nutrition-cost");
        assertThat(read(BOX)).as("il bottone del coach non ha piu' la riga del costo (Luca, 29/09)")
                .doesNotContain("assessSoFar.cost");

        Properties it = bundle("/messages_it.properties");
        assertThat(it).as("la chiave se ne va con la frase").doesNotContainKey("nutrition.log.cost");
        assertThat(bundle("/messages.properties")).doesNotContainKey("nutrition.log.cost");
        assertThat(it.getProperty("nutrition.entry.edit.hint"))
                .as("one line beside the microphone (Davide, 01/01, the approved mock): what happens to the words. That a meal "
                        + "already logged costs nothing was the second sentence of a paragraph nobody read")
                .contains("ricalcolo io");
        // Dal 04/11 il «?» dice a cosa serve, non le regole (Luca: «non dobbiamo spiegare all'utente le logiche ma solo a cosa
        // gli serve»): il prezzo della correzione lo dicono le due frasi sopra, dove si spende.
        assertThat(it.getProperty("explain.nutrition.cost"))
                .as("the explainer says that it costs something of the plan's AI (a question, until 28/11)")
                .contains("usa un po' dell'AI del tuo piano");
    }

    /**
     * The day boundary is still explained, now that the day's name has gone from the card.
     *
     * <p>A day of eating runs 04:00 to 04:00, so at one in the morning this card correctly shows
     * what the athlete would call yesterday — and that is indistinguishable from a counter that
     * failed to reset. It used to be answered by the weekday printed above the figures; that line
     * was removed on request ("togli il giorno della settimana dal box"), so the fact lives in the
     * "?" alone and this test moved onto it rather than being deleted with the line it guarded.
     *
     * <p>The explainer also had to stop saying "the day the figures belong to is named above the
     * counter", which after the removal was a sentence stating something false — worse than one
     * merely out of date, because the next person acts on it.
     */
    @Test
    @DisplayName("the day a meal belongs to is still explained somewhere")
    void theDayBoundaryIsExplained() throws IOException {
        assertThat(read(CARD))
                .as("the explainer that carries the 04:00 boundary is on the card")
                .contains("#{explain.nutrition.day}");

        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            Properties messages = new Properties();
            try (var in = Files.newBufferedReader(
                    Path.of("src/main/resources/" + bundle), StandardCharsets.UTF_8)) {
                messages.load(in);
            }
            assertThat(messages.getProperty("explain.nutrition.day"))
                    .as("%s no longer says when the eating day starts", bundle)
                    .contains("04:00");
            assertThat(messages.getProperty("explain.nutrition.day"))
                    .as("%s still points at a weekday line that is no longer drawn", bundle)
                    .doesNotContain("above the counter")
                    .doesNotContain("Sopra al contatore");
        }
    }

    @Test
    @DisplayName("the days before are there, with their macros, in the history sheet")
    void theWeekBehindIsAvailable() throws IOException {
        String card = read(CARD);

        // Dal 30/10 il foglio è «Il tuo storico» (S, M, All, Macro / Kcal): le righe sono quelle di nutritionTrend.
        assertThat(card).contains("nutrition-history");
        assertThat(card).contains("th:fragment=\"history\"").contains("${t.rows()}");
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
                    "nutrition.assessSoFar",
                    "nutrition.entry.reused", "nutrition.entry.edit", "nutrition.entry.edit.save",
                    "nutrition.entry.edit.hint", "nutrition.entry.description",
                    "nutrition.history", "nutrition.history.nothing");
        }

        // The correction is the gesture that exists: sending them to delete and relog costs an interaction,
        // and since 26/09 (taglio 6) the pencil is not a command any more - the row opens its sheet, and the
        // pencil is only the mark of a typed meal (verifica delle regole, M4).
        // Dal 04/11 il «?» non spiega più come si corregge (dice a cosa serve la carta), ma non deve tornare a mandare alla
        // matita o a cancellare e riscrivere.
        assertThat(bundle("/messages_it.properties").getProperty("explain.nutrition"))
                .doesNotContain("rimuovila")
                .doesNotContain("matita");
        assertThat(bundle("/messages.properties").getProperty("explain.nutrition"))
                .doesNotContain("Remove an entry to correct it")
                .doesNotContain("pencil");
    }

    /**
     * Every source the entry row can name has a label, MANUAL included.
     *
     * <p>Nothing sets MANUAL any more — a correction is estimated from the corrected words, so it
     * comes back as TEXT. The label stays because the rows written while figures were typed by hand
     * are still in the database, are still those athletes' own numbers, and still say so on the card.
     * Dropping the key would render {@code ??nutrition.source.manual_it??} over somebody's dinner.
     */
    @Test
    @DisplayName("a hand-corrected entry from before still has something to call itself")
    void manualHasALabel() throws IOException {
        for (String bundle : new String[] {"/messages.properties", "/messages_it.properties"}) {
            assertThat(bundle(bundle)).containsKey("nutrition.source.manual");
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
