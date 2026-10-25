package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il cassetto ha i cinque gruppi di Luca (30/09), con i nomi scritti da lui, e le voci di sistema in fondo.
 *
 * <p><b>Prima</b> (taglio 9, 27/09, il mock 00): tre voci singole in cima, «Allenamenti», «Corpo e cibo», «Il tuo
 * coach» con le note, «Storico e record» con lo storico degli allenamenti, quattro voci dell'account. <b>Ora</b>: la
 * home, «I miei piani», «Azioni rapide», «Biometria e nutrizione», «Analisi e prestazioni», «Hybrx AI», e sotto,
 * piu' piccole, sincronizzazioni, profilo e .FIT. Tre voci si sono fuse con la pagina che le contiene, e la loro
 * porta sta dentro: lo storico nel calendario, le note nelle impostazioni del coach, i tuoi dati nel profilo
 * ({@link #theMergedEntriesHaveADoorInside}). Letto sulla pagina resa, voce per voce e nell'ordine.
 */
class TheDrawerHasTheMockGroupsTest {

    private static String drawer(String currentPath) {
        Map<String, Object> model = new HashMap<>();
        model.put("currentPath", currentPath);
        String page = LayoutPages.render("error/404", model, true);
        int start = page.indexOf("<aside class=\"menu-panel\"");
        return page.substring(start, page.indexOf("</aside>", start));
    }

    /** Le voci del cassetto nell'ordine, con il gruppo che le contiene ("" per le singole). */
    private static Map<String, List<String>> groups(String drawer) {
        Map<String, List<String>> found = new LinkedHashMap<>();
        String entries = drawer.substring(0, drawer.indexOf("menu-sep"));
        Matcher part = Pattern.compile("(?s)<details class=\"menu-group\"[^>]*>(.*?)</details>|<a class=\"menu-top\" href=\"([^\"]+)\"")
                .matcher(entries);
        int single = 0;
        while (part.find()) {
            if (part.group(2) != null) {
                found.computeIfAbsent("singole-" + single, k -> new ArrayList<>()).add(part.group(2));
                continue;
            }
            single++;
            String group = part.group(1);
            Matcher name = Pattern.compile("class=\"menu-label\">([^<]+)<").matcher(group);
            name.find();
            List<String> links = new ArrayList<>();
            Matcher href = Pattern.compile("<a href=\"([^\"]+)\"").matcher(group);
            while (href.find()) {
                links.add(href.group(1));
            }
            found.put(name.group(1), links);
        }
        return found;
    }

    @Test
    @DisplayName("le voci per gruppo, nell'ordine di Luca")
    void theGroups() {
        Map<String, List<String>> groups = groups(drawer("/dashboard"));

        assertThat(groups.keySet()).containsExactly("singole-0", "I miei piani", "Programmazione", "Azioni rapide",
                "Biometria e nutrizione", "Analisi e prestazioni", "Hybrx AI", "singole-6");
        assertThat(groups.get("singole-0")).containsExactly("/dashboard");
        assertThat(groups.get("I miei piani")).as("Luca, 03/10: «Piani di allenamento» e' la prima voce")
                .as("«Le mie schede» apre «Scegli la scheda», come il bottone della home (Luca, 24/10)")
                .containsExactly("/piani", "/programma", "/goals", "/allenamento");
        assertThat(groups.get("Programmazione"))
                .as("Luca, 30/09 sera: il calendario, gli orari, la settimana; la settimana e' andata il 09/10 (L7)")
                .containsExactly("/planned", "/orari");
        assertThat(groups.get("Azioni rapide"))
                .as("«Inizia un allenamento» e «Crea un allenamento» non ci sono piu' (24/10): «Scegli la scheda» la apre "
                        + "«Le mie schede», una voce sola (Luca)")
                .containsExactly("/check-up");
        assertThat(groups.get("Biometria e nutrizione"))
                .as("«Piano alimentare» sotto «Pasti e nutrizione», dritto alla scheda (Luca, 25/10: «Raggiungi voce qua»)")
                .containsExactly("/diet", "/diet#scheda-alimentare", "/weight", "/storico/infortuni");
        assertThat(groups.get("Analisi e prestazioni")).containsExactly("/storico/gare", "/storico/record");
        // «Osservazioni AI» ha la sua voce dal 03/10 (Luca: «metti una sezione ad hoc per raggiungerle»).
        assertThat(groups.get("Hybrx AI")).containsExactly("/coach", "/memory", "/chat");
        assertThat(groups.get("singole-6")).as("le voci di sistema, in fondo")
                .containsExactly("/connections", "/profile", "/import");
        assertThat(drawer("/dashboard")).as("niente «Abbonamento»: i pagamenti sono un segnaposto")
                .doesNotContainIgnoringCase("abbonamento");
    }

    @Test
    @DisplayName("le voci di sistema stanno in fondo, in un contenitore loro che il foglio rimpicciolisce")
    void theSystemEntriesAreSmaller() throws Exception {
        String drawer = drawer("/dashboard");
        String system = drawer.substring(drawer.indexOf("<div class=\"menu-system\">"), drawer.indexOf("menu-sep"));
        assertThat(system).contains("href=\"/connections\"").contains("href=\"/profile\"").contains("href=\"/import\"");
        Cascade css = Cascade.app();
        var entry = Cascade.chain("html", "body", "aside.menu-panel", "div.menu-system", "a.menu-top");
        assertThat(css.winner(entry, "font-size", Cascade.Context.PHONE).value()).isEqualTo("12px");
        assertThat(css.winner(entry, "min-height", Cascade.Context.PHONE).value()).as("piu' piccola la scritta, non il dito")
                .isEqualTo("44px");
    }

    @Test
    @DisplayName("un gruppo si apre da solo sulle sue pagine, anche su quelle che hanno la porta dentro a un'altra")
    void theGroupOpensOnItsPages() {
        assertThat(openGroup(drawer("/plans"))).as("la libreria non e' piu' una voce del menu (24/10): nessun gruppo si apre")
                .isNull();
        assertThat(openGroup(drawer("/sessions"))).as("lo storico si apre dal calendario").isEqualTo("Programmazione");
        assertThat(openGroup(drawer("/orari"))).isEqualTo("Programmazione");
        assertThat(openGroup(drawer("/check-up"))).isEqualTo("Azioni rapide");
        assertThat(openGroup(drawer("/storico/infortuni"))).isEqualTo("Biometria e nutrizione");
        assertThat(openGroup(drawer("/storico/record"))).isEqualTo("Analisi e prestazioni");
        assertThat(openGroup(drawer("/memory"))).as("le note si aprono dalle impostazioni del coach").isEqualTo("Hybrx AI");
        assertThat(openGroup(drawer("/connections"))).as("una voce di sistema non apre niente").isNull();
    }

    /**
     * Le tre voci fuse hanno la loro porta nella pagina che le contiene. Senza, lo storico, le note e /privacy sarebbero
     * pagine senza strada: il difetto che SideMenuTest prende per /import, qui per tre pagine.
     */
    @Test
    @DisplayName("lo storico, le note e i tuoi dati si aprono dalla pagina in cui il cassetto li ha fusi")
    void theMergedEntriesHaveADoorInside() throws Exception {
        assertThat(markup("training/planned.html")).contains("th:href=\"@{/sessions}\"");
        assertThat(markup("ai/coach.html")).contains("th:href=\"@{/memory}\"");
        assertThat(markup("user/profile.html")).contains("th:href=\"@{/privacy}\"");
        assertThat(drawer("/privacy")).as("su /privacy si accende la voce che ci porta")
                .containsPattern("href=\"/profile\"\\s+aria-current=\"page\"");
    }

    /** Il template senza i commenti: un collegamento citato in un commento non e' una porta. */
    private static String markup(String template) throws java.io.IOException {
        return java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/templates/" + template))
                .replaceAll("(?s)<!--.*?-->", "");
    }

    private static String openGroup(String drawer) {
        Matcher open = Pattern.compile("(?s)<details class=\"menu-group\"[^>]*\\sopen[^>]*>.*?class=\"menu-label\">([^<]+)<")
                .matcher(drawer);
        return open.find() ? open.group(1) : null;
    }

    /**
     * Dentro una conversazione il cassetto e la barra dicono «Chat» (regole B5, DA-FARE §23; Luca, 02/10). Fino ad
     * allora si accendevano solo su {@code /chat}, e {@code /chat/{id}} - dove si sta di piu' - non diceva dove si era.
     */
    @Test
    @DisplayName("in una conversazione il cassetto e la barra segnano la chat")
    void aConversationIsTheChat() {
        String conversation = "/chat/7f0c1a2b-1111-2222-3333-444455556666";
        String drawer = drawer(conversation);
        assertThat(drawer).containsPattern("<a href=\"/chat\"\\s+aria-current=\"page\"");
        assertThat(drawer).containsPattern("(?s)<details class=\"menu-group\"\\s+open=\"open\">(?:(?!</details>).)*href=\"/chat\"");

        Map<String, Object> model = new HashMap<>();
        model.put("currentPath", conversation);
        String page = LayoutPages.render("error/404", model, true);
        assertThat(page).containsPattern("<a class=\"bar-icon\" href=\"/chat\"[^>]*aria-current=\"page\"");

        assertThat(drawer("/chatbot")).as("solo /chat e quello che sta sotto, non un nome che comincia uguale")
                .doesNotContainPattern("<a href=\"/chat\"\\s+aria-current=\"page\"");
    }
}
