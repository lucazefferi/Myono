package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Home, Calendario e Chat si passano dall'una all'altra senza ricaricare la pagina.
 *
 * <p><b>Chiesto così</b> (Luca, 01/10): <i>«quando si sposta ricarica la pagina, NO! Animazione fluida
 * senza ricaricamenti della pagina»</i>. {@code app.js} chiede la pagina nuova intera e ne sostituisce
 * il {@code <main>}; i moduli che preparano il contenuto si rifanno con {@code myonoPagina}. Le cose
 * che lo tengono in piedi stanno in tre file diversi, e si rompono senza che niente si veda: una pagina
 * nuova nella barra che lo script non conosce torna a ricaricare, uno script nuovo dentro a una delle
 * tre pagine si caricherebbe due volte, un modulo che usa {@code myonoPagina} prima che esista ferma
 * tutto il file. Questa prova le tiene in passo; il comportamento l'ha visto il browser (01/10, sulle
 * pagine vere: zero caricamenti in due giri, trascinamento, condivisione e check-up funzionanti).
 */
class TheBarPagesArriveWithoutReloadingTest {

    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path STORY = Path.of("src/main/resources/static/js/story.js");
    private static final Path HEALTH = Path.of("src/main/resources/static/js/health-sync.js");
    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final List<Path> PAGINE = List.of(
            Path.of("src/main/resources/templates/dashboard/index.html"),
            Path.of("src/main/resources/templates/training/planned.html"),
            Path.of("src/main/resources/templates/chat/index.html"));

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutCodeComments(String source) {
        return source
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)^\\s*//[^\n]*", "");
    }

    private static String withoutMarkupComments(String template) {
        return template.replaceAll("(?s)<!--.*?-->", "");
    }

    @Test
    @DisplayName("le pagine che lo script passa senza ricaricare sono quelle delle icone della barra")
    void theScriptKnowsTheBarsPages() throws IOException {
        String js = withoutCodeComments(read(JS));
        Matcher elenco = Pattern.compile("var PAGINE = \\[([^\\]]*)\\];").matcher(js);
        assertThat(elenco.find()).as("l'elenco delle pagine e' scritto nello script").isTrue();

        String barra = withoutMarkupComments(read(LAYOUT));
        barra = barra.substring(barra.indexOf("<nav class=\"bottom-bar\""), barra.indexOf("</nav>",
                barra.indexOf("<nav class=\"bottom-bar\"")));
        Matcher icona = Pattern.compile("<a class=\"bar-icon(?: only-bento)?\" th:href=\"@\\{([^}]+)\\}\"").matcher(barra);
        List<String> icone = new ArrayList<>();
        while (icona.find()) {
            icone.add("'" + icona.group(1) + "'");
        }
        assertThat(icone).as("le icone della barra").isNotEmpty();
        assertThat(elenco.group(1).split(",\\s*"))
                .as("una pagina della barra che lo script non conosce torna a ricaricare")
                .containsExactlyInAnyOrderElementsOf(icone);
    }

    /**
     * Luca, 03/12, con lo storico dell'alimentazione senza stile e i cinque bottoni fermi dopo il rilascio: lo scambio tiene la
     * testata, e un'app aperta prima del deploy vestiva la pagina nuova con app.css e app.js di prima. Prima di scambiare,
     * lo script confronta gli indirizzi dei due file - con l'impronta del contenuto - e se cambiano carica la pagina intera.
     */
    @Test
    @DisplayName("una pagina di un altro rilascio non si scambia: si carica intera")
    void aPageOfAnotherReleaseLoadsWhole() throws IOException {
        String js = withoutCodeComments(read(JS));
        String swap = js.substring(js.indexOf("function scambia(doc, url, conStoria, fermo) {"));
        swap = swap.substring(0, swap.indexOf("var nuovo = doc.querySelector('main.app-shell');"));
        assertThat(swap).as("il confronto viene prima di toccare la pagina")
                .contains("if (releaseOf(doc) !== releaseOf(document)) {").contains("interaPagina(url);");
        String release = js.substring(js.indexOf("function releaseOf(root) {"));
        release = release.substring(0, release.indexOf("\n  }") + 4);
        assertThat(release).as("gli stessi due file della seduta aperta durante un rilascio (29/12)")
                .contains("window.myonoPageFiles(root)");
        String files = js.substring(js.indexOf("window.myonoPageFiles = function (root) {"));
        assertThat(files.substring(0, files.indexOf("\n  };")))
                .contains("link[rel=\"stylesheet\"][href*=\"/css/app\"]").contains("script[src*=\"/js/app\"]");
        assertThat(release).as("e lo stile: un'app aperta in Bento mentre l'account passa a Vetro (V299, 23/12) mostrava la Home di"
                + " uno vestita dall'altro").contains("root.documentElement.getAttribute('data-style')");
        String layout = withoutMarkupComments(read(LAYOUT));
        assertThat(layout).as("i due file che il confronto cerca stanno nel guscio")
                .contains("<link rel=\"stylesheet\" th:href=\"@{/css/app.css}\">").contains("<script th:src=\"@{/js/app.js}\"");
    }

    /**
     * The pages asked for ahead were kept by path alone, so the home ready for «/dashboard» answered «/dashboard?tab=feed» too:
     * from the calendar the four parts of the Vetro bar all opened «Oggi», and so did going back to the home left on «Piano»
     * (23/12, seen in Chromium in both ways). A ready page now answers its whole address, and the words that only say where
     * the home opens put the part in view on the copy, before it is drawn.
     */
    @Test
    @DisplayName("a page asked for ahead answers its own address, and the home opens on the part it names")
    void aReadyPageAnswersItsOwnAddress() throws IOException {
        String js = withoutCodeComments(read(JS));
        assertThat(js).contains("var DOVE_SI_APRE = ['tab', 'pasto'];").contains("return suo.pathname + suo.search;");
        int from = js.indexOf("function vai(url, conStoria) {");
        String vai = js.substring(from, js.indexOf("function restaQui(", from));
        assertThat(vai).contains("var chiave = chiaveDi(destinazione);").contains("var preparata = pronta(chiave);")
                .contains("delete pronte[chiave];");
        assertThat(js).as("no copy is kept or taken by its path alone").doesNotContain("pronte[dove.pathname]")
                .doesNotContain("pronte[destinazione.pathname]").doesNotContain("pronta(destinazione.pathname)");
        assertThat(vai.indexOf("if (preparata) apriLaParte(nuovo, destinazione);")).as("the part is set before the page is drawn")
                .isPositive().isLessThan(vai.indexOf("scambia(doc, destinazione.href, conStoria);"));
        String tabs = withoutCodeComments(read(Path.of("src/main/resources/static/js/home-tabs.js")));
        assertThat(tabs).as("and the row of tabs follows it").contains("else mark(main, names[at]);");
    }

    /**
     * The home draws its notices under «Oggi» (06/12), every other page in the frame, above the content. Swapping one page for
     * the other took the first pile it met: coming from the calendar the home had them twice, and going there they were lost
     * (23/12, «Scegli un obiettivo» twice for who has just arrived).
     */
    @Test
    @DisplayName("a swap changes the notices of the frame, never those inside the page")
    void theNoticesOfTheHomeStayInTheHome() throws IOException {
        String js = withoutCodeComments(read(JS));
        assertThat(js).contains("var avvisi = avvisiDelGuscio(document);").contains("var avvisiNuovi = avvisiDelGuscio(doc);")
                .containsPattern("function avvisiDelGuscio\\(root\\) \\{[^}]*return !una\\.closest\\('main\\.app-shell'\\);");
    }

    @Test
    @DisplayName("dentro alle tre pagine c'e' solo uno script che si sa caricare una volta, o la pagina intera")
    void theScriptsInsideTheThreePagesAreKnown() throws IOException {
        String js = withoutCodeComments(read(JS));
        for (Path pagina : PAGINE) {
            String html = withoutMarkupComments(read(pagina));
            Matcher script = Pattern.compile("<script[^>]*th:src=\"@\\{([^}]+)\\}\"").matcher(html);
            while (script.find()) {
                String src = script.group(1);
                assertThat(js)
                        .as(pagina + " carica " + src + ": va in SCRIPT_NOTI, e deve sapersi caricare una volta"
                                + " sola come story.js, o la pagina nuova lo caricherebbe due volte")
                        .containsPattern("var SCRIPT_NOTI = \\[[^\\]]*'" + Pattern.quote(src) + "'");
            }
        }
        // Nell'app la Home ha la lettura della salute, e fino al 04/11 la sua pagina si caricava intera: ogni tocco della
        // barra da o verso la Home era una schermata nera (Luca: «ricarica sempre la pagina con una schermata nera in
        // mezzo»). Ora si rifà sulla Home nuova: il cambio la richiama, e lei si aggancia una volta per contenitore.
        assertThat(js).as("il cambio di pagina non esclude piu' la Home dell'app").doesNotContain("data-health-sync-root");
        assertThat(js).as("e richiama la lettura sulla Home nuova").contains("window.myonoHealthSync()");
        String salute = withoutCodeComments(read(HEALTH));
        assertThat(salute).as("health-sync.js si rifa' su un contenitore nuovo").contains("root.myonoHealthSync = start;")
                .contains("card.dataset.initialised = 'true';")
                .as("un ascolto solo del ritorno in primo piano, per il contenitore di adesso")
                .containsOnlyOnce("addEventListener('visibilitychange'");
        assertThat(withoutCodeComments(read(STORY)))
                .as("story.js si aggancia una volta sola per documento")
                .contains("window.myonoStoria")
                .contains("slot = event.target;");
    }

    /**
     * Dopo la lettura di Salute all'apertura la Home si ridisegna da sola (07/11, Luca: <i>«se no adesso bisogna [...]
     * refreshare l'app per vedere i dati aggiornati»</i>): i passi arrivavano al server e la Home restava quella di prima.
     * Il comportamento l'ha visto il browser, con un finto ponte di Salute (una sola apertura, la Home con i passi nuovi; e
     * con un campo aperto aspetta che si chiuda); qui si tiene il legame fra i due file.
     */
    @Test
    @DisplayName("la lettura all'apertura ridisegna la pagina dov'e', mai sopra a un lavoro e mai dal bottone")
    void theHomeShowsWhatHealthBrought() throws IOException {
        String salute = withoutCodeComments(read(HEALTH));
        // Ogni lettura che ha portato qualcosa ridisegna subito, dentro al giro di passi e sonno (23/11, Luca: «dev'essere
        // immediato l'import»): prima si aspettavano tutti e due.
        // Dal 10/12 anche il tondo in alto fuori da Sincronizzazioni (mobile/tests/top-sync.test.mjs lo fa girare).
        assertThat(salute).as("solo la lettura automatica, o quella del tondo in alto, che ha portato qualcosa ridisegna")
                .contains("var redraws = automatic || (fromTop && !root.document.querySelector('[data-health-read]'));")
                .containsPattern("for \\(var o = 0; o < order\\.length; o\\+\\+\\) \\{[\\s\\S]*?"
                        + "if \\(redraws && brought && typeof root\\.myonoRidisegnaQui === 'function'\\) \\{"
                        + "\\s*root\\.myonoRidisegnaQui\\(\\);");
        // I passi e il sonno ridisegnano la Home prima della lettura lunga degli allenamenti (09/11, «La home non è aggiornata»).
        assertThat(salute.indexOf("root.myonoRidisegnaQui();")).as("il primo ridisegno viene prima degli allenamenti")
                .isLessThan(salute.indexOf("native.readWorkouts("));
        assertThat(salute).as("e una Home aperta rilegge da sola, anche al ritorno dall'app")
                .contains("root.setInterval(function () { if (awake) awake(); }, POLL_MS)")
                .contains("addEventListener('resume'");
        String js = withoutCodeComments(read(JS));
        int chiesto = js.indexOf("window.myonoRidisegnaQui = function");
        assertThat(chiesto).as("app.js sa ridisegnare la pagina dov'e'").isPositive();
        // Passi e sonno arrivati a pochi istanti l'uno dall'altro sono un ridisegno solo (23/11, Luca: «la barra della
        // condizione riparte 3/4 volte di fila»): la richiesta aspetta un attimo, e una seconda nel frattempo la sostituisce.
        assertThat(js.substring(chiesto, js.indexOf("};", chiesto))).as("le richieste vicine si uniscono")
                .contains("window.clearTimeout(ridisegnoInAttesa)").contains("RIDISEGNA_INSIEME_MS")
                .as("e le pagine preparate prima della lettura si buttano subito").contains("dimentica();")
                .as("una richiesta durante un ridisegno lo rifa' dopo, mai due in parallelo").contains("ridisegnoAncora = true")
                .as("e non prima che l'anello abbia finito il primo giro").contains("arrivatoAlle + ANELLO_MS");
        int da = js.indexOf("function ridisegnaOra()");
        assertThat(da).as("il ridisegno vero e proprio").isPositive();
        String ridisegna = js.substring(da, js.indexOf("prova();\n  }", da));
        assertThat(ridisegna).as("sul posto, senza animazione e con la vista dov'era").contains("scambia(doc, indirizzo, false, true);")
                .as("mai sopra a un foglio, un campo o una richiesta in volo: lo stesso controllo del tiro per ricaricare")
                .contains("window.myonoLavoroInCorso()")
                .as("e mai una pagina intera al posto di chi sta leggendo").doesNotContain("interaPagina(");
        assertThat(js).contains("window.myonoLavoroInCorso = lavoroInCorso;");
        // E sul posto vuol dire senza animazione anche per l'anello e i numeri che crescono (23/11): lo scambio fermo dice
        // fermo nel segnale che manda, e chi anima le figure non riparte. Prima l'anello della condizione si ridisegnava
        // da zero a ogni lettura di Salute arrivata.
        assertThat(js).as("lo scambio fermo lo dice nel segnale")
                .containsPattern("detail: \\{ elt: arrivato, target: arrivato, fermo: !!fermo \\}")
                .as("e le figure lo sanno")
                .contains("animateFigures(event.target, !!(event.detail && event.detail.fermo));")
                .as("quelle sullo schermo restano finite, quelle sotto aspettano ancora di essere viste")
                .contains("if (fermo && !figureAttese[i]) return;")
                .contains("cifre = cifre.filter(function (element, i) { return cifreAttese[i]; });")
                .as("e il controllo del mattino resta quello di prima finche' arriva il nuovo")
                .contains("arrivato.querySelectorAll('[id][hx-trigger^=\"load\"]')");
    }

    @Test
    @DisplayName("myonoPagina esiste prima che un modulo lo usi, e la barra e' fuori dallo scambio")
    void thePageRegistryComesFirst() throws IOException {
        String js = withoutCodeComments(read(JS));
        int definito = js.indexOf("window.myonoPagina = (function");
        assertThat(definito).as("il registro delle pagine").isNotNegative();
        int primoUso = js.indexOf("window.myonoPagina.quando(");
        assertThat(primoUso).as("qualcuno lo usa").isPositive();
        assertThat(definito).as("definito prima del primo uso, o app.js si ferma li'").isLessThan(primoUso);
        assertThat(js)
                .as("si scambia il <main>, mai la barra")
                .contains("var nuovo = doc.querySelector('main.app-shell');")
                .doesNotContain("bar.replaceWith(")
                .doesNotContain("bottom-bar').replaceWith(");
        assertThat(js)
                .as("un rinvio del server (la sessione scaduta) e ogni dubbio portano alla pagina intera")
                .contains("risposta.redirected")
                .contains("interaPagina(destinazione.href)");
    }

    /**
     * Il gettone dei moduli viaggia con la pagina nuova (06/10).
     *
     * <p>HTMX manda il gettone nell'intestazione, letto dalle due righe {@code meta} della testata, e lo scambio
     * sostituiva il {@code <main>} e non la testata. Dopo il rilascio delle 09:01 la prima richiesta della chat ha
     * aperto una sessione nuova (il «ricordami») con il suo gettone, e la testata mandava ancora quello della sessione
     * di prima: ogni invio un 403, e Luca: <i>«appare per un istante "Myono sta scrivendo" ma poi il mio messaggio non
     * viene inviato»</i>. Sui due lati: le righe che il guscio scrive sono quelle che lo scambio copia. Il giro intero
     * l'ha visto Chromium (la home con un gettone, la chat con un altro, l'invio con quello della chat; con lo script
     * di prima partiva quello della home).
     */
    @Test
    @DisplayName("lo scambio porta nella testata il gettone della pagina nuova, quello che HTMX manda")
    void theFormTokenComesWithTheNewPage() throws IOException {
        String layout = withoutMarkupComments(read(LAYOUT));
        assertThat(layout)
                .contains("<meta name=\"_csrf\" th:content=\"${_csrf?.token}\">")
                .contains("<meta name=\"_csrf_header\" th:content=\"${_csrf?.headerName}\">");

        String js = withoutCodeComments(read(JS));
        int inizio = js.indexOf("function scambia(");
        assertThat(inizio).as("lo scambio").isPositive();
        String scambia = js.substring(inizio, js.indexOf("\n  function ", inizio + 1));
        assertThat(scambia)
                .as("le due righe della testata, dalla pagina nuova")
                .contains("['_csrf', '_csrf_header'].forEach(")
                .contains("doc.querySelector('meta[name=\"' + nome + '\"]')")
                .as("sul posto: la scelta del colore tiene l'elemento")
                .contains("mio.setAttribute('content',");
        assertThat(js)
                .as("ed e' da li' che HTMX lo legge")
                .contains("document.querySelector('meta[name=\"_csrf\"]')");
    }

    /**
     * <b>L'icona della pagina dove si è riporta in cima, anche nell'app</b> (04/11, Luca, con la Home cerchiata: «premendo
     * tasto home deve riportare alla schermata iniziale di intestazione app»). Il ritorno in cima stava dopo {@code qui()}, che
     * è falso dove c'è la lettura della salute - la Home dell'app: il tocco ricaricava la pagina e il modulo che la rimette
     * dov'era la rimetteva allo stesso punto. Provato nel browser con l'elemento della salute: da 1600 a 0 senza ricaricare,
     * e con lo script di prima ricaricata a 1751.
     */
    @Test
    @DisplayName("la stessa pagina torna in cima prima di ogni condizione del cambio pagina")
    void theSamePageGoesBackToTheTop() throws IOException {
        String js = withoutCodeComments(read(JS));
        int handler = js.indexOf("var link = event.target.closest && event.target.closest('.bottom-bar a[href]');\n    if (!link) return;");
        assertThat(handler).as("il click sulla barra").isNotNegative();
        int top = js.indexOf("window.scrollTo({ top: 0, left: 0, behavior: 'smooth' });", handler);
        int here = js.indexOf("if (!conGuscio()) return;", handler);
        assertThat(top).isNotNegative();
        assertThat(here).as("e la condizione del guscio viene dopo").isGreaterThan(top);
    }

    /**
     * <b>Il cambio dalla barra il più immediato possibile</b> (09/11, Luca: «Il passaggio alle altre schede da barra rapida
     * è lento, deve essere il più possibile immediato»). Misurato sul banco, telefono simulato (processore quattro volte più
     * lento, 150 ms di rete), dito vero via CDP, dal dito alzato al primo fotogramma con il contenuto nuovo:
     * Home→Calendario con la pagina pronta da 517 a 187 ms; dopo 35 secondi e un tocco sulla pagina da 975 a 266; da
     * Alimentazione e dallo Storico niente più pagina intera, 380-510 ms. Il comportamento l'ha visto il browser; qui i
     * quattro pezzi che lo fanno, che si tolgono senza che niente vada rosso: la pagina pronta già letta, lo scambio che
     * disegna prima di avviare, le pagine pronte rinfrescate dal tocco, e la barra che scambia da ogni pagina con il guscio.
     */
    @Test
    @DisplayName("la pagina pronta e' gia' letta, si disegna prima di avviare, resta fresca col tocco e arriva da ogni pagina")
    void theBarSwitchIsImmediate() throws IOException {
        String js = withoutCodeComments(read(JS));
        assertThat(js).as("l'HTML preparato si legge a telefono fermo, e il tocco usa quello letto")
                .contains("una.doc = leggi(arrivato);")
                .contains("preparata.doc ? Promise.resolve(preparata.doc) : preparata.testo.then(leggi)");
        int scambia = js.indexOf("function scambia(");
        int sostituito = js.indexOf("vecchio.replaceWith(arrivato);", scambia);
        int avvio = js.indexOf("var avvia = function () {", scambia);
        int process = js.indexOf("window.htmx.process(arrivato);", scambia);
        int moduli = js.indexOf("window.myonoPagina.avvia(arrivato);", scambia);
        int dopo = js.indexOf("dopoIlDisegno(avvia);", scambia);
        assertThat(sostituito).as("il contenuto nuovo al suo posto").isPositive();
        assertThat(avvio).as("htmx e i moduli in una funzione che parte dopo").isGreaterThan(sostituito);
        assertThat(process).isGreaterThan(avvio).isLessThan(dopo);
        assertThat(moduli).isGreaterThan(avvio).isLessThan(dopo);
        assertThat(js.substring(scambia, dopo)).as("spostato, non copiato")
                .contains("var arrivato = document.adoptNode(nuovo);")
                .doesNotContain("document.importNode(nuovo, true)");
        assertThat(js).as("dopo il disegno, e anche a pagina nascosta")
                .contains("window.requestAnimationFrame(function () { window.setTimeout(una, 0); });")
                .contains("window.setTimeout(una, 100);");
        assertThat(js).as("un tocco fuori dalla barra rinfresca le pagine scadute, al piu' una volta ogni VALIDITA")
                .containsPattern("if \\(link && conGuscio\\(\\)\\) prepara\\(link\\.getAttribute\\('href'\\)\\);\\s*else rinfresca\\(\\);")
                .contains("if (Date.now() - ultimoGiro >= VALIDITA) preparaLeAltre();");
        assertThat(js).as("e la barra scambia da ogni pagina con il guscio, non solo dalle tre")
                .contains("return !!document.querySelector('main.app-shell');");
    }
}
