package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Source-level contract for the daily check-up UX and security boundaries. */
class DailyCheckInComponentTest {
    private static final Path TEMPLATE =
            Path.of("src/main/resources/templates/fragments/daily-check-in.html");
    private static final Path PAGE = Path.of("src/main/resources/templates/check-up/index.html");
    private static final Path DASHBOARD = Path.of("src/main/resources/templates/dashboard/index.html");
    private static final Path STYLES = Path.of("src/main/resources/static/css/checkin.css");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/checkin.js");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/myono/controller/DailyCheckInController.java");
    private static final Path REPOSITORY =
            Path.of("src/main/java/app/myono/repository/DailyCheckInRepository.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V61__daily_check_in.sql");

    @Test
    @DisplayName("five required tap scales, and the words in «Come stai oggi?»")
    void fiveTapMetricsAndFeedback() throws IOException {
        String html = read(TEMPLATE);
        assertThat(occurrences(html, "<fieldset class=\"checkin-metric")).isEqualTo(5);
        assertThat(html).contains("type=\"radio\"").contains("required")
                .contains("type=\"checkbox\"").doesNotContain("type=\"number\"");
        // Il salva lo spegne lo script finche' le cinque scelte non ci sono - non il server, o il
        // foglio aperto senza script non si manderebbe (TheCheckUpOpensWithoutAScriptTest).
        String script = read(SCRIPT);
        assertThat(script).contains("submit.disabled = complete !== metrics.length");
        // E lo fa APPENA PARTE, che e' la meta' che conta: una riga che spegne il salva e che
        // nessuno chiama all'avvio lascerebbe il salva acceso su un foglio vuoto.
        assertThat(script)
                .as("syncCompletion() all'avvio, prima di riaprire il foglio su un errore")
                .containsPattern("syncCompletion\\(\\);\\s*if \\(dialog\\.dataset\\.openOnError");
        // Dal 03/11 il campo libero e' «Come stai oggi?», in cima al foglio, e «Tue considerazioni» non c'e' piu': due
        // caselle di testo nello stesso foglio. Il tetto e' quello di sempre, TextLimits.CHECKIN_FEEDBACK, lo stesso che
        // il server applica (CheckUpTalkController, DailyCheckIn.MAX_FEEDBACK_LENGTH).
        String code = html.replaceAll("(?s)<!--.*?-->", "");
        assertThat(code)
                .as("le parole dell'atleta, nella casella in cima, con il tetto che applica anche il server")
                .doesNotContain("fragments/your-take :: take(")
                .contains("th:maxlength=\"${T(app.myono.dto.TextLimits).CHECKIN_FEEDBACK}\"");
    }

    @Test
    @DisplayName("DOMS areas are hidden and disabled until soreness is greater than one")
    void domsAreasNeedMoreThanOne() throws IOException {
        String html = read(TEMPLATE);
        String script = read(SCRIPT);
        assertThat(html)
                .contains("th:hidden=\"${checkInForm.sorenessLevel == null "
                        + "or checkInForm.sorenessLevel <= 1}\"")
                .contains("th:disabled=\"${checkInForm.sorenessLevel == null "
                        + "or checkInForm.sorenessLevel <= 1}\"");
        assertThat(script)
                .contains("Number(selected.value) > 1")
                .contains("input.disabled = !enabled")
                .contains("domsAreas.hidden = !enabled")
                .contains("if (!enabled) input.checked = false");
    }

    /**
     * <b>La home ha due porte, la pagina dedicata la carta, e il foglio e' scritto una volta.</b>
     *
     * <p>Dal 26/09 (mock 01) sulla home il check-up da fare e' una pastiglia sotto la parola dello
     * stato (la regola di DECISIONI: <i>«immediately below the readiness state word»</i>) e una riga
     * in «Oggi»; fatto, spariscono tutte e due. La carta con la piega resta a {@code /check-up}, che
     * tiene sempre il riepilogo e la modifica. Il foglio e' un frammento solo, incluso dalla carta e
     * dalla porta, e lo scambio d'indirizzo ({@code /check-up} o {@code /check-in}) sta nel foglio.
     */
    @Test
    @DisplayName("home keeps a green door to a saved check-up while the dedicated page keeps editing available")
    void homeAndDedicatedPageHaveDistinctFlows() throws IOException {
        String html = read(TEMPLATE).replaceAll("(?s)<!--.*?-->", "");
        String page = read(PAGE);
        String dashboard = read(DASHBOARD);

        // Dal taglio 7 (mock 02) la carta non si piega: con `open` fisso era una piega che non si
        // piegava. «Oggi», lo stato, i cinque cerchi e il comando (TheCheckUpPageReadsLikeTheMockTest).
        assertThat(html)
                .as("la carta della pagina dedicata, aperta")
                .contains("th:fragment=\"card\"")
                .doesNotContain("checkin-disclosure")
                .contains("class=\"checkin-snapshot\"")
                .as("la carta di «In programma» sparisce a check-up fatto; la pastiglia resta, nel colore di dettaglio (30/09, 08/10)")
                .containsPattern("<th:block th:fragment=\"door\">\\s*<div class=\"checkin-door\"[^>]*th:if=\"\\$\\{dailyCheckIn == null}\"")
                .containsPattern("<div class=\"checkin-door\" th:if=\"\\$\\{dailyCheckIn != null}\"")
                .containsPattern("th:fragment=\"programCard\"[^>]*th:if=\"\\$\\{dailyCheckIn == null}\"")
                .as("e il foglio scritto una volta, con lo scambio d'indirizzo dentro")
                .contains("th:fragment=\"dialog\"")
                .contains("${standaloneCheckUp == true} ? @{/check-up} : @{/check-in}")
                .doesNotContain("daily-checkin-card--home")
                .doesNotContain("#strings.replace")
                .doesNotContain("#{checkup.");
        assertThat(occurrences(html, "~{fragments/daily-check-in :: dialog}"))
                .as("incluso dalla carta e dalla porta, e da nessun altro")
                .isEqualTo(2);
        assertThat(occurrences(html, "<dialog class=\"checkin-dialog\""))
                .as("e scritto una volta sola")
                .isEqualTo(1);
        assertThat(page)
                .contains("#{checkin.title}")
                .contains("#{checkin.saved}")
                .contains("~{fragments/daily-check-in :: card}")
                .doesNotContain("#{nav.home}");
        assertThat(dashboard)
                .contains("th:if=\"${checkUpSaved}\"")
                .contains("#{checkin.saved}");
    }

    /**
     * <b>Le porte con lo script: su tutta la pagina, e il collegamento si ferma.</b>
     *
     * <p>Sulla home le porte sono due, e la riga di «Oggi» sta fuori dalla pastiglia che porta il
     * foglio: agganciate solo dentro alla carta, la riga navigava a {@code /check-up?compila=true}
     * invece di aprire il foglio lì. E sono collegamenti veri, per chi non ha lo script: senza
     * {@code preventDefault()} il foglio si apriva <b>e</b> la pagina se ne andava. È una proprietà
     * del browser; finché lo script non si prova in un browser, qui si tiene come fatto sul sorgente,
     * come {@code TheDatesTheyMarkedTest} fa per {@code app.js}.
     */
    @Test
    @DisplayName("le porte del check-up si agganciano su tutta la pagina e fermano il collegamento")
    void theDoorsAreCaughtEverywhere() throws IOException {
        String script = read(SCRIPT).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
        int doors = script.indexOf("document.querySelectorAll('[data-checkin-open]')");
        assertThat(doors).as("tutte le porte della pagina, non quelle dentro alla carta").isGreaterThan(-1);
        String handler = script.substring(doors, script.indexOf("});", doors));
        assertThat(handler).contains("event.preventDefault()").contains("openDialog(dialog)");
    }

    /**
     * <b>{@code ?compila=true} non resta nell'indirizzo.</b> Chiuso il foglio con la X, l'indirizzo
     * diceva ancora {@code ?compila=true}, e ricaricando il foglio si riapriva da solo (verifiche del
     * 26/09). Dal taglio 7 lo toglie la strada generica dei fogli aperti dal server: il foglio porta
     * {@code data-sheet-autoopen-drop="compila"}, e {@code app.js} lo toglie aprendolo. Prima lo toglieva
     * un pezzo di {@code checkin.js}, la seconda strada per la stessa cosa (DA-FARE §23). La X, arrivato
     * aperto, e' un collegamento alla pagina senza il parametro: senza script chiude davvero.
     */
    @Test
    @DisplayName("aperto dal server, il foglio dice quale parametro togliere e si chiude anche senza script")
    void theAskIsForgotten() throws Exception {
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        model.put("checkInForm", new app.myono.dto.DailyCheckInForm());
        model.put("standaloneCheckUp", true);
        model.put("checkInSheetOpen", true);
        String open = TemplatePages.view("fragments/daily-check-in :: dialog", model);
        assertThat(open.substring(0, open.indexOf('>'))).contains("data-sheet-autoopen-drop=\"compila\"");
        String x = TemplatePages.element(open, "checkin-close");
        assertThat(x).startsWith("<a").contains("href=\"/check-up\"").contains("data-sheet-close")
                .doesNotContain("data-checkin-close");

        model.put("checkInSheetOpen", false);
        String closed = TemplatePages.view("fragments/daily-check-in :: dialog", model);
        assertThat(closed.substring(0, closed.indexOf('>'))).doesNotContain("data-sheet-autoopen");
        assertThat(TemplatePages.element(closed, "checkin-close")).startsWith("<button").contains("data-checkin-close");
        assertThat(read(SCRIPT)).as("la seconda strada e' tolta").doesNotContain("searchParams.delete('compila')");
    }

    @Test
    @DisplayName("the bottom sheet is native, thumb-sized and motion-safe")
    void accessibleFastInteraction() throws IOException {
        String html = read(TEMPLATE);
        String css = read(STYLES);
        assertThat(html).contains("<dialog class=\"checkin-dialog\"")
                .contains("role=\"progressbar\"").contains("data-checkin-close");
        assertThat(css).contains("min-height: 44px").contains("margin: auto auto 0")
                .contains("@media (prefers-reduced-motion: reduce)");
    }

    @Test
    @DisplayName("identity and day never come from the request, and the database enforces bounds")
    void tenantAndSchemaBoundaries() throws IOException {
        String controller = read(CONTROLLER);
        String repository = read(REPOSITORY);
        String migration = read(MIGRATION);
        assertThat(controller)
                .contains("currentUser.get().id()")
                .contains("@RequestParam(name = \"range\"")
                .doesNotContain("@RequestParam(\"userId\"")
                .doesNotContain("@RequestParam(\"day\"");
        assertThat(repository).contains("findByKeyUserIdAndKeyCheckInDate")
                .contains("findHistory")
                .contains("check_in_date BETWEEN :startDate AND :endDate")
                .contains("findLatestByUserId")
                .contains("ON CONFLICT (user_id, check_in_date) DO UPDATE");
        assertThat(migration).contains("PRIMARY KEY (user_id, check_in_date)")
                .contains("REFERENCES users(id) ON DELETE CASCADE")
                .contains("CHECK (sleep_quality BETWEEN 1 AND 5)")
                .contains("CHECK (soreness_areas_mask BETWEEN 0 AND 511)");
    }

    @Test
    @DisplayName("history uses five separate accessible series and bounded period controls")
    void historyChartsStaySeparateAndAccessible() throws IOException {
        String page = read(PAGE);
        String css = read(STYLES);
        String script = read(SCRIPT);

        assertThat(page)
                .contains("checkin.trend.days7")
                .contains("checkin.trend.days30")
                .contains("checkin.trend.days90")
                .contains("th:each=\"series : ${checkInHistory.series()}\"")
                .contains("<path class=\"checkin-chart-line\"")
                .contains("<table class=\"sr-only\"")
                .as("il dito e la tastiera del modulo comune (22/11), con l'elenco dei punti e la tabella per chi legge")
                .contains("data-chart-touch")
                .contains("tabindex=\"0\"")
                .contains("<ol class=\"chart-points\" hidden>")
                .doesNotContain("<title th:text=\"|${point.day()}")
                .doesNotContain("combinedScore");
        assertThat(css)
                .contains(".checkin-trend--sleep")
                .contains(".checkin-trend--soreness")
                .contains("@media (max-width: 620px)");
        assertThat(script).as("il fumetto sotto al grafico e i punti da toccare uno per uno sono andati (22/11)")
                .doesNotContain("initialiseTrendSeries");
        String app = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/js/app.js"));
        assertThat(app.substring(app.indexOf("Il dito sui grafici")))
                .as("le frecce scorrono i punti, Esc toglie il fumetto")
                .contains("'ArrowLeft'").contains("'ArrowRight'").contains("event.key === 'Escape'");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static long occurrences(String text, String needle) {
        return Pattern.compile(Pattern.quote(needle)).matcher(text).results().count();
    }
}
