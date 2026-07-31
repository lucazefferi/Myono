package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The side menu is the map of the application, and a map is only worth having if it is honest.
 *
 * <p>Two ways it can lie. It can point somewhere that does not exist — a menu entry that 404s costs
 * the athlete a page load to learn nothing — and it can pretend something is ready when it is not.
 * The menu lists eleven sections, several of which are still being built, so the entries behind
 * those are rendered as plain text with a badge instead of as links. Both properties live in a
 * template rather than in any Java class, which is why this test reads the template.
 *
 * <p>The route list is not hard-coded here: it is scraped from the controllers, so a link added to
 * the menu for a page nobody wrote fails, and a page that is later deleted fails too.
 */
class SideMenuTest {

    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path CONTROLLERS = Path.of("src/main/java/app/koraei/controller");

    /** The drawer, from its opening tag to its close. */
    private static final Pattern DRAWER =
            Pattern.compile("<aside class=\"menu-panel\".*?</aside>", Pattern.DOTALL);

    private static final Pattern HREF = Pattern.compile("th:href=\"@\\{'?([^'}\"]+)'?}\"");

    /** The whole argument list, because a mapping may carry several paths: {@code {"/", "/dashboard"}}. */
    private static final Pattern GET_MAPPING = Pattern.compile("@GetMapping\\(([^)]*)\\)");

    private static final Pattern QUOTED = Pattern.compile("\"([^\"]*)\"");

    private String drawer() throws IOException {
        Matcher drawer = DRAWER.matcher(Files.readString(LAYOUT, StandardCharsets.UTF_8));
        assertThat(drawer.find()).as("no <aside class=\"menu-panel\"> in the layout").isTrue();
        return drawer.group();
    }

    @Test
    @DisplayName("the eleven sections are all there, numbered in order")
    void listsElevenNumberedSections() throws IOException {
        Matcher number = Pattern.compile("<span class=\"menu-num\">(\\d+)</span>")
                .matcher(drawer());

        List<String> found = new ArrayList<>();
        while (number.find()) {
            found.add(number.group(1));
        }

        assertThat(found)
                .as("the menu is the eleven sections of the specification, in their order")
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11");
    }

    /**
     * Every destination in the menu is a page that exists.
     *
     * <p>In-page anchors count as their page: {@code /dashboard#strava-card} is a link to the
     * dashboard, and whether that fragment is on it is the dashboard template's business.
     */
    @Test
    @DisplayName("no menu entry points at a page nobody wrote")
    void everyLinkLeadsSomewhereReal() throws IOException {
        Set<String> routes = mappedRoutes();
        assertThat(routes).as("scraping the controllers found nothing, so this test proves nothing")
                .contains("/dashboard", "/profile", "/goals");

        Matcher href = HREF.matcher(drawer());
        List<String> broken = new ArrayList<>();
        while (href.find()) {
            String target = href.group(1);
            // The language switch is @{''(lang=...)} - the current page, whichever it is.
            if (target.isBlank() || target.startsWith("(")) {
                continue;
            }
            String path = target.split("#")[0];
            if (!path.isEmpty() && !routes.contains(path)) {
                broken.add(target);
            }
        }

        assertThat(broken).as("menu entries with no controller behind them").isEmpty();
    }

    /**
     * An entry for something not built yet must not be a link.
     *
     * <p>This is the rule that keeps the menu honest while the remaining sections land: as each one
     * ships, its {@code menu-soon} span becomes an {@code <a>} and the badge goes. What must never
     * happen is the reverse — a link left pointing at a section that was never wired up.
     */
    @Test
    @DisplayName("an unbuilt entry is text with a badge, never a link")
    void unbuiltEntriesAreNotLinks() throws IOException {
        Matcher soon = Pattern.compile("<(\\w+)([^>]*\\bclass=\"[^\"]*menu-soon[^\"]*\"[^>]*)>")
                .matcher(drawer());

        List<String> found = new ArrayList<>();
        while (soon.find()) {
            assertThat(soon.group(1))
                    .as("a \"soon\" entry rendered as <%s>: it would be clickable", soon.group(1))
                    .isEqualTo("span");
            assertThat(soon.group(2)).doesNotContain("href");
            found.add(soon.group(2));
        }

        assertThat(found).as("no \"soon\" entries at all - has the markup been replaced?")
                .isNotEmpty();
        // Each one carries the badge, so the athlete is told why it does not respond to a tap.
        assertThat(drawer().split("menu-soon", -1).length - 1)
                .as("every unbuilt entry needs its badge")
                .isEqualTo(drawer().split("#\\{menu\\.soon}", -1).length - 1);
    }

    /** Every path a controller answers to for GET, prefixed where the class carries a mapping. */
    private static Set<String> mappedRoutes() throws IOException {
        Set<String> routes = new LinkedHashSet<>();
        try (Stream<Path> files = Files.list(CONTROLLERS)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                Matcher prefix = Pattern.compile("@RequestMapping\\(\"([^\"]*)\"\\)").matcher(source);
                String base = prefix.find() ? prefix.group(1) : "";

                Matcher mapping = GET_MAPPING.matcher(source);
                while (mapping.find()) {
                    Matcher path = QUOTED.matcher(mapping.group(1));
                    while (path.find()) {
                        String route = base + path.group(1);
                        routes.add(route.isEmpty() ? "/" : route);
                    }
                }
            }
        }
        return routes;
    }
}
