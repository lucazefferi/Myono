package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import app.myono.dto.StoryCard;

/**
 * La cartolina da condividere, dal tasto sulla riga fino al foglio che si apre.
 *
 * <p><b>Chiesto così:</b> <i>"implementa la condivisione in app, con icona"</i>, poi, indicando il
 * punto: <i>"deve stare qua l'icona condivisione"</i> — accanto al nome della disciplina, nella
 * carta dell'ultima sessione — e infine <i>"rimetti l'icona anche nello storico allenamenti"</i>.
 * Quindi in tutti e due i posti, e sono due posti che conoscono due nomi diversi dello stesso
 * allenamento: vedi {@code StoryFactsRepository}.
 *
 * <p>Tre cose qui dentro non si vedono guardando il diff, e sono le tre che questa classe tiene
 * ferme.
 *
 * <p><b>Il foglio si rende davvero.</b> Un'espressione Thymeleaf non valida non è un errore che si
 * nota: la resa si ferma a metà, la risposta arriva troncata <em>con stato 200</em>, e quello che
 * manca è tutto ciò che veniva dopo. Leggere il file non lo trova mai; renderlo sì.
 *
 * <p><b>Lo script e il markup devono restare in passo.</b> {@code story.js} non conosce nessuna
 * parola in nessuna lingua: legge tutto dagli attributi del foglio. Toglierne uno non rompe niente
 * di visibile — disegna {@code undefined} sopra una foto, oppure niente del tutto — quindi la prova
 * confronta le due liste invece di fidarsi.
 *
 * <p><b>Il tasto c'è dove ha senso e non dove non ne ha.</b> Un allenamento ancora aperto non ha
 * una durata: è il numero che sta salendo mentre lo si guarda.
 */
class SharingAWorkoutTest {

    private static final Path CARTA =
            Path.of("src/main/resources/templates/fragments/last-session.html");
    private static final Path PAGINA = Path.of("src/main/resources/templates/dashboard/index.html");
    private static final Path STORICO =
            Path.of("src/main/resources/templates/fragments/workout-history.html");
    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/story.js");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** I commenti si tolgono prima di cercare: è la trappola scritta in {@code CLAUDE.md}. */
    private static String withoutComments(String markup) {
        return markup.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String withoutJsComments(String script) {
        return script.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    /**
     * Il foglio, reso con dentro una cartolina completa.
     *
     * <p>Completa di proposito: la coppa del record e' condizionale, e una cartolina senza non
     * proverebbe niente sul ramo che la disegna.
     */
    private static String render() {
        return render(null);
    }

    /** The same sheet, with the muscle map of a gym workout made here, or none. */
    private static String render(app.myono.dto.MuscleMap muscles) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        templates.setOrder(1);

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        // I testi veri, perche' meta' di cio' che si verifica qui e' che le chiavi ci siano.
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");

        SpringMessageResolver copy = new SpringMessageResolver();
        copy.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(copy);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(
                        new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("card", new StoryCard(List.of(
                new StoryCard.Stat("Distanza", "10,0 km"),
                new StoryCard.Stat("Tempo", "48:23"),
                new StoryCard.Stat("Passo medio", "4:50/km")), true));
        context.setVariable("muscles", muscles);
        return ((TemplateEngine) engine).process("fragments/story",
                Set.of("sheet"), context);
    }

    /**
     * Luca, 18/12: <i>«mettere in opzione nella card storie anche l'anteprima silouette, doppia o solo fronte o solo retro,
     * ridimensionabile e spostabile»</i>. With a map the sheet carries both figures for the script, a layer of their own, the
     * four choices with none on, and a way to put them back from the bin; without a map none of it.
     */
    /**
     * Luca, 18/12, with the card of «Attività recenti» and the line of «Apri l'allenamento» and its commands crossed out:
     * <i>«la possibilità di condividere questa card dell'allenamento con tonnellaggio al posto di "valuta questo
     * allenamento" e senza le scritte che ho cancellato»</i>. The sheet carries the card for the canvas - the name, day ·
     * time · source, the duration, the calories with the active ones, the figures, the tonnage - and the «Carta» choice.
     */
    @Test
    @DisplayName("la cartolina porta la carta dell'allenamento con il volume, senza «Apri l'allenamento» e senza «Valuta»")
    void theWorkoutCardIsAChoice() {
        app.myono.dto.MuscleMap map = new app.myono.dto.MuscleMap(false, 9480, List.of(
                new app.myono.dto.MuscleMap.Group(app.myono.dto.CatalogExercise.Muscle.QUADRICEPS, 9480, 100,
                        app.myono.dto.MuscleMap.colour(100, 100))));
        java.time.ZoneId rome = java.time.ZoneId.of("Europe/Rome");
        java.time.LocalDate day = java.time.LocalDate.of(2026, 12, 18);
        app.myono.dto.ActivitySummary gym = new app.myono.dto.ActivitySummary(java.util.UUID.randomUUID(),
                day.atTime(14, 7).atZone(rome).toInstant(), "STRENGTH", "Palestra", 5635, null, null, null, null, null, null,
                null, 494, "IN_APP", java.util.UUID.randomUUID(), null, null, null, null, "HEALTH_CONNECT", "garmin");
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        model.put("card", new StoryCard(List.of(new StoryCard.Stat("Durata", "1:33:55")), false));
        model.put("block", new app.myono.dto.LastSessionCard(gym, null, null, 9480, 353, map));
        model.put("muscles", map);
        model.put("when", new AvailableInTheAppTest.Clock(rome));
        model.put("today", day);

        String face = TemplatePages.element(TemplatePages.view("fragments/story :: sheet", model), "data-story-face");
        assertThat(face).contains("Palestra").doesNotContain("Oggi").doesNotContain("14:07").doesNotContain("Myono+Garmin")
                .contains("1:33:55").contains("494 kcal").contains("di cui 353 attive").contains("metric-muscles")
                .contains("Volume").contains("9.480 kg")
                .doesNotContain("recent-open-label").doesNotContain("last-session-tools").doesNotContain("Valuta")
                .doesNotContain("metric-ask-slot")
                .doesNotContain("Non valutato").doesNotContain("delete-x");
        String sheet = TemplatePages.view("fragments/story :: sheet", model);
        assertThat(sheet).contains("value=\"carta\"").contains("data-story-tab=\"carta\"");
        // The black-and-white cards and the figures in a row (18/12, «implementa anche queste», «anche versioni con
        // informazioni in riga anziché tabella 2x2»): the tray, the big figure marked, the shares of the muscles.
        // And (18/12) the coloured card's palettes, the black-and-white cards black or white, the figures in colour or not,
        // «Minimale», and the photo in black and white.
        for (String look : List.of("racing", "editoriale", "biglietto", "tecnica", "griglia", "riga", "pink", "neon", "tiffany",
                "nero", "bianco", "colori", "bn", "minimale")) {
            assertThat(sheet).contains("value=\"" + look + "\"");
        }
        assertThat(face).contains("metric metric-volume").contains("data-face-muscles").contains("data-percent=\"100\"");
        assertThat(render()).doesNotContain("value=\"carta\"").doesNotContain("data-story-face");
    }

    @Test
    @DisplayName("la tavolozza della carta Racing ha le cinque dell'app, una volta ciascuna, e parte da quella dell'atleta")
    void theRacingPalettesHaveNoTwin() {
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        java.time.ZoneId rome = java.time.ZoneId.of("Europe/Rome");
        java.time.LocalDate day = java.time.LocalDate.of(2026, 12, 26);
        app.myono.dto.ActivitySummary run = new app.myono.dto.ActivitySummary(java.util.UUID.randomUUID(),
                day.atTime(9, 0).atZone(rome).toInstant(), "RUNNING", "Corsa", 1512, null, null, null, null, null, null,
                null, 380, "IN_APP", java.util.UUID.randomUUID(), null, null, null, null, "HEALTH_CONNECT", "garmin");
        model.put("card", new StoryCard(List.of(new StoryCard.Stat("Durata", "25:12")), false));
        model.put("block", new app.myono.dto.LastSessionCard(run, null, null, null, 300, null));
        model.put("when", new AvailableInTheAppTest.Clock(rome));
        model.put("today", day);
        model.put("accent", "atomic");
        String sheet = TemplatePages.view("fragments/story :: sheet", model);
        java.util.regex.Matcher radio = java.util.regex.Pattern
                .compile("<input[^>]*name=\"story-card-palette\"[^>]*>").matcher(sheet);
        List<String> values = new java.util.ArrayList<>();
        String checked = null;
        while (radio.find()) {
            java.util.regex.Matcher value = java.util.regex.Pattern.compile("value=\"([a-z]+)\"").matcher(radio.group());
            assertThat(value.find()).isTrue();
            values.add(value.group(1));
            if (radio.group().contains("checked")) {
                checked = value.group(1);
            }
        }
        assertThat(values).containsExactlyInAnyOrder(java.util.Arrays.stream(app.myono.model.Accent.values())
                .map(app.myono.model.Accent::id).toArray(String[]::new));
        assertThat(checked).isEqualTo("atomic");
    }

    @Test
    @DisplayName("con la mappa dei muscoli la cartolina offre le sagome, spente; senza mappa niente")
    void theFiguresAreAChoice() {
        app.myono.dto.MuscleMap map = new app.myono.dto.MuscleMap(false, 3000, List.of(
                new app.myono.dto.MuscleMap.Group(app.myono.dto.CatalogExercise.Muscle.CHEST, 2000, 66,
                        app.myono.dto.MuscleMap.colour(66, 66)),
                new app.myono.dto.MuscleMap.Group(app.myono.dto.CatalogExercise.Muscle.LATS, 1000, 33,
                        app.myono.dto.MuscleMap.colour(33, 66))));
        String html = render(map);
        assertThat(html).contains("data-story-view=\"front\"").contains("data-story-view=\"back\"")
                .contains("/img/corpo/maschio-fronte-piatta.png").contains("data-story-layer=\"muscoli\"")
                .contains("data-story-bodies").contains("data-story-restore=\"muscoli\"")
                .containsPattern("<path d=\"[^\"]+\" fill=\"[^\"]+\"");
        assertThat(html).containsPattern("<input[^>]*name=\"story-body\"[^>]*value=\"nessuna\"[^>]*checked=\"checked\"");
        for (String figure : List.of("doppia", "fronte", "retro")) {
            assertThat(html).contains("value=\"" + figure + "\"");
        }

        String without = render();
        assertThat(without).doesNotContain("data-story-body").doesNotContain("data-story-layer=\"muscoli\"")
                .doesNotContain("story-body\"").doesNotContain("data-story-restore=\"muscoli\"");
    }

    @Test
    @DisplayName("il foglio si rende intero, con le cifre e le tre maschere")
    void theSheetRendersWhole() {
        String html = render();

        assertThat(html)
                .contains("10,0 km").contains("48:23").contains("4:50/km").doesNotContain("163 bpm")
                .contains("Nuovo record personale (PB)")
                .contains("AI PERFORMANCE DATA ANALYST")
                .as("le tre varianti, e una sola accesa")
                .contains("value=\"sinistra\"").contains("value=\"centro\"")
                .contains("value=\"destra\"")
                .as("«Minimale» and the photo in black and white, for every discipline (18/12)")
                .contains("value=\"minimale\"").contains("data-story-photo-tone");
        // Una sola accesa PER GRUPPO: sono tre domande - dove sta il marchio, quale carattere,
        // che colore - e ognuna deve arrivare con una risposta, o lo script ne disegna una e il
        // pallino ne mostra un'altra. Si conta dentro a ogni gruppo, per nome: contare i
        // checked="checked" di tutto il foglio andava bene finche' il gruppo era uno solo.
        for (String gruppo : List.of("story-mask", "story-font", "story-ink", "story-logo-ink")) {
            java.util.regex.Matcher accesi = java.util.regex.Pattern.compile(
                    "<input[^>]*name=\"" + gruppo + "\"[^>]*checked=\"checked\"[^>]*>").matcher(html);
            int quanti = 0;
            while (accesi.find()) {
                quanti++;
            }
            assertThat(quanti).as("una sola scelta accesa nel gruppo " + gruppo).isEqualTo(1);
        }
        // 23/11, Luca: «carattere selezionabile diventa pulito, pennello, racing»; per le scritte «bianco, nero, verde fluo,
        // giallo fluo, arancione atomico, magenta, ciano e Tiffany»; per il logo bianco, nero e le tavolozze dell'app.
        assertThat(valoriDel(html, "story-font")).as("i tre caratteri, in quest'ordine")
                .containsExactly("pulito", "pennello", "racing");
        assertThat(valoriDel(html, "story-ink")).as("le otto tinte delle scritte")
                .containsExactly("bianco", "nero", "verde", "giallo", "arancio", "magenta", "ciano", "tiffany");
        assertThat(valoriDel(html, "story-logo-ink")).as("il logo: bianco, nero e le tavolozze, con i loro id")
                .containsExactly("bianco", "nero", "pink", "atomic", "chrome", "neon", "tiffany");
        for (app.myono.model.Accent tavolozza : app.myono.model.Accent.values()) {
            assertThat(valoriDel(html, "story-logo-ink")).as("ogni tavolozza dell'app ha il suo logo")
                    .contains(tavolozza.id());
        }
        assertThat(html)
                .as("e si chiamano come li ha detti Luca")
                .contains(">Verde fluo<").contains(">Giallo fluo<").contains(">Arancio atomico<").contains(">Tiffany<")
                .doesNotContain("Retro80").doesNotContain("Vomer Green");
        assertThat(html)
                .as("la chiusura e' la fine del documento: una resa troncata non ce l'ha")
                .endsWith("</dialog>");
    }

    private static List<String> valoriDel(String html, String gruppo) {
        java.util.regex.Matcher valori = java.util.regex.Pattern.compile(
                "<input[^>]*name=\"" + gruppo + "\"[^>]*value=\"([a-z]+)\"").matcher(html);
        List<String> trovati = new java.util.ArrayList<>();
        while (valori.find()) {
            trovati.add(valori.group(1));
        }
        return trovati;
    }

    /**
     * <b>Ogni {@code dataset} che lo script legge è un attributo che il foglio scrive.</b> È la
     * forma di {@code NoteAgeingTest}: una regola che vive in due file, e una prova che li tiene in
     * passo. Il guasto che chiude è silenzioso — un attributo rinominato da un lato disegna
     * {@code undefined} sopra la foto dell'atleta, e nessuna prova di resa se ne accorge.
     */
    @Test
    @DisplayName("lo script e il foglio nominano gli stessi attributi")
    void theScriptAndTheSheetAgreeOnTheirAttributes() throws IOException {
        String script = withoutJsComments(read(SCRIPT));
        String html = render();

        Set<String> letti = new LinkedHashSet<>();
        Matcher m = Pattern.compile("sheet\\.dataset\\.([A-Za-z]+)").matcher(script);
        while (m.find()) {
            letti.add(m.group(1).replaceAll("([A-Z])", "-$1").toLowerCase(Locale.ROOT));
        }

        assertThat(letti).as("lo script legge almeno il marchio, il claim e il piede").hasSizeGreaterThan(4);
        for (String attributo : letti) {
            assertThat(html)
                    .as("story.js legge data-%s: il foglio deve scriverlo", attributo)
                    .contains("data-" + attributo + "=");
        }
    }

    /**
     * Il tasto sta sulla riga dell'allenamento, e non appare dove non avrebbe niente da
     * scrivere: un allenamento senza durata e senza distanza darebbe una cartolina con la sola
     * cornice. Dal 27/09 e' il primo dei tre comandi in coda alla riga - <i>«Ordine: condividi,
     * grafici, x»</i> - e non piu' accanto al nome, con il badge a destra.
     */
    @Test
    @DisplayName("il tasto sta nella carta dell'ultima sessione, primo dei comandi dopo la disciplina")
    void theButtonSitsBesideTheDiscipline() throws IOException {
        String markup = withoutComments(read(CARTA));

        // Il nome della disciplina, comunque sia avvolto: ancorarsi al tag invece che alla parola
        // faceva fallire questa prova su un cambiamento che non la riguarda.
        int titolo = markup.indexOf("#{'sport.' + ${#strings.toLowerCase(block.activity().sportType())}}");
        int grafici = markup.indexOf("fragments/icons :: icon('bars')");
        int tasto = markup.indexOf("fragments/icons :: icon('share')");
        assertThat(titolo).isGreaterThan(0);
        assertThat(tasto)
                .as("dopo il nome della disciplina, e prima dei grafici")
                .isGreaterThan(titolo).isLessThan(grafici);
        assertThat(markup)
                .contains("hx-target=\"#story-slot\"")
                .as("l'id e' sempre un id di attivita': anche la palestra ne ha uno")
                .contains("@{'/story/' + ${block.activity().id()}}")
                .as("senza durata e senza distanza non c'e' niente da scrivere")
                .contains("block.activity().durationSeconds() != null")
                .contains("block.activity().distanceMeters() != null");
    }

    /**
     * <b>E c'è anche nello storico</b>, dove punta allo stesso indirizzo con l'altro nome dello
     * stesso allenamento: una seduta di palestra ha la sua riga in {@code workout_sessions} e la
     * riga compagna in {@code activities} che la fa contare nel volume settimanale, e le due pagine
     * ne conoscono una ciascuna. È la query ad accettarli tutti e due, così non c'è nessun posto
     * che debba sapere a quale tabella appartiene un id.
     */
    @Test
    @DisplayName("c'e' anche nelle righe dello storico, e chiede lo stesso indirizzo")
    void theHistoryRowsHaveOneToo() throws IOException {
        String markup = withoutComments(read(STORICO));

        assertThat(markup)
                .contains("fragments/icons :: icon('share')")
                .contains("hx-target=\"#story-slot\"")
                .as("stesso indirizzo della carta: l'id lo risolve la query")
                .contains("@{'/story/' + ${workout.id()}}")
                .as("un allenamento ancora aperto non ha una durata da scrivere")
                .contains("!workout.inProgress()");

        // Lo scan e' ristretto alla condizione del tasto: "durationMin() != null" compare anche nelle
        // righe che stampano i minuti, e una ricerca sul file intero direbbe di si' comunque. Dal 26/09
        // la condizione sta una volta sulla riga (share, che dice anche al foglio di stile se il tasto
        // c'e'), e il blocco del tasto la usa.
        int definita = markup.indexOf("th:with=\"share=");
        assertThat(definita).as("la condizione, una volta sulla riga").isPositive();
        String condizione = markup.substring(definita, markup.indexOf('"', definita + "th:with=\"".length()));
        assertThat(condizione)
                .contains("!workout.inProgress()")
                .as("ne' distanza ne' durata vorrebbe dire una cartolina con la sola cornice")
                .contains("workout.durationMin() != null or workout.distanceKm() != null");
        int tasto = markup.indexOf("icon('share')");
        assertThat(markup.lastIndexOf("<th:block th:if=\"${share}\">", tasto))
                .as("e il tasto sta dentro al blocco che la usa").isGreaterThan(definita);
    }

    /**
     * <b>I due comandi della riga stanno in fila, e non si sovrappongono per costruzione.</b>
     *
     * <p>Erano nell'angolo, posizionati in assoluto: la X si piazzava da sola quando era l'unica, e
     * due elementi in assoluto sullo stesso angolo finiscono uno sopra l'altro — lo si scopre
     * soltanto su una riga di palestra, l'unica che ha tutti e due.
     *
     * <p>Adesso la riga è la tessera di tutti gli storici, e i comandi sono <b>fratelli del
     * collegamento</b> dentro a un contenitore flex: non c'è niente da posizionare, quindi non c'è
     * niente che possa sovrapporsi. Il titolo non ci finisce sotto per la stessa ragione — non
     * perché qualcuno gli ha riservato sessanta pixel di padding.
     */
    @Test
    @DisplayName("i comandi della riga stanno in fila, fuori dal collegamento")
    void theRowControlsSitSideBySide() throws IOException {
        String markup = withoutComments(read(STORICO));
        String css = read(Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");

        int tessera = markup.indexOf("<li class=\"record-tile history-tile\"");
        int collegamento = markup.indexOf("</a>", tessera);
        assertThat(tessera).as("la tessera dello storico").isGreaterThan(0);

        String comandi = markup.substring(collegamento, markup.indexOf("</li>", collegamento));
        assertThat(comandi)
                .as("tutti e due FUORI dal collegamento: un modulo dentro a un'ancora non e'"
                        + " markup valido")
                .contains("history-share")
                .contains("history-delete");

        int regola = css.indexOf(".record-tile {");
        assertThat(regola).isGreaterThan(0);
        assertThat(css.substring(regola, css.indexOf('}', regola)))
                .as("in fila: e' questo che impedisce la sovrapposizione")
                .contains("display: flex");
        int quellaCheCancella = css.indexOf(".history-delete {");
        assertThat(css.substring(quellaCheCancella, css.indexOf('}', quellaCheCancella)))
                .as("e niente si posiziona piu' da solo")
                .doesNotContain("position: absolute");
    }

    /**
     * Il contenitore del foglio e lo script stanno sulla pagina che disegna la carta, e non nel
     * layout.
     * Nel layout li scaricherebbe anche chi apre la chat o la dieta — è la stessa ragione per cui
     * Chart.js non sta lì.
     */
    @Test
    @DisplayName("lo script sta sulle due pagine che hanno il tasto, non addosso a tutte")
    void theScriptTravelsWithThePagesThatNeedIt() throws IOException {
        for (Path pagina : List.of(PAGINA, Path.of("src/main/resources/templates/session/list.html"))) {
            String html = withoutComments(read(pagina));
            assertThat(html.split("id=\"story-slot\"", -1).length - 1)
                    .as("%s: un solo posto dove il foglio atterra, per tutta la pagina", pagina)
                    .isEqualTo(1);
            assertThat(html).as("%s", pagina).contains("@{/js/story.js}");
        }
        assertThat(withoutComments(read(LAYOUT)))
                .as("e non in fondo al layout, dove lo prenderebbero tutte le pagine")
                .doesNotContain("story.js");
    }

    /**
     * <b>Il riquadro che dice cosa manca sta SOPRA la tela, non dentro.</b> Quello che si disegna
     * sulla tela finisce nell'immagine che l'atleta salva — un "carica una foto" dipinto lì
     * uscirebbe stampato sulla cartolina. E il piu' apre lo stesso identico campo del tasto sotto:
     * due campi file vorrebbero dire due stati da tenere in passo.
     */
    /**
     * Davide, 21/11, con la schermata del carosello: sotto la cartolina i due bottoni affiancati, «Salva l'immagine» e
     * «Condividi». Dal 26/12 fra la cartolina e la fila stanno le schede (il mock approvato), e «Cambia foto» è nella scheda
     * «Foto».
     */
    @Test
    @DisplayName("sotto la cartolina le schede, poi salva e condividi affiancati; la foto si sceglie nella scheda Foto")
    void saveAndShareSitUnderTheCard() {
        String html = render();

        int fila = html.indexOf("class=\"story-out\"");
        int schede = html.indexOf("data-story-editor");
        assertThat(schede).as("le schede dopo la cornice").isGreaterThan(html.indexOf("class=\"story-frame\""));
        assertThat(fila).as("la fila dei due bottoni, dopo le schede").isGreaterThan(schede);
        String inFila = html.substring(fila);
        assertThat(inFila.indexOf("data-story-save")).as("salva a sinistra").isPositive()
                .isLessThan(inFila.indexOf("data-story-share"));
        assertThat(pannello(html, "foto")).as("la foto nella sua scheda")
                .contains("class=\"btn btn-secondary story-pick\"").contains("id=\"story-photo\"");
        assertThat(html).as("niente piu' piega").doesNotContain("<details").doesNotContainPattern("story-edit(?![\\w-])");
    }

    @Test
    @DisplayName("il riquadro vuoto sta sopra la tela, e il piu' apre lo stesso campo")
    void theEmptyBoxSitsOverTheCanvas() {
        String html = render();

        int tela = html.indexOf("<canvas");
        int riquadro = html.indexOf("data-story-empty");
        assertThat(tela).isGreaterThan(0);
        assertThat(riquadro).as("dopo la tela, dentro la stessa cornice").isGreaterThan(tela);
        assertThat(html)
                .contains("class=\"story-frame\"")
                .as("un campo solo, due etichette")
                .contains("id=\"story-photo\"");
        assertThat(html.split("for=\"story-photo\"", -1).length - 1).isEqualTo(2);
        assertThat(html.split("type=\"file\"", -1).length - 1).isEqualTo(1);
    }

    /**
     * <b>Il tasto cambia nome quando una foto c'è</b>, e il nome nuovo arriva dal markup: "scegli
     * una foto" dopo che ne hai scelta una non è sbagliato, è la frase di prima rimasta lì. Lo
     * script non conosce nessuna parola in nessuna lingua, quindi le due chiavi devono esserci
     * tutte e due e il {@code dataset} che legge deve chiamarsi come l'attributo che il foglio
     * scrive — che è la cosa che si rompe in silenzio.
     */
    @Test
    @DisplayName("il tasto della foto si rinomina, e il nome nuovo viene dal fascio dei messaggi")
    void thePickerRenamesItselfOnceThereIsAPhoto() throws IOException {
        assertThat(render())
                .as("la seconda parola viaggia con il markup, non dentro lo script")
                .contains("data-again=");
        assertThat(withoutJsComments(read(SCRIPT)))
                .contains("dataset.again")
                .as("e riguarda proprio quell'etichetta")
                .contains(".story-pick");
    }

    /**
     * <b>Il video sta sotto alle tele, grande quanto loro, non invisibile</b> (Luca, 05/12, con la registrazione dall'iPhone:
     * scelto il video, la cartolina restava vuota). Era un punto trasparente: WebKit non fa partire e non scarica un video che
     * per lui non si vede, e il primo fotogramma non arrivava. Chromium non ha questa regola, e il banco era verde. E un
     * video che non si apre lo dice nel riquadro, invece di tacere.
     */
    @Test
    @DisplayName("il video sotto alla cartolina si vede per WebKit, e un video che non si apre lo dice")
    void theVideoIsVisibleToWebKit() throws IOException {
        String css = read(Path.of("src/main/resources/static/css/app.css"));
        int from = css.indexOf("\n.story-video {");
        assertThat(from).as("la regola del video").isPositive();
        String rule = css.substring(from, css.indexOf('}', from));
        assertThat(rule).contains("width: 100%").contains("height: 100%").contains("z-index: -2")
                .doesNotContain("opacity").doesNotContain("1px").doesNotContain("visibility");
        assertThat(render()).contains("data-video-failed=\"Questo video qui non si apre: provane un altro\"");
        assertThat(withoutJsComments(read(SCRIPT))).contains("setTimeout(nonSiApre, 8000)")
                .contains("v.addEventListener(\"canplay\", pronto)");
    }

    /**
     * <b>Il video esce con i fotogrammi del video scelto</b> (Luca, 05/12: <i>«video girati in 60 fps escono a
     * tipo 24 fps, pessimo»</i>). Il tetto era 30 (e a 60 sul banco ne perdeva ancora: la presa a tempo), la tela si ridipingeva a ogni giro dello schermo e non a ogni fotogramma, e la
     * cartolina a schermo si ridipingeva accanto, raddoppiando il lavoro. Il numero di fotogrammi è misurato sul banco; qui i
     * fatti del sorgente che lo tengono: nessun tetto alla presa della tela, un disegno per fotogramma, la cartolina ferma mentre si
     * registra.
     */
    @Test
    @DisplayName("il video registrato tiene i fotogrammi del video")
    void theVideoKeepsItsFrames() throws IOException {
        String script = withoutJsComments(read(SCRIPT));
        assertThat(script).as("nessun tetto: ogni disegno è un fotogramma").contains("tela.captureStream()")
                .doesNotContain("captureStream(30)")
                .contains("v.requestVideoFrameCallback(passo)")
                .contains("v.addEventListener(\"ended\", basta)");
        int from = script.indexOf("function scorri()");
        String preview = script.substring(from, script.indexOf("\n  }\n", from));
        assertThat(preview).as("la cartolina a schermo ferma mentre si registra").contains("if (!registrando) {");
    }

    /**
     * <b>Il video parte dentro a un tocco</b> (05/12, la seconda registrazione dall'iPhone, col risparmio energetico: lo
     * sfondo fermo e «Non riuscito, riprova» mezzo secondo dopo «Salva il video»). WebKit allora fa partire un video solo
     * dentro a un tocco: il foglio lo sveglia in cattura, prima del bottone, e la registrazione non lo ferma per poi
     * rifarlo partire fuori dal tocco. Il comportamento si è visto sul banco con la regola di WebKit rifatta in Chromium;
     * qui restano i due fatti del sorgente che lo tengono.
     */
    @Test
    @DisplayName("il video parte dentro a un tocco, e la registrazione non lo ferma")
    void theVideoStartsInsideATap() throws IOException {
        String script = withoutJsComments(read(SCRIPT));
        assertThat(script).contains("sheet.addEventListener(\"click\", wakeTheVideo, true)")
                .contains("sheet.addEventListener(\"touchend\", wakeTheVideo, { capture: true, passive: true })");
        int wake = script.indexOf("function wakeTheVideo()");
        String waking = script.substring(wake, script.indexOf("\n  }\n", wake));
        assertThat(waking).as("sveglia solo un video fermo, e lo fa partire")
                .contains("!video.paused").contains("video.play()");
        int from = script.indexOf("function filmato()");
        String recording = script.substring(from, script.indexOf("\n  function ", from + 20));
        assertThat(recording).as("la registrazione non ferma il video").doesNotContain(".pause()");
        assertThat(recording).as("e lo fa ripartire solo se era fermo").contains("if (v.paused) {");
    }

    /**
     * <b>Un video come sfondo</b> (05/12, Luca: <i>«basta mettere video sullo sfondo anziché foto»</i>). Il campo prende anche
     * un video, e le parole che il bottone dice con un video - «Salva il video», «Preparo il video…», «Qui il video non si
     * può salvare» - viaggiano con il markup e lo script le legge con lo stesso nome: rinominarne una sola lascia il bottone
     * muto, o con la parola di prima, senza che niente vada in rosso.
     */
    @Test
    @DisplayName("la cartolina prende anche un video, e il bottone ne dice le parole dal fascio dei messaggi")
    void aVideoCanBeTheBackground() throws IOException {
        String html = render();
        assertThat(html).containsPattern("<input type=\"file\" accept=\"image/\\*,video/\\*\" id=\"story-photo\"");
        String script = withoutJsComments(read(SCRIPT));
        for (String[] coppia : new String[][] {
                {"data-story-video=\"Salva il video\"", "dataset.storyVideo"},
                {"data-story-video-saved=\"Video salvato\"", "\"storyVideoSaved\""},
                {"data-story-preparing=\"Preparo il video…\"", "dataset.storyPreparing"},
                {"data-story-no-video=\"Qui il video non si può salvare\"", "\"storyNoVideo\""},
                {"data-story-again=\"Video pronto: tocca di nuovo\"", "\"storyAgain\""},
                {"data-story-old-app=\"Aggiorna l&#39;app per salvare il video\"", "\"storyOldApp\""}}) {
            assertThat(html).as("il foglio scrive %s", coppia[0]).contains(coppia[0]);
            assertThat(script).as("e lo script lo legge come %s", coppia[1]).contains(coppia[1]);
        }
    }

    /**
     * <b>Le parole delle scelte sono le stesse nei due file.</b> Il foglio scrive
     * {@code value="pennello"}, lo script confronta {@code "pennello"}: rinominarne uno solo non
     * rompe niente e non va in rosso — la cartolina torna in silenzio al carattere pulito e al
     * bianco, e se ne accorge solo chi guarda l'immagine.
     *
     * <p>E la riga dei numeri sta nei margini qualunque cosa ci sia scritto: misurata sulla
     * maratona lenta, col pennello un quinto più grande arrivava a 37 px dal bordo contro i 60 del
     * margine. La misura è stata fatta rendendo la tela; qui resta il fatto sul sorgente, che la
     * riga si restringe invece di uscire.
     */
    /**
     * <b>Le schede sotto la cartolina</b> (26/12, Luca: <i>«ridisegna anche meglio la sezione di creazione della card perché è
     * molto confusionaria»</i>; il mock con le schede: <i>«Mock ok»</i>). La colonna di icone e i vassoi sopra la foto non ci
     * sono più: sotto un'anteprima più piccola cinque schede, un'icona e una parola ciascuna, nell'ordine del mock, e in ogni
     * scheda le sue scelte. I campi sono quelli di prima, con gli stessi nomi: story.js ascolta i loro «change» come prima.
     */
    @Test
    @DisplayName("sotto la cartolina cinque schede: Dati, Carta, Foto, Testo, Colori, ognuna con le sue scelte")
    void theEditorHasFiveTabs() throws IOException {
        String sheet = withTheCard();
        Matcher schede = Pattern.compile("data-story-tab=\"([a-z]+)\"").matcher(sheet);
        List<String> ordine = new java.util.ArrayList<>();
        while (schede.find()) {
            ordine.add(schede.group(1));
        }
        assertThat(ordine).containsExactly("dati", "carta", "foto", "testo", "colori");
        assertThat(sheet.indexOf("data-story-editor")).as("le schede sotto la cartolina, fuori dalla cornice")
                .isGreaterThan(sheet.indexOf("class=\"story-stage\""));
        assertThat(sheet).as("niente piu' colonna ne' vassoi").doesNotContain("story-rail").doesNotContain("data-story-tray")
                .doesNotContain("data-story-tool").doesNotContain("data-story-cycle");
        for (String[] dove : List.of(new String[] {"dati", "name=\"story-layout\""}, new String[] {"dati", "name=\"story-align\""},
                new String[] {"carta", "name=\"story-card-look\""}, new String[] {"carta", "name=\"story-card-palette\""},
                new String[] {"carta", "name=\"story-card-figures\""}, new String[] {"carta", "name=\"story-card-ink\""},
                new String[] {"foto", "data-story-photo"}, new String[] {"foto", "name=\"story-photo-tone\""},
                new String[] {"testo", "data-story-name"}, new String[] {"testo", "name=\"story-font\""},
                new String[] {"colori", "name=\"story-logo-ink\""}, new String[] {"colori", "name=\"story-mask\""},
                new String[] {"colori", "name=\"story-ink\""})) {
            assertThat(pannello(sheet, dove[0])).as(dove[1] + " nella scheda " + dove[0]).contains(dove[1]);
        }
        String colori = pannello(sheet, "colori");
        assertThat(colori.indexOf("name=\"story-logo-ink\"")).as("il logo in cima, il suo posto, poi le scritte")
                .isLessThan(colori.indexOf("name=\"story-mask\"")).isLessThan(colori.indexOf("name=\"story-ink\""));
        assertThat(colori).as("solo cerchi: i nomi sono per il lettore di schermo").contains("class=\"sr-only\"")
                .contains("story-swatches");
        assertThat(sheet).as("le cifre sopra la cartolina restano solo per il lettore di schermo")
                .contains("class=\"story-facts sr-only\"");

        String script = withoutJsComments(read(SCRIPT));
        int mostra = script.indexOf("function showTab(");
        assertThat(script.substring(mostra, script.indexOf("\n  }\n", mostra))).as("una scheda aperta alla volta")
                .contains("panel.hidden = panel.dataset.storyPanel !== name;")
                .contains("tab.setAttribute(\"aria-selected\", on ? \"true\" : \"false\");");
        assertThat(script).contains("[data-story-layout]:checked").contains("disposizione === \"verticali\"")
                .contains("function numeriInColonna(");

        String senza = render();
        assertThat(senza).as("senza la carta dell'allenamento la scheda Carta non c'e'")
                .doesNotContain("data-story-tab=\"carta\"").doesNotContain("data-story-panel=\"carta\"")
                .contains("data-story-tab=\"colori\"");
    }

    /**
     * <b>La cartolina parte già fatta, e si apre su «Dati»</b> (12/11, Luca: <i>«voglio che la card di condivisione presenti
     * queste come impostazioni di default»</i>): i pallini accesi sono quelli della sua cattura - pulito, logo chiaro a destra,
     * scritte chiare, in riga, al centro - e delle schede è aperta solo la prima.
     */
    @Test
    @DisplayName("le impostazioni di partenza della cattura di Luca, e aperta solo la scheda Dati")
    void theCardStartsMadeOnTheFirstTab() {
        String sheet = withTheCard();
        Matcher pannelli = Pattern.compile("<div class=\"story-panel\"[^>]*>").matcher(sheet);
        int chiusi = 0;
        int aperti = 0;
        while (pannelli.find()) {
            if (pannelli.group().contains("hidden")) {
                chiusi++;
            } else {
                aperti++;
                assertThat(pannelli.group()).contains("data-story-panel=\"dati\"");
            }
        }
        assertThat(aperti).isEqualTo(1);
        assertThat(chiusi).isEqualTo(4);
        assertThat(sheet).containsPattern("data-story-tab=\"dati\"[^>]*aria-selected=\"true\"")
                .containsPattern("data-story-tab=\"carta\"[^>]*aria-selected=\"false\"");
        for (String[] acceso : List.of(new String[] {"story-font", "pulito"}, new String[] {"story-logo-ink", "bianco"},
                new String[] {"story-mask", "destra"}, new String[] {"story-ink", "bianco"},
                new String[] {"story-layout", "orizzontali"}, new String[] {"story-align", "centro"})) {
            assertThat(sheet).as(acceso[0] + " parte da " + acceso[1])
                    .containsPattern("name=\"" + acceso[0] + "\"[^>]*value=\"" + acceso[1] + "\"[^>]*checked");
        }
    }

    /**
     * <b>Il nome è un campo della scheda «Testo», e chiuso torna la cartolina intera</b> (23/11, Luca, con la registrazione
     * dello schermo: <i>«dopo aver cliccato conferma o aver cliccato fuori deve tornare a mostrare tutta la card»</i>; dal
     * 26/12 non è più un vassoio sopra la foto, e la tastiera lo porta su come ogni campo del foglio). La tastiera di iOS qui
     * non si apre: la prova guarda i fatti nello script, e le chiusure le ha guardate Chromium.
     */
    @Test
    @DisplayName("il nome sta nella scheda Testo con la sua etichetta; Invio o un tocco fuori lo chiudono e rimettono la vista")
    void theNameIsAFieldOfTheTextTab() throws IOException {
        String testo = pannello(render(), "testo");
        assertThat(testo).contains("for=\"story-name\"").contains("id=\"story-name\"").contains("enterkeyhint=\"done\"");
        String script = withoutJsComments(read(SCRIPT));
        int schede = script.indexOf("function editorTabs(");
        assertThat(script.substring(schede, script.indexOf("\n  }\n", schede)))
                .as("Invio toglie il fuoco, e perso il fuoco si rimette la vista")
                .contains("field.blur();").contains("field.addEventListener(\"blur\", doneNaming);");
        int finito = script.indexOf("function doneNaming(");
        assertThat(script.substring(finito, script.indexOf("\n  }\n", finito)))
                .as("e il foglio e la pagina tornano dove erano")
                .contains("sheet.scrollTop = where.sheet;").contains("window.scrollTo({ top: where.page, behavior: \"instant\" });");
    }

    /** La scheda con quel nome: dal suo attributo alla scheda dopo, o ai «Rimetti» dopo l'ultima. */
    private static String pannello(String sheet, String nome) {
        int inizio = sheet.indexOf("data-story-panel=\"" + nome + "\"");
        assertThat(inizio).as("la scheda " + nome).isPositive();
        int fine = sheet.indexOf("data-story-panel=", inizio + 1);
        return sheet.substring(inizio, fine < 0 ? sheet.indexOf("data-story-trashed", inizio) : fine);
    }

    /** The sheet of a run with the workout's card, so with the «Carta» tab. */
    private static String withTheCard() {
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        java.time.ZoneId rome = java.time.ZoneId.of("Europe/Rome");
        java.time.LocalDate day = java.time.LocalDate.of(2026, 12, 26);
        app.myono.dto.ActivitySummary run = new app.myono.dto.ActivitySummary(java.util.UUID.randomUUID(),
                day.atTime(9, 0).atZone(rome).toInstant(), "RUNNING", "Corsa", 1512, null, null, null, null, null, null,
                null, 380, "IN_APP", java.util.UUID.randomUUID(), null, null, null, null, "HEALTH_CONNECT", "garmin");
        model.put("card", new StoryCard(List.of(new StoryCard.Stat("Durata", "25:12")), false));
        model.put("block", new app.myono.dto.LastSessionCard(run, null, null, null, 300, null));
        model.put("when", new AvailableInTheAppTest.Clock(rome));
        model.put("today", day);
        return TemplatePages.view("fragments/story :: sheet", model);
    }

    /**
     * <b>I testi si allineano a sinistra, al centro o a destra</b> (07/11 sera, Luca: <i>«per la scheda di condivisione voglio
     * che ci sia anche la possibilità di scegliere come centrare i testi, cioè come allinearli. Allineate a sinistra, al centro
     * o a destra»</i>). Una scelta sola, dopo «Disposizione»: allinea le righe dentro al blocco e il blocco non si muove
     * (23/11, Luca: <i>«non deve modificarne la posizione nello spazio ma solo allineamenti del "paragrafo"»</i>; prima la
     * colonna andava al margine, e con lo spostamento del dito sommato usciva dalla cartolina). In riga allinea l'etichetta
     * al numero di ogni colonna. Il nome dell'allenamento no: e' un pezzo a se', che si sposta col dito.
     */
    @Test
    @DisplayName("l'allineamento delle informazioni: sinistra, centro, destra; il nome resta slegato")
    void theTextsAlign() throws IOException {
        String sheet = render();
        int layout = sheet.indexOf("name=\"story-layout\"");
        int align = sheet.indexOf("name=\"story-align\"");
        assertThat(align).as("la scelta c'e', dopo «Disposizione»").isGreaterThan(layout);
        assertThat(sheet.substring(align)).contains("value=\"sinistra\"").contains("value=\"destra\"")
                .containsPattern("name=\"story-align\"[^>]*value=\"centro\"[^>]*checked");

        String script = withoutJsComments(Files.readString(Path.of("src/main/resources/static/js/story.js"),
                StandardCharsets.UTF_8));
        assertThat(script).contains("[data-story-align]:checked");
        int punto = script.indexOf("function puntoDi(x, largo)");
        assertThat(script.substring(punto, script.indexOf("\n  }\n", punto))).as("la scelta sposta le righe dentro al blocco")
                .contains("allineamento === \"sinistra\"").contains("allineamento === \"destra\"");
        int colonna = script.indexOf("function numeriInColonna(");
        assertThat(script.substring(colonna, script.indexOf("\n  }\n", colonna)))
                .as("la colonna resta al centro, qualunque allineamento: si muove solo col dito")
                .contains("var x = (G.W - largo) / 2;").contains("puntoDi(x, largo)")
                .doesNotContain("G.MARGIN;").doesNotContain("G.W - G.MARGIN - largo");
        assertThat(script).as("niente piu' blocco al margine").doesNotContain("function inizioDi(");
        // In riga l'allineamento mette in fila l'etichetta e il numero di ogni colonna, e nient'altro (la sera, Luca: «che non
        // fa altro che allineare il titolo delle informazioni al numero sotto»): la riga resta al centro.
        int riga = script.indexOf("function numeri(");
        assertThat(script.substring(riga, script.indexOf("\n  }\n", riga))).as("la riga al centro, le colonne allineate")
                .contains("var x = (G.W - totale) / 2;").contains("puntoDi(x, larghezze[i])");
        // E il nome dell'allenamento e' slegato dalle informazioni («devo poterlo spostare, metterlo, toglierlo dove voglio»):
        // l'allineamento non lo tocca, parte al centro e si muove col dito per conto suo.
        int titolo = script.indexOf("function titoloECoppa(");
        assertThat(script.substring(titolo, script.indexOf("\n  }\n", titolo))).as("il nome non segue l'allineamento")
                .doesNotContain("puntoDi(").contains("scritta(nome, G.W / 2, q.nome");
    }

    @Test
    @DisplayName("il carattere e l'inchiostro si chiamano allo stesso modo nel foglio e nello script")
    void theChoicesAgree() throws IOException {
        String script = Files.readString(Path.of("src/main/resources/static/js/story.js"),
                StandardCharsets.UTF_8);
        assertThat(script)
                .contains("[data-story-font]:checked").contains("[data-story-ink]:checked")
                .contains("[data-story-logo-ink]:checked").contains("inchiostroMarchio === \"nero\"")
                .contains("carattereScelto === \"pennello\"").contains("carattereScelto === \"racing\"")
                .contains("inchiostro === \"nero\"");

        // "Il claim segue colore del logo": la riga sotto al marchio passa l'inchiostro del
        // marchio, e il colore di una scritta prende quello che la scritta porta prima di quello
        // delle scritte. Tolto uno dei due, il claim torna bianco sotto a un marchio nero senza che
        // niente si rompa.
        String senzaCommenti = withoutJsComments(script);
        int claim = senzaCommenti.indexOf("scritta(sheet.dataset.claim");
        assertThat(claim).as("il claim si scrive").isPositive();
        assertThat(senzaCommenti.substring(claim, senzaCommenti.indexOf("});", claim)))
                .as("con l'inchiostro del marchio, sfumato come lui")
                .contains("inchiostro: inchiostroMarchio")
                .contains("sfuma: true");
        assertThat(senzaCommenti)
                .as("e il colore e l'ombra di una scritta leggono quello")
                .contains("var tinta = opzioni.inchiostro || inchiostro;");
        assertThat(render())
                .contains("data-story-font").contains("data-story-ink").contains("data-story-logo-ink")
                .contains("value=\"pennello\"").contains("value=\"racing\"").contains("value=\"nero\"")
                .contains("value=\"pink\"");

        assertThat(script)
                .as("la riga si restringe fino a stare nei margini")
                .contains("Math.min(1, (G.W - 2 * G.MARGIN - gap) / somma(larghezze))");

        // "Un pelo piu' sottile": Knewave ha un peso solo, quindi il bordo si toglie sulla tela -
        // la scritta ripassata in destination-out con un tratto largo il doppio dell'erosione. Un
        // valore a zero, o un ramo che non ci passa piu', riporta le cifre grasse senza che niente
        // si rompa: e' la forma dei difetti che rendono.
        java.util.regex.Matcher erosione = java.util.regex.Pattern
                .compile("PENNELLO_EROSIONE: (0\\.\\d+)").matcher(script);
        assertThat(erosione.find()).as("l'erosione e' scritta").isTrue();
        assertThat(Double.parseDouble(erosione.group(1))).as("e non e' zero").isPositive();
        int sottile = script.indexOf("function sottile(");
        assertThat(sottile).as("la funzione che assottiglia c'e'").isPositive();
        assertThat(script.substring(sottile, script.indexOf("\n  }\n", sottile)))
                .contains("globalCompositeOperation = \"destination-out\"")
                .contains("lineWidth = 2 * G.PENNELLO_EROSIONE * corpo")
                .contains("strokeText(");
        assertThat(script)
                .as("e le cifre a pennello passano davvero di li'")
                .contains("if (carattereScelto === \"pennello\" && opzioni.ruolo === \"numero\") {\n"
                        + "      sottile(");
    }
}
