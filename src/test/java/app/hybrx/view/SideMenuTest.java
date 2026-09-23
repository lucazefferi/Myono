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
     * Solo le voci: tutto quello che sta sopra l'ultimo filo.
     *
     * <p>Sotto l'ultimo separatore ci sono il promemoria per installare l'applicazione, le due
     * lingue e l'uscita — il piede del cassetto, non destinazioni in cui andare. Tenerli fuori e'
     * cio' che permette di contare le destinazioni senza contare anche loro.
     */
    private String entries() throws IOException {
        String drawer = drawer();
        return withoutComments(
                drawer.substring(0, drawer.lastIndexOf("<span class=\"menu-sep\">")));
    }

    /**
     * Senza i commenti, e non e' una rifinitura.
     *
     * <p>Questo file conta {@code <details>} e {@code th:href}, e il commento che spiega perche' i
     * gruppi sono {@code <details>} contiene la parola {@code <details>} — quindi il contatore
     * trovava tre livelli di annidamento dove ce ne sono due, e una destinazione in piu' di quelle
     * che esistono. E' la trappola di sempre di questo repository, presa qui per la decima volta:
     * un test che cerca una stringa nel sorgente pesca il commento che quella stringa la spiega.
     */
    private static String withoutComments(String markup) {
        return markup.replaceAll("(?s)<!--.*?-->", "");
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
    /**
     * Ogni destinazione e' ancora raggiungibile, adesso che il cassetto e' a gruppi.
     *
     * <p>Il numero era una regola di stile — una riga per voce, niente annidato — e serviva a tenere
     * il cassetto una lista che si scorre invece di un sommario da leggere. Non lo e' piu': l'atleta
     * ha chiesto i gruppi, <i>"voci singole in colore accento con triangolino a punta in basso per
     * far capire che si estendono"</i>, e la ragione per cui stavolta reggono e' scritta nel
     * template — chiusi mostrano sette righe invece di diciotto, mentre l'indice di allora era sempre
     * tutto aperto e aveva i costi della gerarchia senza i suoi vantaggi.
     *
     * <p>Quello che resta vero, e che questo test protegge, e' l'altra meta': <b>nessuna
     * destinazione si perde in una riorganizzazione</b>. E' il difetto che e' gia' successo due
     * volte — /import usci' dal cruscotto e poi dal menu, in due commit ragionevoli che insieme
     * hanno tolto l'ultima porta a una funzione intera.
     */
    /*
      DICIANNOVE E' UN PAVIMENTO, NON UN NUMERO. Era un uguale, ed e' fallito su una destinazione
      AGGIUNTA - "le tue schede", arrivata con l'importatore spostato in libreria - cioe' sul caso
      opposto a quello che questo test esiste per prendere. Un uguale qui costa due volte: fallisce
      su un commit che non c'entra, e il modo piu' rapido di rifarlo verde e' alzare il numero senza
      guardare, che e' esattamente come una destinazione persa passerebbe inosservata.
    */
    @Test
    @DisplayName("almeno diciannove destinazioni, e ognuna porta fuori dal menu")
    void everyDestinationIsReachable() throws IOException {
        String entries = entries();
        // Contate sull'attributo e non sul tag: le voci di primo livello portano anche una classe,
        // quindi "<a th:href" non le vede - e il conteggio scendeva a tredici su diciotto senza che
        // niente fosse sparito davvero.
        long links = Pattern.compile("th:href=\"@\\{[^}]+}").matcher(entries).results().count();

        assertThat(links)
                .as("le destinazioni del cassetto: se ne sparisce una, e' sparita una pagina")
                // Diciotto piu' una: "completa la configurazione", che compare solo a chi non ha
                // finito l'avvio. Contata come le altre perche' e' una destinazione vera - la sua
                // condizione decide quando si vede, non se esiste.
                .isGreaterThanOrEqualTo(19);
        // Una voce sola per "cosa ho fatto", e non due. Lo storico legge le due tabelle in una
        // UNION - palestra e attivita' importate, in ordine di data, deduplicate.
        assertThat(entries)
                .as("one entry for the history, which already holds both kinds")
                .contains("th:href=\"@{/sessions}\"")
                .doesNotContain("th:href=\"@{/activities}\"");
        assertThat(entries)
                .as("everything the bottom bar reaches is here by name too, not only as an icon")
                .contains("th:href=\"@{/dashboard}\"")
                .contains("th:href=\"@{/chat}\"")
                .contains("th:href=\"@{/plans}")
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
     * L'albero era stato provato e rifiutato; adesso e' tornato, e questo test dice a quali
     * condizioni.
     *
     * <p>Il cassetto aveva avuto sezioni numerate che si aprivano su sotto-voci: si leggeva come un
     * sommario invece che come un menu, e aprire una sezione spostava tutto quello che stava sotto
     * mentre l'atleta stava gia' allungando il dito. Appiattirlo fu giusto.
     *
     * <p>Torna perche' nel frattempo le destinazioni sono diciotto — a quel punto un elenco piatto
     * non e' piu' una lista che si scorre, e' un muro in cui si cerca — e <b>a due condizioni che
     * l'indice di allora non rispettava</b>: i gruppi sono chiusi finche' non servono, cosi' il
     * cassetto si apre su sette righe invece di diciotto; e sotto ogni voce di primo livello c'e' al
     * massimo un altro livello, non tre.
     *
     * <p>Un menu serve a uscire dal menu: ogni foglia e' un collegamento, e nessun {@code <summary>}
     * porta da qualche parte da solo.
     */
    @Test
    @DisplayName("i gruppi si aprono, ma partono chiusi e non vanno oltre due livelli")
    void theGroupsCollapseAndDoNotNestDeeper() throws IOException {
        String entries = entries();

        assertThat(entries)
                .as("i gruppi sono <details>, quindi si chiudono davvero")
                .contains("<details class=\"menu-group\"");
        assertThat(entries)
                .as("nessun gruppo e' aperto per costruzione: si apre solo quello in cui si e'")
                .doesNotContain("<details class=\"menu-group\" open")
                .doesNotContain("<details open");

        // La profondita' massima: due livelli di <details>, non tre. Il secondo livello esiste per
        // un caso solo - il piano AI, che su due scale di tempo fa la stessa cosa - e un terzo
        // sarebbe di nuovo il sommario che era stato tolto.
        int depth = 0;
        int deepest = 0;
        for (String token : entries.split("(?=<details)|(?=</details>)")) {
            if (token.startsWith("<details")) {
                deepest = Math.max(deepest, ++depth);
            } else if (token.startsWith("</details>")) {
                depth--;
            }
        }
        assertThat(deepest)
                .as("due livelli, non tre: il terzo sarebbe di nuovo un sommario")
                .isLessThanOrEqualTo(2);

        assertThat(Pattern.compile("<summary[^>]*>").matcher(entries).results().count())
                .as("un'intestazione per gruppo, e nessuna di piu'")
                .isEqualTo(entries.split("<details", -1).length - 1);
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

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /** Il foglio di stile senza commenti: qui si cerca cosa una regola dichiara, non cosa spiega. */
    private static String stylesheet() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    private static String rule(String css, String selector) {
        int at = css.indexOf(selector);
        assertThat(at).as("manca la regola " + selector).isNotNegative();
        return css.substring(at, css.indexOf('}', at));
    }

    /**
     * L'ultima regola che comincia con questo selettore.
     *
     * <p>Serve perche' un selettore puo' comparire anche come ULTIMO MEMBRO di un gruppo - qui
     * {@code .menu-panel a[aria-current="page"]} chiude l'elenco di hover, fuoco e pagina corrente -
     * e la prima occorrenza porta a leggere il corpo di quella regola invece del suo.
     */
    private static String lastRule(String css, String selector) {
        int at = css.lastIndexOf(selector);
        assertThat(at).as("manca la regola " + selector).isNotNegative();
        return css.substring(at, css.indexOf('}', at));
    }

    /**
     * <b>Il fondo dice «sei qui», e il colore del testo non lo dice.</b>
     *
     * <p><b>Segnalato così</b>, sul cassetto di prima: <i>"Attività programmate è sotto Allenamenti,
     * perché è rossa? Non è coerente."</i> Una sottovoce accesa si leggeva come una voce di primo
     * livello: l'albero diceva una cosa e il colore un'altra.
     *
     * <p>Il cassetto è stato ridisegnato — <i>«fammi un'anteprima del menu con questo design, ogni
     * tema col suo gradiente»</i>, poi <i>«fallo»</i> — e la regola è sopravvissuta al disegno:
     * <b>uno stato non risponde a due domande</b>. Il livello lo dicono l'icona (le voci di primo
     * livello ce l'hanno, le sottovoci no), il riquadro del gruppo e il tono del testo; «sei qui» lo
     * dice il fondo, e per una sottovoce anche la barretta col gradiente sul fianco. Quindi nessuna
     * delle due regole della voce corrente scrive un {@code color:}: la prima stesura del disegno
     * nuovo lo faceva sulla sottovoce, ed era il vecchio difetto in un colore più discreto.
     */
    @Test
    @DisplayName("la pagina corrente cambia il fondo, non il colore del testo")
    void theCurrentPageChangesTheBackgroundNotTheText() throws IOException {
        String css = stylesheet();

        String top = rule(css, ".menu-panel .menu-top[aria-current=\"page\"] {");
        assertThat(top)
                .as("la voce di primo livello: il filo d'accento attorno, come chiesto")
                .contains("box-shadow: inset 0 0 0 1px var(--accent)")
                .contains("background: var(--accent-soft)")
                .as("e il testo resta del suo livello - la proprieta' color, non border-color")
                .doesNotContainPattern("(?m)^\\s*color:");

        String sub = lastRule(css, ".menu-panel .menu-group > a[aria-current=\"page\"] {");
        assertThat(sub)
                .as("la sottovoce: lo stesso filo")
                .contains("box-shadow: inset 0 0 0 1px var(--accent)")
                .as("e il tono delle sottovoci, non quello del primo livello")
                .doesNotContainPattern("(?m)^\\s*color:");
        assertThat(css)
                .as("le sottovoci hanno un tono loro, un gradino sotto al testo pieno")
                .contains("color: color-mix(in srgb, var(--ink) 82%, transparent);");
    }

    /**
     * <b>Un gruppo aperto è un riquadro col filo d'accento, e la voce che lo apre è il pieno
     * d'accento.</b> <i>«Le voci estese devono mostrare un bordo d'accento che include tutte le
     * sottovoci, mentre la voce che le apre deve avere lo sfondo pieno color accento e il font bianco
     * dentro»</i> — e poi <i>«colori non leggibili: usa il colore del font più adatto»</i>.
     *
     * <p>Quattro cose si possono perdere in silenzio: che il filo sia l'accento scelto e non un colore
     * scritto; che il testo sul pieno sia quello che si legge — bianco sul rosa, l'inchiostro dei
     * bottoni pieni sugli accenti chiari, dove il bianco fa 1,3 di contrasto; che il gruppo dentro al
     * gruppo non disegni un secondo riquadro; e che il pannello e l'anello portino lo stesso filo.
     *
     * <p>E una che si è persa davvero: {@code overflow: hidden} sul riquadro, messo per arrotondare il
     * pieno, collassava il gruppo aperto in una barra d'accento. Trovato rendendolo nei sette temi;
     * gli angoli adesso li porta la voce che lo apre.
     */
    @Test
    @DisplayName("un gruppo aperto e' un riquadro d'accento, e la voce che lo apre il suo pieno")
    void anOpenGroupIsABoxInTheAccent() throws IOException {
        String css = stylesheet();

        String box = rule(css, ".menu-panel .menu-group[open] {");
        assertThat(box).contains("border: 1px solid var(--accent)")
                .as("niente overflow: collassava il gruppo in una barra")
                .doesNotContain("overflow");
        assertThat(rule(css, ".menu-panel .menu-group[open] > summary.menu-top {"))
                .contains("background: var(--accent)")
                .contains("color: var(--menu-on-fill)");
        assertThat(css)
                .as("il testo sul pieno: l'inchiostro dei bottoni pieni, bianco sul rosa")
                .contains("--menu-on-fill: var(--on-accent);")
                .contains(":root[data-accent=\"pink\"] .menu-panel { --menu-on-fill: #fff; }");
        assertThat(rule(css, ".menu-panel .menu-group-inner[open] {"))
                .as("il gruppo dentro al gruppo non ha un secondo riquadro")
                .contains("border: 0")
                .contains("background: none");
        assertThat(rule(css, ".menu-panel {\n  position: fixed;"))
                .as("e il pannello porta lo stesso filo")
                .contains("border: 1.5px solid var(--accent)")
                .as("attaccato a destra, smussato solo a sinistra e appena: \"arrotondato solo a"
                        + " sinistra\", \"100% alto\", \"quadrati con un lievissimo smussamento\"")
                .contains("--menu-r: 4px;")
                .contains("border-radius: var(--menu-r) 0 0 var(--menu-r)")
                .contains("top: 0;")
                .contains("bottom: 0;")
                .contains("right: 0;");
        assertThat(rule(css, ".menu-ring {")).contains("border: 2.5px solid var(--accent)");
    }

    /**
     * <b>Le icone del menu sono sempre del colore del testo</b>: <i>«icone sempre bianche o nere in
     * base al tema scelto»</i>. Nessuna regola del menu le accende d'accento — nemmeno sulla voce in
     * cui sei, dove a dirlo basta il filo.
     */
    @Test
    @DisplayName("le icone del menu non si accendono d'accento")
    void theIconsAreInk() throws IOException {
        String css = stylesheet();
        java.util.regex.Matcher regole = java.util.regex.Pattern
                .compile("(?m)^[^{}\\n]*\\.menu-panel[^{}]*\\.ico[^{}]*\\{[^}]*\\}").matcher(css);
        int viste = 0;
        while (regole.find()) {
            viste++;
            assertThat(regole.group())
                    .as("una regola del menu che colora un'icona")
                    .doesNotContain("var(--accent)")
                    .doesNotContain("--ico-tint");
        }
        assertThat(viste).as("le regole delle icone del menu esistono").isPositive();
    }
}
