package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutSessionView;
import app.myono.view.TemplatePages;

/**
 * La testata del tracker è la pagina 11 del mock (taglio 4b, 26/09): l'occhiello con lo stato, il nome
 * una volta sola, il tempo grande, «3 / 15 serie» a destra e sotto la barra. Un markup e due stati:
 * in corso e finita.
 *
 * <p><b>Il contatore fuori banda è la forma in cui «0 / 20 serie» è rimasto fermo per mesi</b>
 * ({@code src/main/resources/templates/CLAUDE.md}). Adesso sono due elementi - i numeri e la barra -
 * e viaggiano con la carta a ogni spunta: la prova rende la pagina <b>e</b> la risposta a una spunta
 * per nome di vista,
 * con il modello che scrive il controller vero, e conta gli {@code id}. Il frammento prende
 * {@code oob} come parametro e non dal modello (critica della pagina al piano, rischio 1): la testata
 * non porta mai {@code hx-swap-oob}, nemmeno se il modello lo chiedesse.
 *
 * <p><b>Le classi del contatore sono anche della home</b> ({@code fragments/running-workout.html}) e
 * {@code .status} di {@code /connections}: ogni regola nuova sta sotto {@code .session-top}, e la
 * guardia qui sotto lo tiene - con la prova della guardia.
 */
class TheTrackerHeadTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private final TrackerPages pages = new TrackerPages();

    private static int count(String html, String needle) {
        return html.split(Pattern.quote(needle), -1).length - 1;
    }

    /** La carta in cima, dal suo tag d'apertura alla sua chiusura. */
    private static String head(String html) {
        String top = TemplatePages.element(html, "session-top");
        assertThat(top).as("la testata c'e'").isNotEmpty();
        return top;
    }

    @Test
    @DisplayName("in corso: l'occhiello, il nome una volta, il tempo che corre, i numeri e la barra")
    void theRunningHead() {
        WorkoutSessionView workout = TrackerPages.perIlDisegno();
        String page = pages.with(workout).open(workout.id()).page();
        String top = head(page);

        assertThat(top).contains("class=\"session-live\"").contains("In esecuzione")
                .contains("session-live-dot")
                .contains("data-session-running=\"yes\"")
                .contains("data-session-started=\"" + workout.startedAtEpochMs() + "\"")
                .contains("data-session-clock");
        assertThat(TemplatePages.element(top, "data-session-clock"))
                .as("il tempo lo stampa il server, prima di ogni script e dove lo script non parte")
                .containsPattern(">\\s*\\d+:\\d{2}:\\d{2}\\s*<");
        assertThat(count(top, "<h1")).isEqualTo(1);
        assertThat(count(top, "Forza B — tirata")).as("il nome una volta sola: esce dall'occhiello").isEqualTo(1);
        assertThat(page).as("il paragrafo sotto il titolo se n'e' andato (il titolo e una riga)")
                .doesNotContain("In corso — modifica");

        assertThat(count(page, "id=\"session-sets-done\"")).as("un numero solo nella pagina").isEqualTo(1);
        assertThat(count(page, "id=\"session-sets-bar\"")).as("una barra sola").isEqualTo(1);
        assertThat(top).contains("id=\"session-sets-done\"").contains("id=\"session-sets-bar\"");
        String numbers = TemplatePages.element(top, "id=\"session-sets-done\"");
        assertThat(numbers).contains("<b>3</b>").contains(" / 9").contains("serie");
        // A trattini, come tutte le barre dell'app (04/10): uno per esercizio, pieno quando le sue serie sono
        // tutte spuntate, largo quello del primo esercizio da finire.
        String bar = TemplatePages.element(top, "id=\"session-sets-bar\"");
        assertThat(bar).startsWith("<span").contains("dash-progress")
                .as("i numeri sono gia' testo: la barra non li fa leggere due volte")
                .contains("aria-hidden=\"true\"");
        assertThat(count(bar, "<span")).as("la barra e un trattino per esercizio")
                .isEqualTo(1 + workout.exercises().size());
        assertThat(count(bar, "class=\"is-done\""))
                .isEqualTo((int) workout.exercises().stream().filter(e -> e.allSetsDone()).count());
        assertThat(count(bar, "class=\"is-current\"")).isEqualTo(1);
        assertThat(page).as("la testata non viaggia fuori banda").doesNotContain("hx-swap-oob");
        assertThat(top).doesNotContain("style=");
    }

    /**
     * Le parole del tracker con l'accento, non con l'apostrofo: «E' la durata che verra' registrata»
     * stava sotto al tempo (verifica browser, 26/09, D6). Le pagine rese, in corso e finita, non le
     * chiavi: e' quello che si legge.
     */
    @Test
    @DisplayName("nessun «E'» o «verra'» nel tracker: le parole hanno l'accento")
    void theWordsHaveTheirAccents() {
        Pattern apostrophe = Pattern.compile("(?<![\\w'])(?:E|e|verra|sara|puo|piu|gia|cosi|perche|citta)'(?=[\\s.,;:!?<])");
        for (WorkoutSessionView workout : List.of(TrackerPages.inCorso(), TrackerPages.finita())) {
            String page = pages.with(workout).open(workout.id()).page().replaceAll("(?s)<!--.*?-->", "");
            assertThat(page).doesNotContainPattern(apostrophe);
        }
        // «È la durata che verrà registrata» era la riga sotto il tempo mentre corre, e non c'e' piu'
        // (29/09, la carta bassa: TheRunningHeadStaysInViewTest). Resta la guardia sulla forma.
        assertThat(apostrophe.matcher("E' la durata che verra' registrata").find()).as("la guardia la vede").isTrue();
    }

    @Test
    @DisplayName("finita: lo stesso markup, fermo - «Terminato», «Durata», nessun contatore che corre")
    void theFinishedHead() {
        WorkoutSessionView workout = TrackerPages.finita();
        String top = head(pages.with(workout).open(workout.id()).page());

        assertThat(top).contains("session-live is-finished").contains("Terminato")
                .doesNotContain("session-live-dot")
                .doesNotContain("data-session-running")
                .contains("Durata")
                .contains("0:55:00");
        assertThat(TemplatePages.element(top, "id=\"session-sets-done\"")).contains("<b>6</b>").contains(" / 8");
    }

    @Test
    @DisplayName("la settimana di scarico si dice una volta, in cima e a parole; una seduta come le altre non la dice")
    void theLighterWeekIsSaidOnce() {
        WorkoutSessionView open = TrackerPages.inCorso();
        WorkoutSessionView lighter = new WorkoutSessionView(open.id(), open.planName(), open.startedAt(), null, null,
                null, open.exercises(), null, app.myono.model.SportType.STRENGTH, List.of(), null, true);

        String page = pages.with(lighter).open(lighter.id()).page();
        assertThat(count(page, "session-lighter")).as("una riga sola").isEqualTo(1);
        assertThat(head(page)).contains("Settimana di scarico: carichi più leggeri").doesNotContain("%");
        assertThat(pages.with(open).open(open.id()).page()).doesNotContain("session-lighter")
                .doesNotContain("Settimana di scarico");
    }

    /**
     * Lo scarico è una proposta (01/12, Luca: «Scarico deve essere una proposta»): la domanda, con «Abbassa» e «Lascia così»,
     * che mandano solo la scelta; senza proposta, niente. <b>Sotto la testata, non dentro</b> (03/12, con il video della seduta
     * che scorreva da sola a ogni casella toccata: *«fino a pochi giorni fa non lo faceva»*): dentro, la testata ferma in cima
     * diventava alta un terzo dello schermo, e con la tastiera aperta l'iPhone portava il campo sotto di lei.
     */
    @Test
    @DisplayName("lo scarico si propone sotto la testata ferma, con «Abbassa» e «Lascia così»; senza proposta niente")
    void theDeloadIsOffered() {
        WorkoutSessionView open = TrackerPages.inCorso();
        org.mockito.Mockito.when(pages.sessions.deloadOffer(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(true);
        String page = pages.with(open).open(open.id()).page();
        assertThat(head(page)).as("la testata ferma resta bassa").doesNotContain("session-deload");
        assertThat(page.indexOf("session-deload")).as("subito sotto la testata").isGreaterThan(page.indexOf("session-top"));
        String offered = TemplatePages.element(page, "session-deload");
        assertThat(offered).contains("Questa è la settimana di scarico: abbasso i carichi?")
                .contains("action=\"/sessions/" + open.id() + "/deload\"")
                .contains("value=\"lower\"").contains(">Abbassa</button>")
                .contains("value=\"keep\"").contains(">Lascia così</button>");

        org.mockito.Mockito.when(pages.sessions.deloadOffer(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(false);
        assertThat(pages.with(open).open(open.id()).page()).doesNotContain("session-deload");
    }

    @Test
    @DisplayName("nessuna serie: nessun trattino pieno, perche' un esercizio senza serie non e' fatto")
    void noSetsIsNotADoneBar() {
        WorkoutSessionView workout = TrackerPages.senzaSerie();
        String bar = TemplatePages.element(head(pages.with(workout).open(workout.id()).page()),
                "id=\"session-sets-bar\"");

        assertThat(bar).contains("dash-progress").doesNotContain("is-done");
    }

    @Test
    @DisplayName("la spunta: numeri, barra e «Termina» viaggiano con la carta, fuori banda, e solo loro")
    void thePassengerRidesWithTheCard() {
        WorkoutSessionView workout = TrackerPages.perIlDisegno();
        UUID panca = workout.exercises().get(1).id();
        UUID set = workout.exercises().get(1).sets().get(0).id();
        TrackerPages.Answer answer = pages.with(workout).save(workout.id(), panca, set, Map.of(), true);

        assertThat(answer.view()).isEqualTo("fragments/workout-tracker :: exerciseCard");
        String html = answer.html();
        // Dal 14/11 anche «Termina»: chiede di confermare solo senza il foglio «Fine allenamento», e quello che lo decide
        // (un esercizio sostituito per oggi) cambia con una risposta che scambia una carta sola.
        assertThat(count(html, "hx-swap-oob=\"true\"")).as("i tre passeggeri, e nient'altro").isEqualTo(3);
        assertThat(TemplatePages.element(html, "id=\"session-finish\"")).contains("hx-swap-oob=\"true\"")
                .contains("data-confirm=");
        assertThat(count(html, "id=\"session-finish\"")).isEqualTo(1);
        String numbers = TemplatePages.element(html, "id=\"session-sets-done\"");
        String bar = TemplatePages.element(html, "id=\"session-sets-bar\"");
        assertThat(numbers).contains("hx-swap-oob=\"true\"").contains("session-sets").contains("<b>3</b>");
        assertThat(bar).startsWith("<span").contains("hx-swap-oob=\"true\"").contains("session-meter")
                .contains("dash-progress");
        assertThat(count(html, "id=\"session-sets-done\"")).isEqualTo(1);
        assertThat(count(html, "id=\"session-sets-bar\"")).isEqualTo(1);
    }

    @Test
    @DisplayName("fuori banda lo decide il parametro del frammento, non il modello")
    void theHeadNeverRidesOutOfBand() {
        WorkoutSessionView workout = TrackerPages.perIlDisegno();
        Map<String, Object> model = new HashMap<>();
        model.put("workout", workout);
        model.put("trends", Map.of());
        model.put("oobCounter", true);
        model.put("when", new AthleteTimeFormat(java.time.ZoneId.of("Europe/Rome")));
        String html = TemplatePages.view("fragments/workout-tracker :: tracker", model);

        assertThat(head(html)).contains("id=\"session-sets-done\"").doesNotContain("hx-swap-oob");
    }

    // ---------- il foglio di stile ----------

    /** Il punto accanto a «In esecuzione» non pulsa: una pillola che pulsa per un'ora è un difetto. */
    @Test
    @DisplayName("il punto dell'occhiello e' fermo")
    void theDotDoesNotPulse() throws IOException {
        List<String> dot = rulesNaming(css(), "session-live-dot");
        assertThat(dot).isNotEmpty().noneMatch(rule -> rule.contains("animation"));
    }

    /**
     * Le selezioni di oggi che nominano le classi condivise: la home e {@code /connections}. Un
     * elenco chiuso, e ognuna una volta sola: una regola nuova su una di queste classi sta
     * sotto {@code .session-top}, o cambia l'aspetto di una pagina che il taglio non tocca.
     */
    private static final Set<String> SHARED_TODAY = Set.of(
            ".card-top > .status", ".running-workout-stale .session-counter-eyebrow", ".session-counter",
            ".session-counter-eyebrow", ".session-counter-hint", ".session-counter-plan",
            ".session-counter-time", ".status", ".status .dot",
            // La carta della home in grassetto (Luca, 15/11): sotto .running-workout, che nel tracker non c'e'
            // (TheRunningCardIsBoldTest chiede alla cascata che la testata resti com'era).
            ".running-workout .session-counter-eyebrow", ".running-workout .session-counter-time");

    private static final Pattern SHARED = Pattern.compile(
            "\\.(status|session-counter[\\w-]*|session-sets[\\w-]*|session-meter|session-live[\\w-]*)(?![\\w-])");

    @Test
    @DisplayName("ogni regola nuova sulle classi del contatore sta sotto .session-top")
    void theSharedClassesStayAsTheyAre() throws IOException {
        assertThat(strays(css())).as("selettori nudi su classi condivise").isEmpty();
    }

    /**
     * Il corpo delle regole nude condivise, com'e' oggi: le legge la carta della home, e cambiarlo sul
     * posto - «.session-counter-time» da 38 a 46 - e' cambiare la home senza che il taglio la tocchi
     * (verifica delle prove, V17: la guardia sopra vede i selettori nuovi, non le regole cambiate).
     * Non e' un numero che si muove da solo: chi lo cambia cambia la home, e lo scrive qui.
     */
    private static final java.util.Map<String, String> SHARED_BODIES = new java.util.HashMap<>(java.util.Map.of(
            ".session-counter", "display: flex; flex-direction: column; gap: 4px; margin-top: 16px; "
                    + "padding: 8px 0 8px 16px; border-left: 3px solid var(--accent)",
            ".session-counter-eyebrow", "display: flex; flex-wrap: wrap; gap: 4px 8px; font-family: var(--cond); "
                    + "font-size: 12px; letter-spacing: 1.5px; text-transform: uppercase; color: var(--accent-text)",
            ".session-counter-plan", "color: var(--mut2); letter-spacing: 1px",
            // A 400 dal 31/10: le cifre senza grassetto, solo i titoli lo hanno (DA-FARE §50).
            ".session-counter-time", "font-size: 38px; line-height: 1.05; font-weight: 400; color: var(--ink); "
                    + "font-variant-numeric: tabular-nums",
            ".session-counter-hint", "font-size: 12.5px; color: var(--mut2)",
            ".running-workout-stale .session-counter-eyebrow", "color: var(--mut2)",
            ".status", "display: inline-flex; align-items: center; gap: 8px; font-family: var(--cond); "
                    + "font-size: 11.5px; letter-spacing: 1.2px; text-transform: uppercase; color: var(--accent-text)",
            ".status .dot", "width: 7px; height: 7px; border-radius: 50%; background: var(--accent)",
            ".card-top > .status", "margin-left: auto"));

    static {
        // La carta della home in grassetto (Luca, 15/11: «Grassetta un po' il tutto perché si deve vedere bene»): le due
        // regole sotto .running-workout, oltre le dieci coppie che Map.of tiene.
        SHARED_BODIES.put(".running-workout .session-counter-eyebrow", "font-weight: 500");
        SHARED_BODIES.put(".running-workout .session-counter-time", "font-weight: 500");
    }

    @Test
    @DisplayName("le regole nude che la home legge hanno il corpo di oggi")
    void theSharedRulesKeepTheirBodies() throws IOException {
        assertThat(bodies(css())).isEqualTo(SHARED_BODIES);
        assertThat(SHARED_BODIES.keySet()).as("una per selettore di oggi").isEqualTo(SHARED_TODAY);
    }

    /** La guardia prova se stessa: un corpo cambiato sul posto si vede. */
    @Test
    @DisplayName("la guardia vede un corpo cambiato sul posto")
    void theGuardSeesAChangedBody() throws IOException {
        String changed = css().replace("font-size: 38px;", "font-size: 46px;");
        assertThat(bodies(changed)).isNotEqualTo(SHARED_BODIES);
    }

    /** Il corpo di ogni regola nuda condivisa, le dichiarazioni in fila con gli spazi ridotti. */
    private static java.util.Map<String, String> bodies(String sheet) {
        java.util.Map<String, String> out = new java.util.HashMap<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(sheet);
        while (rule.find()) {
            for (String one : rule.group(1).split(",")) {
                String selector = one.strip();
                if (SHARED_TODAY.contains(selector)) {
                    String body = java.util.Arrays.stream(rule.group(2).split(";"))
                            .map(d -> d.strip().replaceAll("\\s+", " ")).filter(d -> !d.isEmpty())
                            .collect(java.util.stream.Collectors.joining("; "));
                    out.merge(selector, body, (a, b) -> a + " | " + b);
                }
            }
        }
        return out;
    }

    /** La guardia prova se stessa: vede un selettore nudo nuovo, lascia passare quello sotto la testata. */
    @Test
    @DisplayName("la guardia vede un selettore nudo, e lascia passare .session-top")
    void theGuardSeesAStray() {
        String sheet = String.join("\n",
                ".session-counter-time { font-variant-numeric: tabular-nums; }",
                ".session-counter-time { font-size: 46px; }",
                ".session-counter-done .session-counter-time { color: red; }",
                "a.status, .session-sets b { margin: 0; }",
                ".session-top .session-counter-time { font-size: 46px; }",
                ".session-top .session-meter > span { background: none; }",
                ".status { color: blue; }");
        assertThat(strays(sheet)).containsExactly(".session-counter-time",
                ".session-counter-done .session-counter-time", "a.status", ".session-sets b");
    }

    /** I selettori che nominano una classe condivisa e non sono ne' di oggi ne' sotto la testata. */
    private static List<String> strays(String sheet) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        java.util.Set<String> today = new java.util.HashSet<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{[^{}]*\\}").matcher(sheet);
        while (rule.find()) {
            for (String one : rule.group(1).split(",")) {
                String selector = one.strip().replaceAll("\\s+", " ");
                // Sotto .session-top anche con uno stato suo: «.session-top.is-running .session-live»
                // e' la carta dell'allenamento in corso (29/09), non la home.
                if (!SHARED.matcher(selector).find() || selector.startsWith(".session-top ")
                        || selector.matches("^\\.session-top\\.[\\w-]+ .*")) {
                    continue;
                }
                // Una di oggi va bene una volta: la seconda regola con lo stesso selettore nudo e'
                // una regola nuova che cambia anche la home ({@code .session-counter-time} a 46).
                if (!SHARED_TODAY.contains(selector) || !today.add(selector)) {
                    out.add(selector);
                }
            }
        }
        return List.copyOf(out);
    }

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** Ogni regola il cui selettore nomina la classe, con un confine dopo il nome. */
    static List<String> rulesNaming(String sheet, String cls) {
        List<String> out = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(sheet);
        Pattern name = Pattern.compile("\\." + Pattern.quote(cls) + "(?![\\w-])");
        while (rule.find()) {
            if (name.matcher(rule.group(1)).find()) {
                out.add(rule.group(1).strip() + " {" + rule.group(2) + "}");
            }
        }
        return out;
    }
}
