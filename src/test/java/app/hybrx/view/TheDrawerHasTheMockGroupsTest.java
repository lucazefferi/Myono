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
 * Il cassetto ha i gruppi del mock, con l'aspetto di sempre (taglio 9, 27/09, T9-D1; il mock 00).
 *
 * <p><b>Prima</b>: «Attività programmate» dentro «Allenamenti», con un sottogruppo «Piano di allenamento AI»
 * dentro al gruppo; le schede in un gruppo loro; «Alimentazione» come gruppo, mentre dal taglio 6 è il nome di
 * una pagina; le note da sole, lontane dal coach. <b>Ora</b>: le tre di oggi in cima, un gruppo per
 * l'allenamento senza annidare, «Corpo e cibo», il coach con le note, lo storico com'era - con gli infortuni,
 * che Luca ha chiesto lì e il mock mette altrove -, le quattro dell'account singole. Letto sulla pagina resa,
 * voce per voce e nell'ordine.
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
    @DisplayName("le voci per gruppo, nell'ordine del mock")
    void theGroups() {
        Map<String, List<String>> groups = groups(drawer("/dashboard"));

        assertThat(groups.keySet()).containsExactly("singole-0", "Allenamenti", "Corpo e cibo", "Il tuo coach",
                "Storico e record", "singole-4");
        assertThat(groups.get("singole-0")).containsExactly("/dashboard", "/check-up", "/planned");
        assertThat(groups.get("Allenamenti")).containsExactly("/programma", "/programmazione", "/goals",
                "/plans#schede", "/plans#nuova", "/plans#schede");
        assertThat(groups.get("Corpo e cibo")).containsExactly("/diet", "/weight");
        assertThat(groups.get("Il tuo coach")).containsExactly("/coach", "/chat", "/memory");
        assertThat(groups.get("Storico e record"))
                .as("con gli infortuni: la richiesta scritta vince sul mock")
                .containsExactly("/storico/gare", "/sessions", "/storico/record", "/storico/infortuni");
        assertThat(groups.get("singole-4")).containsExactly("/profile", "/connections", "/import", "/privacy");
    }

    @Test
    @DisplayName("un gruppo si apre da solo sulle sue pagine: le schede in «Allenamenti», le note nel coach")
    void theGroupOpensOnItsPages() {
        assertThat(openGroup(drawer("/plans"))).isEqualTo("Allenamenti");
        assertThat(openGroup(drawer("/memory"))).isEqualTo("Il tuo coach");
        assertThat(openGroup(drawer("/weight"))).isEqualTo("Corpo e cibo");
        assertThat(openGroup(drawer("/planned"))).as("una voce singola non apre niente").isNull();
    }

    private static String openGroup(String drawer) {
        Matcher open = Pattern.compile("(?s)<details class=\"menu-group\"[^>]*\\sopen[^>]*>.*?class=\"menu-label\">([^<]+)<")
                .matcher(drawer);
        return open.find() ? open.group(1) : null;
    }
}
