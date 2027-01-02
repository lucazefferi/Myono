package app.myono.view;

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
 * Il cassetto ha la home e sei gruppi (25/10, DA-FARE §45: dalla mappatura delle funzioni e dai mock, la B). Fino ad
 * allora i cinque gruppi di Luca (30/09), con i nomi scritti da lui, e le voci di sistema in fondo.
 *
 * <p><b>Prima</b> (taglio 9, 27/09, il mock 00): tre voci singole in cima, «Allenamenti», «Corpo e cibo», «Il tuo
 * coach» con le note, «Storico e record» con lo storico degli allenamenti, quattro voci dell'account. <b>Ora</b>: la
 * home, «I miei piani», «Azioni rapide», «Biometria e nutrizione», «Analisi e prestazioni», «Myono AI», e sotto,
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
        // The head's photo and name open the profile since 14/12: that is not an entry.
        int head = entries.indexOf("class=\"menu-me\"");
        if (head >= 0) {
            entries = entries.substring(entries.indexOf("</a>", head));
        }
        Matcher part = Pattern.compile("(?s)<details class=\"menu-group[^\"]*\"[^>]*>(.*?)</details>|<a class=\"menu-top[^\"]*\" href=\"([^\"]+)\"")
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
    @DisplayName("le voci per gruppo, nell'ordine del 25/10")
    void theGroups() {
        Map<String, List<String>> groups = groups(drawer("/dashboard"));

        // La home e sei gruppi (25/10, DA-FARE §45, dai mock la B): quello che si fa, in ordine.
        // Le analisi una voce sola con la goccia, dopo il corpo (25/10: «crea una voce a parte nel menu laterale»).
        // «Organizza» sotto la home dal 30/10 (Luca: «Nel menu laterale non è ancora presente la voce "organizza"»).
        // «Piani allenamento» sotto «Allenamento» dal 03/11 (Luca: «Crea una voce nel menu laterale chiamata piani allenamento,
        // che sottintende la voce piani di allenamento e l'altra voce sottolineata», il calendario delle attività).
        // L'ordine del 06/11 (Davide: «Nuovo ordine menu laterale "home", "piano di allenamento" poi "organizza" e poi "le tue
        // schede" poi "corpo e nutrizione" poi "analisi" "obiettivi e gare" "coach" "dispositivi" "account"»), e «Allenamento»
        // si chiama «Le tue schede», e lo stesso giorno va subito sotto «Piano di allenamento», che era «Piani allenamento»
        // (Davide: «Le tue schede sì, va subito sotto il piano di allenamento»).
        assertThat(groups.keySet()).containsExactly("singole-0", "Feed", "Piano di allenamento", "Le tue schede", "Organizza",
                "Corpo e nutrizione", "Analisi e referti", "Obiettivi e gare", "Coach", "Dispositivi", "Account", "singole-10");
        // «Analisi» diventa «Analisi e referti», con la stessa goccia (Luca, 20/11): sotto, le analisi e i referti medici.
        assertThat(groups.get("Analisi e referti")).containsExactly("/analisi", "/referti");
        assertThat(groups.get("Organizza")).as("le regole della settimana, che era un foglio del calendario, e «Riorganizza»;"
                + " gli orari se ne sono andati il 13/11")
                .containsExactly("/organizza", "/planned?ripianifica=");
        // «Follower» subito sotto la home (13/12, Luca: «mettila in alto per prima sotto home»).
        assertThat(groups.get("singole-0")).containsExactly("/dashboard");
        // «Follower» is a fold since 14/12 (Luca: «Sotto la voce follower si apre e ci deve essere "follower" […] "Feed"»).
        assertThat(groups.get("Feed")).containsExactly("/persone", "/dashboard?tab=feed");
        // Il Cestino da solo in fondo (20/11, Davide: «una voce a parte nel menu laterale, chiamarla cestino»).
        assertThat(groups.get("singole-10")).containsExactly("/cestino");
        // «Schede palestra» e «Altre discipline» sotto «Inizia un allenamento» (06/11, Davide: «Schede palestra: dedicato solo
        // alla palestra / Altre discipline: tutte le altre schede»).
        // «Crea nuova scheda» sotto «Inizia un allenamento» (Luca, 03/12: «voglio un comando "crea nuova scheda" che permette
        // di creare nuove schede di qualsiasi disciplina»).
        assertThat(groups.get("Le tue schede")).as("lo storico allenamenti torna una voce sua (si apriva solo dal calendario)")
                .containsExactly("/allenamento", "/plans/crea", "/allenamento?schede=palestra", "/allenamento?schede=altre", "/sessions");
        // «Lascia anche inizia un allenamento anche se è ridondante» (Davide, 06/11).
        assertThat(drawer("/dashboard")).contains(">Inizia un allenamento<").contains(">Schede palestra<")
                .contains(">Altre discipline<");
        assertThat(groups.get("Piano di allenamento")).as("il calendario delle attività e i piani, che erano in «Allenamento»")
                .containsExactly("/planned", "/piani");
        assertThat(groups.get("Obiettivi e gare")).as("le gare in un gruppo solo: erano in «I miei piani» e in «Analisi»")
                .containsExactly("/goals", "/programma", "/storico/gare", "/storico/record");
        assertThat(groups.get("Corpo e nutrizione"))
                .as("il check-up qui («Azioni rapide» aveva una voce sola); «Piano alimentare» dritto alla scheda (25/10); "
                        + "lo storico dei pasti, il piano e il monitor, tre voci (22/11, «compartimentare ogni sezione»); il "
                        + "monitor è la scheda «Alimentazione» della home dal 14/12")
                .containsExactly("/check-up", "/diet/pasti", "/diet/piano", "/dashboard?tab=alimentazione", "/weight",
                        "/storico/infortuni");
        assertThat(groups.get("Coach")).as("la chat anche qui, oltre che nella barra (Luca: «Sì, tienili»)")
                .containsExactly("/chat", "/memory", "/coach");
        assertThat(groups.get("Dispositivi")).containsExactly("/connections", "/import");
        assertThat(groups.get("Account")).as("gli orari erano in «Organizza» dal 30/10 al 13/11; il messaggio del test si rilegge qui "
                + "(04/11), solo col percorso del test acceso, spento dal 02/01 (TheAppSaysNoBetaAndNamesOneStoreTest); «I tuoi "
                + "consensi» qui dal 28/11 («devono stare sotto account»); «Persone» dal 13/12, accanto al profilo")
                .containsExactly("/profile", "/consensi");
        assertThat(drawer("/dashboard")).as("niente «Abbonamento»: i pagamenti sono un segnaposto")
                .doesNotContainIgnoringCase("abbonamento");
    }

    @Test
    @DisplayName("le voci di sistema sono diventate «Dispositivi» e «Account»: niente doppioni in fondo")
    void theSystemEntriesAreGroupsNow() {
        String drawer = drawer("/dashboard");
        assertThat(drawer).doesNotContain("menu-system");
        String entries = drawer.substring(0, drawer.indexOf("menu-sep"));
        // The head's photo and name open the profile since 14/12: that is not an entry.
        int head = entries.indexOf("class=\"menu-me\"");
        if (head >= 0) {
            entries = entries.substring(entries.indexOf("</a>", head));
        }
        for (String page : List.of("/connections", "/profile", "/import")) {
            assertThat(entries.split("href=\"" + java.util.regex.Pattern.quote(page) + "\"", -1).length - 1)
                    .as("%s, una volta sola", page).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("un gruppo si apre da solo sulle sue pagine, anche su quelle che si raggiungono da dentro")
    void theGroupOpensOnItsPages() {
        assertThat(openGroup(drawer("/plans"))).as("la libreria delle schede si apre dalle schede del menu")
                .isEqualTo("Le tue schede");
        assertThat(openGroup(drawer("/sessions"))).isEqualTo("Le tue schede");
        assertThat(openGroup(drawer("/piani/nuovo"))).isEqualTo("Piano di allenamento");
        assertThat(openGroup(drawer("/planned"))).isEqualTo("Piano di allenamento");
        assertThat(openGroup(drawer("/storico/gare"))).isEqualTo("Obiettivi e gare");
        assertThat(openGroup(drawer("/check-up"))).isEqualTo("Corpo e nutrizione");
        assertThat(openGroup(drawer("/storico/infortuni"))).isEqualTo("Corpo e nutrizione");
        assertThat(openGroup(drawer("/memory"))).isEqualTo("Coach");
        assertThat(openGroup(drawer("/import"))).isEqualTo("Dispositivi");
        assertThat(openGroup(drawer("/orari"))).as("la pagina degli orari non c'è più (13/11)").isNull();
        assertThat(openGroup(drawer("/organizza"))).isEqualTo("Organizza");
        assertThat(openGroup(drawer("/privacy"))).as("i tuoi dati sono fusi nel profilo").isEqualTo("Account");
        assertThat(openGroup(drawer("/consensi"))).isEqualTo("Account");
        assertThat(drawer("/consensi")).containsPattern("<a href=\"/consensi\"\\s+aria-current=\"page\"");
        assertThat(openGroup(drawer("/dashboard"))).as("sulla home nessuno").isNull();
        assertThat(openGroup(drawer("/analisi/referto/1"))).isEqualTo("Analisi e referti");
        assertThat(openGroup(drawer("/referti/1"))).isEqualTo("Analisi e referti");
        assertThat(drawer("/analisi/ferritin")).containsPattern("<a href=\"/analisi\"\\s+aria-current=\"page\"");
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
        assertThat(page).containsPattern("<a class=\"bar-icon only-bento\" href=\"/chat\"[^>]*aria-current=\"page\"");

        assertThat(drawer("/chatbot")).as("solo /chat e quello che sta sotto, non un nome che comincia uguale")
                .doesNotContainPattern("<a href=\"/chat\"\\s+aria-current=\"page\"");
    }
}
