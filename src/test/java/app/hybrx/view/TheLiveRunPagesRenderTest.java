package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.controller.LiveWorkoutController;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;

/**
 * Le due pagine della corsa dal vivo (lotto 1 dei moduli in esecuzione, 10/10), rese con i template e i messaggi veri.
 *
 * <p>La scelta come il mock 0: la seduta di oggi, le quattro modalita' con quella di oggi gia' scelta, INIZIA, la X. La
 * corsa come i mock 1a-1d: uno stato alla volta, il bersaglio della seduta, le pastiglie dello sport solo senza seduta. E
 * il legame fra i due file della corsa: ogni parola che run.js chiede la pagina ce l'ha (un legame si prova sui due lati,
 * {@code src/test/CLAUDE.md}), su una pagina a cui il telefono da' la posizione e che quindi scrive solo testo.
 */
class TheLiveRunPagesRenderTest {

    private static final Path RUN_JS = Path.of("src/main/resources/static/js/run.js");

    private static PlannedSessionView easyRun() {
        return new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, LocalDate.now(), null,
                new BigDecimal("8.0"), null, null, null, null, PlannedStatus.PLANNED, null, null, SessionKind.EASY_RUN,
                null, null);
    }

    private static String runPage(SportType sport, PlannedSessionView session) {
        Map<String, Object> model = new HashMap<>();
        model.put("fullScreen", true);
        model.put("draftOwner", "0123456789abcdef0123456789abcdef");
        model.put("runSport", sport);
        model.put("runSports", List.of(SportType.RUNNING, SportType.TRAIL, SportType.CYCLING));
        model.put("runSession", session);
        model.put("targetMeters", session == null ? null : 8000);
        model.put("targetSeconds", null);
        return TemplatePages.main("training/live-run", model);
    }

    @Test
    @DisplayName("la corsa pronta: lo sport, START, le tre pastiglie, l'anello vuoto, un titolo solo")
    void theRunIsReady() {
        String page = runPage(SportType.RUNNING, null);

        assertThat(page).contains("data-run-state=\"ready\"").contains("data-sport=\"RUNNING\"")
                .contains("data-draft-owner=\"0123456789abcdef0123456789abcdef\"")
                .contains("data-save-url=\"/api/allenamento/corsa\"").contains("data-token-url=\"/api/allenamento/gettone\"");
        assertThat(page.split("<h1", -1).length - 1).isEqualTo(1);
        assertThat(page).contains(">Corsa</span></h1>").contains("data-run-start").contains("data-run-pause")
                .contains("data-run-resume").contains("data-run-stop").contains(">00:00<");
        assertThat(TemplatePages.element(page, "class=\"programme-kinds live-run-sports\""))
                .contains("href=\"/allenamento/corsa?sport=TRAIL\"").contains(">Bici<").contains("is-on");
        assertThat(page).as("una fascia cardio Hybrx non la unisce").contains("Usi un orologio?")
                .doesNotContain("fascia cardio");
        assertThat(page).as("una pagina con la posizione si apre e si chiude intera: nessun collegamento htmx")
                .doesNotContain("hx-get").doesNotContain("hx-post").doesNotContain("hx-boost");
    }

    @Test
    @DisplayName("dalla seduta di oggi: il suo nome e il bersaglio, e lo sport non si cambia")
    void fromTodaysSession() {
        String page = runPage(SportType.RUNNING, easyRun());

        assertThat(page).contains("Fondo lento").contains("8 km").contains("data-target-m=\"8000\"");
        assertThat(page).as("«6,42 di 8 km» lo scrive run.js dal bersaglio della corsa; da pronta solo «Tempo», mock 1a")
                .contains("data-run-of hidden></span>").contains("data-run-title");
        assertThat(page).doesNotContain("live-run-sports");
    }

    @Test
    @DisplayName("in bici la velocita' al posto del passo")
    void onTheBike() {
        String page = runPage(SportType.CYCLING, null);
        assertThat(page).contains("data-bike=\"yes\"").contains(">Velocità<").contains("km/h").contains(">Bici</span></h1>");
    }

    @Test
    @DisplayName("ogni parola che run.js chiede, la pagina della corsa ce l'ha")
    void everyWordTheScriptAsksForIsOnThePage() throws IOException {
        String page = runPage(SportType.RUNNING, null);
        Set<String> onThePage = new LinkedHashSet<>();
        Matcher keys = Pattern.compile("data-k=\"([^\"]+)\"").matcher(page);
        while (keys.find()) {
            onThePage.add(keys.group(1));
        }
        String script = Files.readString(RUN_JS);
        Set<String> asked = new LinkedHashSet<>();
        Matcher literal = Pattern.compile("\\bt(?:\\['([a-zA-Z.]+)'\\]|\\.([a-zA-Z]+)\\b)").matcher(script);
        while (literal.find()) {
            asked.add(literal.group(1) != null ? literal.group(1) : literal.group(2));
        }
        Matcher errors = Pattern.compile("showError\\('([a-zA-Z.]+)'").matcher(script);
        while (errors.find()) {
            asked.add(errors.group(1));
        }
        Matcher problems = Pattern.compile("gpsProblem = '([a-zA-Z.]+)'").matcher(script);
        while (problems.find()) {
            asked.add(problems.group(1));
        }
        // Le chiavi composte: lo stato, il GPS e lo sport.
        for (String state : List.of("ready", "running", "paused", "done")) {
            asked.add("state." + state);
        }
        for (String gps : List.of("waiting", "ready", "on", "paused", "lost", "none")) {
            asked.add("gps." + gps);
        }
        for (SportType sport : List.of(SportType.RUNNING, SportType.TRAIL, SportType.CYCLING)) {
            asked.add("sport." + sport.name());
        }
        // E le due del buco del GPS, scelte con un ternario.
        assertThat(script).contains("'gap.straight' : 'gap.dropped'");
        asked.add("gap.straight");
        asked.add("gap.dropped");
        assertThat(asked).as("il pattern vede le chiavi dello script").contains("otherTab", "screen.off", "of",
                "error.network", "noGps.denied");
        assertThat(onThePage).containsAll(asked);
    }

    @Test
    @DisplayName("la corsa scrive solo testo: niente th:utext nei due template, niente innerHTML ne' console nello script")
    void theRunWritesOnlyText() throws IOException {
        for (String template : List.of("training/live-run.html", "training/live-choice.html")) {
            assertThat(Files.readString(Path.of("src/main/resources/templates", template))).doesNotContain("utext");
        }
        // Senza i commenti: quello che spiega perche' la console non c'e' la nomina (src/test/CLAUDE.md).
        String script = Files.readString(RUN_JS).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
        assertThat(script).doesNotContain(".innerHTML").doesNotContain("insertAdjacentHTML").doesNotContain("console.")
                .doesNotContain("eval(").doesNotContain("new Function").contains("redirect: 'manual'");
    }

    @Test
    @DisplayName("sulla home, «Aggiungi attivita'» ha per prima «Inizia un allenamento», verso la scelta")
    void theHomeStartsAWorkout() throws Exception {
        String sheet = TemplatePages.element(new HomePages().render(Map.of()), "id=\"add-activity\"");
        assertThat(sheet).contains("Inizia un allenamento").contains("href=\"/allenamento\"");
        assertThat(sheet.indexOf("href=\"/allenamento\"")).as("prima di «Programma» e «Registra»")
                .isLessThan(sheet.indexOf("/planned"));
    }

    @Test
    @DisplayName("la scelta: la seduta di oggi in cima e gia' scelta, le quattro modalita', INIZIA e la X")
    void theChoice() {
        Map<String, Object> model = new HashMap<>();
        PlannedSessionView today = easyRun();
        model.put("fullScreen", true);
        model.put("draftOwner", "0123456789abcdef0123456789abcdef");
        model.put("todaySession", today);
        model.put("modes", LiveWorkoutController.Mode.values());
        model.put("chosenMode", LiveWorkoutController.Mode.CORSA);
        String page = TemplatePages.main("training/live-choice", model);

        assertThat(page).contains("Che allenamento fai?").contains("In programma oggi").contains("Fondo lento")
                .contains("8 km").contains("name=\"seduta\" value=\"" + today.id() + "\"");
        assertThat(page).contains("Corsa, trail, bici").contains("Ripetute").contains("Hyrox")
                .contains("CrossFit e circuiti").contains(">Inizia<").contains("action=\"/allenamento\"");
        assertThat(page).containsPattern("value=\"corsa\"\\s+checked=\"checked\"");
        assertThat(page).contains("class=\"orb-x live-close\" href=\"/dashboard\"");
        assertThat(page).as("la corsa non salvata la scrive run.js, e nasce nascosta").contains("data-live-draft hidden");
    }
}
