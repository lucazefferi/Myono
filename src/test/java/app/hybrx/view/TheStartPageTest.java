package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.controller.StartChoice;
import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.dto.RunningWorkout;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;

/**
 * «Scegli la scheda» (23/10, la soluzione A del mock di Luca), resa con i template e i messaggi veri: al posto di «Che
 * allenamento fai?» e delle pagine a cui portava. La seduta di oggi in cima, le discipline in pastiglie, le schede da
 * scegliere con quella che tocca a lei gia' scelta, INIZIA che dice cosa parte. E il legame con run.js, che apre una
 * disciplina alla volta e riscrive INIZIA: provato sui due lati ({@code src/test/CLAUDE.md}).
 */
class TheStartPageTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 23);
    private static final AthleteNow NOW = new AthleteNow(ROME, TODAY, LocalTime.of(18, 0));
    private static final Path RUN_JS = Path.of("src/main/resources/static/js/run.js");

    private static TrainingPlanView gym(String name) {
        TrainingPlanView shape = GymPages.forzaA();
        return new TrainingPlanView(UUID.randomUUID(), name, null, shape.exercises(), shape.totalSets());
    }

    private static Instant daysAgo(int days) {
        return ZonedDateTime.of(TODAY.minusDays(days), LocalTime.of(20, 0), ROME).toInstant();
    }

    private static PlannedSessionView gymToday() {
        return new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, TODAY, null, null, (short) 75, null, null,
                null, PlannedStatus.PLANNED, null, null, null);
    }

    private static String page(StartChoice choice, PlannedSessionView today, Map<String, Object> more) {
        Map<String, Object> model = new HashMap<>(more);
        model.put("footerHidden", true);
        model.put("draftOwner", "0123456789abcdef0123456789abcdef");
        model.put("todaySession", today);
        model.put("todayPhoto", today == null ? null : "gym");
        model.put("todayVariant", null);
        model.put("choice", choice);
        return TemplatePages.main("training/start", model);
    }

    @Test
    @DisplayName("la pagina come il mock A: «Indietro», oggi in cima, le pastiglie, le schede con la scelta fatta, INIZIA · Gambe")
    void theChoiceAsInTheMock() {
        TrainingPlanView legs = gym("Gambe"), push = gym("Spinta"), arms = gym("Braccia");
        StartChoice choice = StartChoice.of(List.of(push, legs, arms),
                Map.of(legs.id(), daysAgo(8), push.id(), daysAgo(1), arms.id(), daysAgo(4)), NOW, gymToday(), null);
        String page = page(choice, gymToday(), Map.of());

        assertThat(page).contains(">Scegli la scheda<").contains(">Nuova sessione<")
                .as("«Indietro» in alto a sinistra, non la X (24/10)")
                .contains("<a class=\"back-link\" href=\"/dashboard\">Indietro</a>").doesNotContain("orb-x live-close");
        assertThat(page.indexOf("class=\"back-link\"")).as("prima del titolo").isLessThan(page.indexOf(">Scegli la scheda<"));
        String today = TemplatePages.element(page, "class=\"card week-plan live-today\"");
        assertThat(today).as("il promemoria di oggi, con la foto della home").contains("In programma oggi")
                .contains("Palestra").contains("75 min").contains("data-photo=\"gym\"").contains("Venerdì 23/10");

        String chips = TemplatePages.element(page, "class=\"programme-kinds sport-chips\"");
        assertThat(chips).contains(">Palestra<").contains(">Corsa<").contains(">Bici<").contains(">Nuoto<")
                .containsPattern("value=\"STRENGTH\"\\s+checked=\"checked\"");
        assertThat(chips.indexOf(">Palestra<")).as("l'aperta per prima").isLessThan(chips.indexOf(">Corsa<"));
        assertThat(chips).as("il conto delle schede, e niente «0» dove non ce n'e'").contains("<small>3</small>")
                .doesNotContain("<small>0</small>");

        String gym = TemplatePages.element(page, "data-start-panel=\"STRENGTH\"");
        assertThat(gym).contains("is-open").contains("data-start-default=\"" + legs.id() + "\"");
        assertThat(gym).containsPattern("value=\"" + legs.id() + "\"\\s+checked=\"checked\"")
                .contains(">Tocca a lei<").contains("Ultima volta").contains(">8 giorni fa<").contains(">ieri<")
                .contains("5 esercizi · 15 serie").as("la riga non ripete lo sport").doesNotContain("Palestra · 5")
                .contains("href=\"/plans/new?sport=STRENGTH\"").contains("Nuova scheda di palestra");
        assertThat(gym).as("la penna non e' piu' su ogni carta: e' accanto a INIZIA (24/10)").doesNotContain("start-card-open")
                .doesNotContain("href=\"/plans/" + legs.id() + "\"");
        assertThat(gym).as("la palestra non si fa col GPS").doesNotContain("gps:");

        String foot = TemplatePages.element(page, "class=\"live-foot\"");
        assertThat(foot).contains(">Inizia<").contains("· Gambe").contains("5 esercizi · 15 serie")
                .doesNotContain("disabled");
        // Luca, 24/10: «Metterei modifica di fianco il bottone start». Un bottone dello stesso modulo, dopo INIZIA.
        String edit = TemplatePages.element(foot, "data-start-edit");
        assertThat(edit).contains("type=\"submit\"").contains("name=\"azione\" value=\"modifica\"")
                .contains("aria-label=\"Modifica la scheda\"").contains("<svg");
        assertThat(foot.indexOf("data-start-go")).as("a destra di INIZIA").isLessThan(foot.indexOf("data-start-edit"));
        assertThat(page).contains("action=\"/allenamento\"").contains("method=\"post\"")
                .contains("name=\"da\" value=\"allenamento\"");
        assertThat(page).as("la corsa non salvata la scrive run.js, e nasce nascosta").contains("data-live-draft hidden");
    }

    @Test
    @DisplayName("nella corsa la prima carta e' l'attivita' libera col GPS; un nuoto senza schede dice cosa fare")
    void theFreeRunAndAnEmptyDiscipline() {
        StartChoice choice = StartChoice.of(List.of(gym("Gambe")), Map.of(), NOW, null, "RUNNING");
        String page = page(choice, null, Map.of());

        assertThat(page).as("niente seduta oggi, niente carta").doesNotContain("live-today\"")
                .doesNotContain("name=\"seduta\"");
        String run = TemplatePages.element(page, "data-start-panel=\"RUNNING\"");
        assertThat(run).containsPattern("value=\"gps:RUNNING\"\\s+checked=\"checked\"").contains(">Corsa libera<")
                .contains("Senza scheda · col GPS").contains("Tempo, distanza e passo")
                .contains("Nuova scheda di corsa");
        assertThat(TemplatePages.element(page, "class=\"live-foot\"")).contains("· Corsa libera");
        assertThat(TemplatePages.element(page, "data-start-edit")).as("l'attivita' libera non ha una scheda da modificare")
                .contains("disabled");
        assertThat(TemplatePages.element(page, "data-start-panel=\"CYCLING\"")).contains(">Bici libera<")
                .contains("Tempo, distanza e velocità").doesNotContain("/plans/new");
        String swim = TemplatePages.element(page, "data-start-panel=\"SWIMMING\"");
        // Luca, 24/10: «Migliora la schermata quando non ci sono ancora schede»: una carta con la sagoma, il titolo, le tre
        // strade e il comando pieno, al posto della riga grigia e del tratteggio.
        String empty = TemplatePages.element(swim, "class=\"card start-empty\"");
        assertThat(empty).contains(">Ancora nessuna scheda<").contains("la scrivi tu, te la scrive Hybrx o la fotografi")
                .contains("class=\"btn btn-primary start-empty-go\"").contains("Nuova scheda di nuoto")
                .contains("start-empty-ico");
        assertThat(swim).as("niente tratteggio sotto: il comando e' nella carta").doesNotContain("class=\"start-new\"")
                .contains("href=\"/plans/new?sport=SWIMMING\"")
                .doesNotContain("name=\"scelta\"");
    }

    /**
     * Con il GPS spento in «I tuoi consensi» (23/10) la corsa misura solo il tempo: la carta dell'attivita' libera e INIZIA
     * non promettono il GPS.
     */
    @Test
    @DisplayName("col GPS spento in «I tuoi consensi» la corsa libera dice che misura solo il tempo")
    void theFreeRunWithTheGpsOff() {
        StartChoice choice = StartChoice.of(List.of(), Map.of(), NOW, null, "RUNNING");
        String page = page(choice, null, Map.of("gpsOff", true));
        String run = TemplatePages.element(page, "data-start-panel=\"RUNNING\"");
        assertThat(run).contains("Senza scheda · GPS spento").contains("Solo il tempo: i km li scrivi alla fine")
                .doesNotContain("col GPS").doesNotContain("Tempo, distanza e passo");
        assertThat(TemplatePages.element(page, "class=\"live-foot\"")).contains("GPS spento").doesNotContain("col GPS");
    }

    @Test
    @DisplayName("senza niente da far partire INIZIA e' spento; «hai gia' un allenamento in corso» dice quale e porta li'")
    void nothingToStartAndAWorkoutAlreadyOpen() {
        StartChoice nothing = StartChoice.of(List.of(), Map.of(), NOW, null, "SWIMMING");
        UUID open = UUID.randomUUID();
        String page = page(nothing, null, Map.of("workoutAlreadyRunning",
                new RunningWorkout(open, "Gambe", Instant.parse("2026-10-23T16:00:00Z"), true)));

        assertThat(TemplatePages.element(page, "data-start-go")).contains("disabled");
        assertThat(page).as("e non si vede: is-idle, solo con lo script").contains("class=\"live-foot is-idle\"");
        assertThat(TemplatePages.element(page, "class=\"alert alert-error running-blocked\""))
                .contains("href=\"/sessions/" + open + "\"").contains("Gambe").contains("data-arrive-here");
    }

    @Test
    @DisplayName("la seduta di oggi viaggia con INIZIA, per la corsa libera che la chiude")
    void todaysSessionTravels() {
        PlannedSessionView run = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new BigDecimal("8.0"), null, null, null, null, PlannedStatus.PLANNED, null, null,
                app.hybrx.model.SessionKind.EASY_RUN);
        String page = page(StartChoice.of(List.of(), Map.of(), NOW, run, null), run, Map.of());
        assertThat(page).contains("name=\"seduta\" value=\"" + run.id() + "\"").contains("8 km");
    }

    /**
     * Il legame con run.js, sui due lati: ogni {@code data-start-*} che lo script cerca la pagina ce l'ha, e i nomi dei due
     * gruppi di radio sono quelli che il server legge e che lo script ascolta.
     */
    @Test
    @DisplayName("ogni segno che run.js cerca per «Scegli la scheda», la pagina lo scrive")
    void theScriptFindsWhatItLooksFor() throws IOException {
        String page = page(StartChoice.of(List.of(gym("Gambe")), Map.of(), NOW, null, null), null, Map.of());
        String script = Files.readString(RUN_JS);
        String section = script.substring(script.indexOf("«Scegli la scheda»"), script.indexOf("---------- La corsa ----------"));
        Matcher asked = Pattern.compile("\\[(data-start[a-z-]*)\\]|'(data-start[a-z-]*)'").matcher(section);
        int seen = 0;
        while (asked.find()) {
            String name = asked.group(1) != null ? asked.group(1) : asked.group(2);
            if (!"data-start-picked".equals(name)) {
                assertThat(page).as(name).contains(name);
            }
            seen++;
        }
        assertThat(seen).as("il pattern vede i segni dello script").isGreaterThanOrEqualTo(7);
        assertThat(section).contains("input[name=\"scelta\"]").contains("'disciplina'").contains(".start-card")
                .contains(".start-form");
        assertThat(page).contains("name=\"scelta\"").contains("name=\"disciplina\"").contains("class=\"start-form\"")
                .contains("start-card");
        assertThat(section).as("solo testo, dalla pagina").doesNotContain("innerHTML");
    }

    /**
     * Luca, 24/10, con INIZIA fisso sopra al pie' di pagina: <i>«Deve stare sopra al footer se non ci sono schede, se ci
     * sono schede deve stare in fondo»</i>, e poi <i>«Il footer non si deve vedere»</i>. Appiccicato al fondo, in fondo a
     * una pagina alta quanto lo schermo; fisso, copriva il pie' di pagina. Chiesto alla cascata dei due fogli, nell'ordine
     * della pagina.
     */
    @Test
    @DisplayName("INIZIA e' appiccicato al fondo di una pagina alta quanto lo schermo, e il pie' di pagina non si vede")
    void startStaysAboveTheFooter() throws java.io.IOException {
        StringBuilder sheets = new StringBuilder();
        for (String sheet : List.of("app.css", "live.css")) {
            sheets.append(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css", sheet),
                    java.nio.charset.StandardCharsets.UTF_8));
        }
        Cascade css = Cascade.ofText(sheets.toString());
        List<Cascade.El> page = Cascade.chain("html", "body.fills-the-screen", "main.app-shell.live-shell.start");
        List<Cascade.El> form = new java.util.ArrayList<>(page);
        form.add(Cascade.El.of("form.start-form"));
        List<Cascade.El> foot = new java.util.ArrayList<>(form);
        foot.add(Cascade.El.of("div.live-foot"));
        Cascade.Context phone = Cascade.Context.PHONE;
        assertThat(css.winner(foot, "position", phone).value()).as("appiccicato, non fisso").isEqualTo("sticky");
        assertThat(css.winner(foot, "bottom", phone).value()).isEqualTo("0");
        assertThat(css.winner(foot, "margin", phone).value()).as("in fondo alla pagina").startsWith("auto");
        assertThat(css.winner(page, "display", phone).value()).isEqualTo("flex");
        assertThat(css.winner(page, "flex", phone).value()).as("la pagina prende lo spazio sotto alla barra in alto")
                .isEqualTo("1 0 auto");
        assertThat(css.winner(Cascade.chain("html", "body.fills-the-screen"), "min-height", phone).value())
                .as("il corpo e' alto almeno quanto lo schermo").isEqualTo("100dvh");
        assertThat(css.winner(Cascade.chain("html", "body.fills-the-screen", "nav.top"), "width", phone).value())
                .as("la barra in alto non si stringe nella colonna").isEqualTo("100%");
        assertThat(css.winner(form, "flex", phone).value()).isEqualTo("1 0 auto");
        assertThat(css.winner(Cascade.chain("html", "body", "footer.site-footer.is-bare"), "display", phone).value())
                .as("il pie' di pagina non si vede").isEqualTo("none");
    }

    /**
     * <b>Un nome lungo in INIZIA si taglia con i puntini</b> (24/10, Luca, alla domanda: <i>«Tagliato con i puntini»</i>):
     * INIZIA resta su una riga, alta quanto gli altri pieni, e il nome intero e' sulla carta scelta sopra. Misurato a 360
     * con «Ripetute 6×1000 in salita con recupero attivo»: bottone 254 per 64, il nome 97 punti con i puntini.
     */
    @Test
    @DisplayName("un nome lungo in INIZIA si taglia con i puntini, su una riga")
    void aLongNameIsCut() throws java.io.IOException {
        StringBuilder sheets = new StringBuilder();
        for (String sheet : List.of("app.css", "live.css")) {
            sheets.append(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/" + sheet)));
        }
        Cascade css = Cascade.ofText(sheets.toString());
        List<Cascade.El> go = Cascade.chain("html", "body.fills-the-screen", "main.app-shell.live-shell.start",
                "form.start-form", "div.live-foot", "div.start-foot-row", "button.btn.live-go");
        List<Cascade.El> name = new java.util.ArrayList<>(go);
        name.add(Cascade.El.of("em.start-go-name"));
        Cascade.Context phone = Cascade.Context.PHONE;
        assertThat(css.winner(go, "min-width", phone).value()).as("INIZIA cede alla fila").isEqualTo("0");
        assertThat(css.winner(name, "white-space", phone).value()).isEqualTo("nowrap");
        assertThat(css.winner(name, "overflow", phone).value()).isEqualTo("hidden");
        assertThat(css.winner(name, "text-overflow", phone).value()).isEqualTo("ellipsis");
        assertThat(css.winner(name, "min-width", phone).value()).isEqualTo("0");
    }
}
