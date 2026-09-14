package app.hybrx.view;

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
    private static final Path CONTROLLERS = Path.of("src/main/java/app/hybrx/controller");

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

    /**
     * Sixteen, and each one a line rather than a heading with things under it.
     *
     * <p>The number is a style rule, not a target: the menu was once a table of contents with
     * sub-entries and sub-sub-entries, and this is what keeps it a list somebody can glance down.
     * It moves when entries are deliberately added — most recently the four the bottom bar already
     * carried. The old reasoning was that a menu must not repeat the bar; it was not wrong so much
     * as incomplete, because an icon says where it goes only to somebody who has already learnt what
     * it means. "C'è qualche punto dove si salva l'altezza della persona? mi ricordavo di sì, non
     * c'è più" — it was in the profile all along, behind a silhouette in the bottom bar. The bar is
     * the shortcut for a thumb; the menu is the index for a name.
     *
     * <p>La diciassettesima è il programma di preparazione. Aggiunta di proposito e non di straforo:
     * è raggiungibile anche dalla carta "la tua settimana", ma quella è la pagina delle sedute
     * pianificate e ci si arriva per programmare la settimana, non per chiedersi dove si vuole
     * arrivare fra tre mesi. Una destinazione che esiste da un punto solo dell'applicazione è una
     * destinazione che si trova per caso.
     */
    @Test
    @DisplayName("seventeen entries, and every one of them leaves the menu")
    void listsFlatEntries() throws IOException {
        String drawer = drawer();

        // Only the entries: everything above the LAST separator. The list is in five blocks now —
        // what I train, who trains me, how I am, where the workouts come from, who I am — with a
        // hairline between them, so the first separator is no longer the end of the list. Below the
        // last one are the language switch and the logout, which are the drawer's footer rather
        // than destinations in it.
        String entries = drawer.substring(0, drawer.lastIndexOf("<span class=\"menu-sep\">"));
        long links = Pattern.compile("<a th:href=\"@\\{[^}]+}\"").matcher(entries).results().count();

        assertThat(links)
                .as("the menu is seventeen destinations, one line each")
                .isEqualTo(17);
        // Una voce sola per "cosa ho fatto", e non due. Lo storico legge le due tabelle in una
        // UNION - palestra e attivita' importate, in ordine di data, deduplicate - quindi un
        // secondo elenco degli stessi allenamenti sotto un secondo nome era un elenco di troppo:
        // qualunque delle due si aprisse, restava da chiedersi cosa contenesse l'altra.
        assertThat(entries)
                .as("one entry for the history, which already holds both kinds")
                .contains("th:href=\"@{/sessions}\"")
                .doesNotContain("th:href=\"@{/activities}\"");
        assertThat(entries)
                .as("everything the bottom bar reaches is here by name too, not only as an icon")
                .contains("th:href=\"@{/dashboard}\"")
                .contains("th:href=\"@{/chat}\"")
                .contains("th:href=\"@{/plans}\"")
                .contains("th:href=\"@{/profile}\"")
                .contains("th:href=\"@{/check-up}\"");
    }

    /**
     * The .FIT import is in the menu, because for a while it was in nothing at all.
     *
     * <p>The count above is a style rule — one line per entry, nothing nested — and a count is happy
     * to be satisfied by the wrong eleven. What actually went wrong was the other direction, and no
     * test here could see it: the upload page, its queue, its parser and their own tests were all
     * present and working, and the only way to reach any of it was to type {@code /import} into the
     * address bar. It left the dashboard when the upload moved off it, and it left this menu when the
     * menu was flattened — two sensible commits that between them removed the last door to a feature.
     *
     * <p>So a route that the athlete has no other way of reaching gets named here rather than counted.
     * If the menu is reorganised again, this fails instead of quietly orphaning the page a second
     * time.
     */
    @Test
    @DisplayName("the .FIT import has a way in")
    void theImportPageIsReachable() throws IOException {
        assertThat(drawer())
                .as("nothing else in the interface links to /import: if the menu drops it, it is gone")
                .contains("th:href=\"@{/import}\"");
    }

    /**
     * The property this test exists for, after the tree was tried and rejected.
     *
     * <p>The drawer briefly nested {@code <details>} inside itself: numbered sections that expanded
     * onto sub-entries. It read as a table of contents rather than a menu, and opening a section
     * shifted everything below it while the athlete was reaching for something else. A menu's job is
     * to get you out of the menu, so nothing in here expands.
     */
    @Test
    @DisplayName("nothing in the drawer expands in place")
    void nothingExpandsInsideTheDrawer() throws IOException {
        assertThat(drawer())
                .as("an entry that opens inside the menu is the thing this replaced")
                .doesNotContain("<details")
                .doesNotContain("menu-num")
                .doesNotContain("menu-sub");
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
