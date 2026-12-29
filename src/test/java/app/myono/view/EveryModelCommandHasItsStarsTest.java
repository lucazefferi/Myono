package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Every command that spends the model wears the three stars (12/12, Luca: «ogni comando che consuma AI deve avere stelline»,
 * «Stelline devono essere sempre 3», «Stelline animate ovunque come in home»).
 *
 * <p>A fact about the source: for every road that calls the model, the form or the button that sends it carries the stars - the
 * {@code ai} icon, three stars that twinkle by themselves ({@code ico-ai}). A new road that calls the model enters {@link #ROADS},
 * and its command gets the stars.
 */
class EveryModelCommandHasItsStarsTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /** The roads that call the model when a command is pressed, as the templates write them, and the template. */
    private static final Map<String, String> ROADS = Map.ofEntries(
            Map.entry("@{/chat/messages}", "chat/index.html"),
            Map.entry("@{'/chat/onto/' + ${sid}}", "fragments/last-session.html"),
            Map.entry("@{/nutrition}", "fragments/nutrition-card.html"),
            Map.entry("@{/diet/scan}", "diet/plan.html"),
            Map.entry("@{/plans/import}", "plan/new.html"),
            Map.entry("@{/plans/new/draft}", "plan/new.html"),
            Map.entry("@{/plans/new/revise}", "fragments/plan-create.html"),
            Map.entry("@{/plans/new/run}", "plan/new.html"),
            Map.entry("@{/plans/new/other}", "plan/new.html"),
            Map.entry("@{/planned/ripianifica}", "training/planned.html"),
            Map.entry("@{/piani/nuovo/chi}", "training/plan-who.html"),
            Map.entry("@{/piani/nuovo/come}", "training/plan-words.html"),
            Map.entry("@{/piani/nuovo/schede}", "training/plan-cards.html"),
            Map.entry("@{/piani/proposta/cambia}", "training/plan-proposal.html"),
            Map.entry("/spiega'}", "reports/report.html"));

    private static final Pattern STARS = Pattern.compile("icon\\('ai'\\)");

    @Test
    @DisplayName("ogni modulo o bottone che manda una strada del modello ha le tre stelline")
    void everyModelCommandHasItsStars() throws IOException {
        List<String> bare = new ArrayList<>();
        for (Map.Entry<String, String> road : ROADS.entrySet()) {
            String page = withoutComments(Files.readString(TEMPLATES.resolve(road.getValue())));
            int at = page.indexOf(road.getKey());
            assertThat(at).as(road.getValue() + " manda " + road.getKey()).isGreaterThanOrEqualTo(0);
            int tagStart = page.lastIndexOf('<', at);
            String tag = page.substring(tagStart + 1, tagStart + 7);
            String close = tag.startsWith("button") ? "</button>" : "</form>";
            String element = page.substring(tagStart, page.indexOf(close, at));
            // A form's button can sit outside it and name it (form="id"): that button is the command.
            Matcher id = Pattern.compile("^<form[^>]*\\bid=\"([^\"]+)\"").matcher(element);
            if (!STARS.matcher(element).find() && id.find()) {
                int named = page.indexOf("form=\"" + id.group(1) + "\"");
                element = named < 0 ? element : page.substring(page.lastIndexOf('<', named), page.indexOf("</button>", named));
            }
            if (!STARS.matcher(element).find()) {
                bare.add(road.getValue() + " " + road.getKey());
            }
        }
        assertThat(bare).as("un comando che chiama il modello senza le stelline").isEmpty();
    }

    @Test
    @DisplayName("le stelline sono tre e brillano da sé")
    void threeStarsThatTwinkle() throws IOException {
        String icons = Files.readString(TEMPLATES.resolve("fragments/icons.html"));
        Matcher ai = Pattern.compile("th:case=\"'ai'\" class=\"ico ico-ai\"([\\s\\S]*?)</span>").matcher(icons);
        assertThat(ai.find()).isTrue();
        assertThat(withoutComments(ai.group(1)).split("<path", -1)).hasSize(4);
        assertThat(Files.readString(Path.of("src/main/resources/static/css/app.css")))
                .contains(".ico-ai > svg, .ico-magic > svg {");
    }

    private static String withoutComments(String markup) {
        return markup.replaceAll("(?s)<!--/\\*.*?\\*/-->", "");
    }
}
