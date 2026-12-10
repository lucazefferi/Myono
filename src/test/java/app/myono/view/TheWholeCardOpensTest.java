package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A fold opens from anywhere on its face, not only from its V (Luca, 30/09 for the cards of the day, and 10/12 for every
 * fold: «in qualsiasi pastiglia espandibile e richiudibile deve bastare toccarla per aprirla»). The rules live in pieghe.js
 * and are tried in mobile/tests/pieghe.test.mjs; here the two sides of the bond: the page loads the script, and the folds
 * whose V sits in a wrapper name their toggle with data-fold-face.
 */
class TheWholeCardOpensTest {

    private static String template(String name) throws Exception {
        return Files.readString(Path.of("src/main/resources/templates/" + name));
    }

    @Test
    @DisplayName("every page loads pieghe.js, and its rules have their node test")
    void thePageLoadsTheRule() throws Exception {
        assertThat(template("layout.html")).contains("<script th:src=\"@{/js/pieghe.js}\" defer></script>");
        assertThat(Path.of("mobile/tests/pieghe.test.mjs")).exists();
        assertThat(Files.readString(Path.of("src/main/resources/static/js/app.js")))
                .as("the old forward of the card head is gone: one rule, not two clicks")
                .doesNotContain(".week-plan > .card-head");
    }

    @Test
    @DisplayName("every card of the day with a fold names its V")
    void theCardsOfTheDayNameTheirV() throws Exception {
        Matcher card = Pattern.compile("<div class=\"card next-planned week-plan[^>]*>").matcher(template("fragments/week-strip.html"));
        int named = 0;
        while (card.find()) {
            if (card.group().contains("data-fold-face")) {
                assertThat(card.group()).contains("data-fold-face='.next-planned-more summary'");
                named++;
            }
        }
        assertThat(named).as("the session, the race, the test and the result cards").isEqualTo(4);
    }

    @Test
    @DisplayName("the wrappers around a fold name its toggle")
    void theWrappersNameTheirToggle() throws Exception {
        for (List<String> pair : List.of(
                List.of("fragments/plan-builder.html", "class=\"card plan-why-card\" data-fold-face=\"summary\""),
                List.of("fragments/nutrition-card.html", "th:data-fold-face=\"${formId != null} ? '[data-meal-past-toggle]'\""),
                List.of("fragments/memory-list.html", "th:data-fold-face=\"${entry.folds()} ? '.memory-row-fold summary'\""),
                List.of("fragments/box-comment.html", "th:data-fold-face=\"${boxAdvice.isLong()} ? '.advice-more summary'\""))) {
            assertThat(template(pair.get(0))).as(pair.get(0)).contains(pair.get(1));
        }
    }
}
