package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The nutrition monitor lives on its own page, reached from the top bar.
 *
 * <p>It used to be the longest card on the dashboard: the day's counter, four macro rows, the targets
 * form, the meal box and the seven-day history, all under the training. Davide asked for it off the
 * homepage and behind a small icon in the bar, next to the colour control — eating is a question asked
 * several times a day, and none of those times is while reading a training chart.
 *
 * <p>The move is three things that have to stay true together, and each has been wrong once: the
 * dashboard must not still render the card, the bar must carry a way to the page, and every form inside
 * the card must come back to the page rather than to the old {@code /dashboard#nutrition} anchor.
 */
class NutritionPageTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/koraei/controller/NutritionController.java");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("the dashboard no longer draws the monitor")
    void theHomepageIsLighterByOneCard() throws IOException {
        assertThat(read(TEMPLATES.resolve("dashboard/index.html")))
                .doesNotContain("fragments/nutrition-card");
    }

    @Test
    @DisplayName("the monitor has a page of its own, holding the same fragment")
    void theCardMovedRatherThanBeingRewritten() throws IOException {
        String page = read(TEMPLATES.resolve("nutrition/index.html"));

        assertThat(page)
                .as("the same fragment, not a second copy of it")
                .contains("~{fragments/nutrition-card :: nutritionCard}");
        assertThat(page).contains("<h1 class=\"page-title\"");
    }

    /**
     * The bar carries the way in.
     *
     * <p>Davide's arrow pointed between the colour control and the menu button, and asked for something
     * card-like with the word "nutrizione" small underneath, in Tiffany.
     */
    @Test
    @DisplayName("a Tiffany pill sits in the top bar, before the menu")
    void theBarCarriesThePill() throws IOException {
        String layout = read(TEMPLATES.resolve("layout.html"));
        int pill = layout.indexOf("class=\"nutri-pill\"");
        int burger = layout.indexOf("class=\"rbtn burger\"");

        assertThat(pill).as("the pill is in the layout").isGreaterThan(0);
        assertThat(burger).as("and it comes before the menu button").isGreaterThan(pill);
        assertThat(layout).contains("~{fragments/icons :: icon('nutrition')}");
        assertThat(layout).contains("class=\"nutri-pill-word\"");
    }

    /**
     * The colour, and the reason this test exists at all.
     *
     * <p>Written as a bare {@code .nutri-pill} the rule lost to {@code nav.top a}, which scores a class
     * and two elements, and the pill rendered the same grey as everything else in the bar. The selector
     * has to be at least as specific, so the test pins the nesting rather than the declaration.
     */
    @Test
    @DisplayName("the pill's colour beats the bar's grey")
    void theTiffanySticks() throws IOException {
        String css = read(CSS);

        assertThat(css).contains("--nutri:");
        assertThat(css)
                .as("nested under nav.top, or nav.top a greys it")
                .contains("nav.top .nutri-pill {")
                .contains("color: var(--nutri);");
    }

    /** Nothing inside the card may send the athlete back to the homepage. */
    @Test
    @DisplayName("every form on the monitor comes back to the monitor")
    void theFormsStayOnThePage() throws IOException {
        String controller = read(CONTROLLER);

        assertThat(controller)
                .as("the old anchor is gone")
                .doesNotContain("/dashboard#nutrition");
        assertThat(controller).contains("return \"redirect:/nutrition\";");
        assertThat(controller).contains("@GetMapping(\"/nutrition\")");
    }
}
