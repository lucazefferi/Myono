package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il grassetto solo ai titoli (31/10, Luca: «Togli il grassetto da tutti i testi che non siano titoli o titoli di schede»,
 * DA-FARE §50; e ai mock, «1 no, 2 senza grassetto»: nemmeno i bottoni pieni e le cifre grandi). Ogni peso sopra 400, in
 * ogni foglio di stile, sta su una regola dell'elenco qui sotto: i titoli della pagina, delle carte, dei fogli e delle
 * sezioni, e il nome di una scheda o di un esercizio in testa alla sua carta. Una regola nuova che mette il grassetto a
 * una riga, a un'etichetta o a un bottone va rossa; un titolo nuovo si aggiunge all'elenco. Dal 02/11 anche gli avvisi
 * importanti (Luca: «Va bene grassetto su avvisi importanti»), scritti nell'elenco uno per uno.
 */
class NothingIsBoldButTitlesTest {

    private static final Set<String> TITLES = Set.of("h1, h2, h3", ".goals-parts .goals-q", ".actions-hint > b", "nav.top .logo", ".card h1.page-title, .card h2",
            ".card h3", ".page-top .page-title", ".plan-exercise-list-head h2", ".menu-title", ".menu-install-title",
            ".plan-line-name-input", ".nutrition-title", ".card-title-row h2, .card-title-row h3",
            ".agenda-sheet .agenda-sheet-title", ".plan-create-choice-title", ".plan-create-step-title",
            ".plan-create-exercise-summary-name", ".import-drop-title", ".hurt-choice-title", ".error-page h1, .error-page h2", ".install-arrives .install-arrives-h",
            ".week-plan .next-planned-title", ".today-slide-name", ".plan-card-preview-title",
            // What is on today in Bento's condition card (15/12 night, Luca chose «normale, peso 500» over 400).
            ":root[data-style=\"bento\"] .readiness-today .today-slide-name",
            // Vetro (22/12, the approved mocks): what is on today in the first card, and how the check-up stands.
            ".vetro-today-words b", ".vetro-left .checkin-door-word",
            // «CONDIZIONE: OTTIMA» (Luca, 23/12): the word in the colour of its band, twelve pixels tall.
            ".gauge-state b",
            // «Energia istantanea» (30/12, Davide): the state of the day, one word in its colour.
            ".energy-state",
            // Its feed (22/12, the same mocks): the athlete's name, and the card of the workout in the letters of the Racing card.
            ":root[data-style=\"galassia\"] .post-head strong", ":root[data-style=\"galassia\"] .post-card-name",
            ":root[data-style=\"galassia\"] .post-card-hero", ":root[data-style=\"galassia\"] .post-card-row dd",
            "h2.home-section-title", ".plan-line-name select.plan-block-kind-name", ".plan-block-title-text",
            ".checkin-today-title",
            // The question of the notice in «Grafici» when the watch's charts are missing (21/12, «un avviso bello grosso»).
            ".charts-missing-title",
            // The dates of a week in «Le prossime settimane» (11/12): the title of its card.
            ".coming-week-dates",
            ".lp h1, .lp h2", ".lp h3", ".live-draft-title", ".live-today-title", ".start-card-name",
            // La parola di un bottone (19/12, Luca: «le scritte in bianco così piccole dentro tutti i bottoni si leggono
            // male»): il comando è la sola cosa sul bottone, e si legge al secondo peso.
            ".btn", ".agenda-command", ".plan-new",
            ".live-run-title", ".live-iv-notice-title", ".notices-pop-title",
            // Gli avvisi importanti (02/11, Luca: «Va bene grassetto su avvisi importanti»): i compromessi sotto l'anteprima di
            // «Riorganizza» e la domanda sulle due sedute nello stesso giorno.
            ".adapt-card .adapt-compromises li, .replan-doubles p",
            // «Il tuo 2026» (27/12, the approved mock): one title and one number a screen, read from an arm's length; and its card.
            ".yr-year", ".yr-year > b", ".yr-number", ".yr-pie-all > b", ".yr-line b", ".yr-tile > b", ".yr-record-value", ".yr-card-title",
            // I titoletti del coach (03/11, Luca: «dovrebbero essere un titoletto del testo, in grassetto»).
            "strong.coach-head",
            // Il titolo grande della carta del piano appena nato e quello dei giorni di questa settimana (04/11, mock B).
            ".plan-adapts .plan-adapts-h", ".plan-adapts .plan-adapts-sub",
            // The answer one has chosen in the opening of the landing (27/12, the approved mock): the word of a button.
            ".lp-try__row button[aria-pressed=\"true\"]",
            // E il nastro sopra i piani, un avviso importante (Luca, 08/11: «GRATIS DURANTE LA BETA»).
            ".lp-plans .lp-plans__beta",
            // The titles of the rows, of the sports and of the questions of the landing (27/12): what one reads first, and small text under it.
            ".lp-versus tbody th",
            ".lp-sport span",
            ".lp-question summary",
            // One question a screen (28/12, the try-out «Myono snello», approved): the number one is setting, the four answers with
            // their photo, the question inside a page, what the days add up to, the week's name, and the guide's title.
            ".onboarding .onboarding-big input", ".onboarding .step-ask", ".np-way b", ".pf-now", ".onboarding .day-said",
            ".plan-guide-card h2.plan-guide-h", ".card-day-what",
            // A screen each (01/01, Davide, the approved mock): an answer, the title of a card, the number one is setting.
            ".np-pick", ".np-card h2", ".plan-make .plan-step .plan-q", ".np-dial input", ".np-sum b", ".np-years legend", ".np-other b", ".gw-h", ".gw-said b",
            ".gw-ticks > .is-now", ".gw-choice b",
            // E i bottoni della vetrina, le chiamate all'azione (Luca, 08/11: «Cta grassettate con alone neon»): l'eccezione
            // ai bottoni pieni senza grassetto del 31/10, solo sulla vetrina.
            ".lp-btn",
            // La carta dell'allenamento in corso sulla Home, della palestra e dal vivo (Luca, 15/11: «Grassetta un po' il
            // tutto perché si deve vedere bene, io stesso prima non lo vedevo»; «La carta in Home»): l'occhiello, il tempo
            // e «Torna all'allenamento». Non la testata del tracker, che ha le stesse classi (TheRunningCardIsBoldTest).
            ".running-workout .session-counter-eyebrow, .running-workout .session-counter-time, "
                    + ".running-workout .running-workout-since, .running-workout .running-workout-back",
            // Il tempo del recupero, sopra la barra durante la seduta (Davide, 20/11: «Timer grassetto»): si legge da terra.
            ".rest-timer-n",
            // La carta nera della cartolina nel feed (19/12, Luca ha approvato le catture con le cifre in Inter Tight 800, come
            // la carta «Editoriale» da cui viene): il numero grande, le unità e i valori in riga.
            ".post-card-hero", ".post-card small", ".post-card-row dd");

    // Anche la scorciatoia `font:`, dove il peso viene prima della misura: il 1846 dentro l'anello di «Bruciate oggi» era
    // `font: 700 10px` e la pulizia del 31/10, che cercava solo `font-weight`, l'ha lasciato in grassetto (Luca, 02/11).
    private static final Pattern BOLD = Pattern.compile(
            "(?:font-weight:\\s*|\\bfont:\\s*(?:(?:italic|oblique|normal|small-caps)\\s+)*)(500|600|650|700|750|800|900|bold|bolder)\\b");

    /** Le regole di un foglio con il loro selettore, senza commenti; un blocco che ne contiene altri (@media) non conta. */
    static List<String[]> rules(String css) {
        String text = css.replaceAll("(?s)/\\*.*?\\*/", " ");
        List<String[]> out = new ArrayList<>();
        Deque<int[]> open = new ArrayDeque<>();
        int selectorStart = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') {
                open.push(new int[] {selectorStart, i});
                selectorStart = i + 1;
            } else if (c == '}') {
                if (!open.isEmpty()) {
                    int[] rule = open.pop();
                    String body = text.substring(rule[1] + 1, i);
                    if (body.indexOf('{') < 0) {
                        out.add(new String[] {text.substring(rule[0], rule[1]).trim().replaceAll("\\s+", " "), body});
                    }
                }
                selectorStart = i + 1;
            } else if (c == ';') {
                selectorStart = i + 1;
            }
        }
        return out;
    }

    @Test
    @DisplayName("nessun foglio di stile mette il grassetto fuori dai titoli")
    void nothingIsBoldButTitles() throws IOException {
        List<String> bold = new ArrayList<>();
        try (Stream<Path> sheets = Files.list(Path.of("src/main/resources/static/css"))) {
            for (Path sheet : sheets.filter(p -> p.toString().endsWith(".css")).sorted().toList()) {
                for (String[] rule : rules(Files.readString(sheet, StandardCharsets.UTF_8))) {
                    // I caratteri dichiarati e quelli a scelta della cartolina da condividere hanno i pesi del loro
                    // disegno, come in TwoWeightsPerFontTest: non sono testo dell'interfaccia.
                    if (rule[0].startsWith("@font-face") || rule[0].contains(".story-font-")) {
                        continue;
                    }
                    Matcher weight = BOLD.matcher(rule[1]);
                    if (weight.find() && !TITLES.contains(rule[0])) {
                        bold.add(sheet.getFileName() + ": " + rule[0] + " -> " + weight.group(1));
                    }
                }
            }
        }
        assertThat(bold).as("grassetto fuori dai titoli: a 400, o il selettore nell'elenco se è un titolo").isEmpty();
    }

    @Test
    @DisplayName("il pattern vede ogni modo di scrivere il grassetto, e lascia passare 400")
    void theGuardSeesEverySpelling() {
        for (String weight : new String[] {"500", "600", "650", "700", "750", "800", "bold"}) {
            assertThat(BOLD.matcher(".x { font-weight: " + weight + "; }").find()).as(weight).isTrue();
        }
        assertThat(BOLD.matcher(".x { font-weight: 400; }").find()).isFalse();
        for (String shorthand : new String[] {"font: 700 10px var(--sans)", "font: bold 12px serif", "font: italic 600 13px/1.2 x"}) {
            assertThat(BOLD.matcher(".x { " + shorthand + "; }").find()).as(shorthand).isTrue();
        }
        assertThat(BOLD.matcher(".x { font: 400 10px var(--sans); }").find()).isFalse();
        assertThat(BOLD.matcher(".x { font-size: 700px; }").find()).isFalse();
        assertThat(rules("/* .a { font-weight: 600 } */ @media (x) { .b { font-weight: 600; } }"))
                .extracting(r -> r[0]).containsExactly(".b");
    }
}
