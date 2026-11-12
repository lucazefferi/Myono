package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code /goals} è la pagina 18 del mock quanto alla testata, e resta quella di prima nel resto (taglio 6,
 * 26/09).
 *
 * <p>Davide sulle discipline: *«lascia visualizzazione esattamente così come è ora, semplicemente
 * ingloba le sue sezioni»* e *«deve essere la prima cosa che utente seleziona … ma dopo non gli
 * interessa»*: «Cosa alleni?» prima, piegata, aperta quando è vuota; gli obiettivi dentro la piega della
 * loro disciplina. Il mock porta gli obiettivi fuori, a riquadri: non si porta (decisione per Davide).
 * La testata esce dalla carta, con la riga vera: gli obiettivi non accendono più le sezioni della home.
 */
class TheGoalsPageTest {

    @Test
    @DisplayName("la testata con la riga vera, «Cosa alleni?» prima e piegata, il peso, il salva, il disclaimer ultimo")
    void theOrder() {
        String page = BodyPages.render("user/goals", new BodyPages.Goals().get().model());

        assertThat(page).containsPattern("<header class=\"page-top\">\\s*<h1 class=\"page-title\">Obiettivi</h1>"
                + "\\s*<p class=\"muted\">Per cosa ti alleni: il coach li legge sempre.</p>");
        TheWeightPageReadsLikeTheMockTest.assertInOrder(page, "class=\"page-top\"", "id=\"disciplines\"",
                "id=\"goals-weight\"", "class=\"goals-save\"", "class=\"card disclaimer\"");
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(TemplatePages.element(page, "id=\"disciplines\"")))
                .as("chi ha già risposto la trova piegata").doesNotContain("open");
        assertThat(TemplatePages.element(page, "id=\"disciplines\"")).contains("class=\"goal-fold\"");
    }

    @Test
    @DisplayName("chi non ha ancora risposto la trova aperta")
    void openWhenEmpty() {
        BodyPages.Goals server = new BodyPages.Goals();
        when(server.users.getDisciplines(BodyPages.ATHLETE)).thenReturn(List.of());

        String page = BodyPages.render("user/goals", server.get().model());

        assertThat(TheWeightSheetComesBackAsTypedTest.opening(TemplatePages.element(page, "id=\"disciplines\"")))
                .contains("open");
    }

    /**
     * L'avviso «Scegli un obiettivo» della home porta dritto agli obiettivi (Luca, 02/11: <i>«con link diretto alla sezione
     * appropriata»</i>): gli obiettivi stanno nella piega di ogni disciplina dentro «Cosa alleni?», che per chi ha già
     * risposto è chiusa. Con {@code ?obiettivi} il server la manda aperta.
     */
    @Test
    @DisplayName("dall'avviso della home, ?obiettivi: «Cosa alleni?» arriva aperta anche a chi ha già risposto")
    void openFromTheHomeBanner() {
        String page = BodyPages.render("user/goals", new BodyPages.Goals().getAsking("obiettivi").model());

        assertThat(TheWeightSheetComesBackAsTypedTest.opening(TemplatePages.element(page, "id=\"disciplines\"")))
                .contains("open");
    }

    /**
     * Il peso piu' adatto al telefono (24/10, Luca: <i>«Anche questo piu mobile friendly fai mock»</i>, e dai mock la A): le
     * quattro direzioni in tessere due per due con la loro sagoma - restano caselle, e lo script delle direzioni le tiene
     * una sola, come il server -, il peso target con − e + di mezzo chilo che partono dal peso di adesso, e «Salva
     * obiettivi» fuori da una carta sua.
     */
    @Test
    @DisplayName("il peso in tessere con la sagoma, il peso target con − e +, il salva fuori dalla carta")
    void theWeightReadsLikeTheMock() {
        String page = BodyPages.render("user/goals", new BodyPages.Goals().get().model());
        String weight = TemplatePages.element(page, "id=\"goals-weight\"");

        String tiles = TemplatePages.element(weight, "class=\"goal-list goal-tiles\"");
        for (String goal : List.of("weight_loss", "weight_gain", "weight_maintenance", "body_recomposition")) {
            assertThat(tiles).as(goal).contains("id=\"goal-" + goal + "\"");
        }
        assertThat(tiles.split("<svg", -1)).as("una sagoma per tessera").hasSize(5);
        assertThat(tiles.split("type=\"checkbox\"", -1)).as("ancora caselle").hasSize(5);

        String stepper = TemplatePages.element(weight, "class=\"goal-stepper\"");
        assertThat(stepper).contains("data-goal-step=\"-0.5\"").contains("data-goal-step=\"0.5\"")
                .contains("aria-label=\"Mezzo chilo in meno\"").contains("aria-label=\"Mezzo chilo in più\"")
                .contains("id=\"targetWeightKg\"");
        assertThat(stepper.indexOf("data-goal-step=\"-0.5\"")).as("il meno a sinistra del campo")
                .isLessThan(stepper.indexOf("id=\"targetWeightKg\""));
        assertThat(TemplatePages.element(page, "class=\"goals-save\"")).contains("Salva obiettivi")
                .doesNotContain("class=\"card\"");
    }

    /**
     * Quattro tessere, quattro disegni (24/10, Luca: <i>«Si falle diverse»</i>). La ricomposizione aveva la freccia del
     * rialzo, che e' lo stesso disegno della freccia su di «Prendere peso» con un altro nome: si confronta quello che si
     * vede, non il nome. Ora ha le due frecce affiancate, una giu' e una su.
     */
    @Test
    @DisplayName("le quattro tessere del peso hanno quattro disegni diversi")
    void everyTileHasItsOwnDrawing() {
        String page = BodyPages.render("user/goals", new BodyPages.Goals().get().model());
        List<String> drawings = new java.util.ArrayList<>();
        for (String goal : List.of("weight_loss", "weight_gain", "weight_maintenance", "body_recomposition")) {
            String tile = TemplatePages.element(page, "id=\"goal-" + goal + "\"");
            assertThat(tile).as(goal).isNotEmpty();
            String svg = TemplatePages.element(tile, "<svg");
            assertThat(svg).as(goal + " ha la sua sagoma").isNotEmpty();
            drawings.add(svg.replaceAll("\\s+", " "));
        }
        assertThat(drawings).doesNotHaveDuplicates();
    }

    /** Le tessere due per due e alte uguale, la casella nascosta dentro alla sua tessera, il − e il + spariti senza script. */
    @Test
    @DisplayName("due per due, righe alte uguale, la casella nella tessera, i bottoni solo con lo script")
    void theTilesAreTwoByTwo() throws java.io.IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> list = Cascade.chain("html", "body", "main.app-shell", "form", "div#goals-weight.card",
                "ul.goal-list.goal-tiles");
        List<Cascade.El> pick = new java.util.ArrayList<>(list);
        pick.add(Cascade.El.of("li.goal"));
        pick.add(Cascade.El.of("label.goal-pick"));
        List<Cascade.El> box = new java.util.ArrayList<>(pick);
        box.add(Cascade.El.of("input"));
        List<Cascade.El> step = Cascade.chain("html", "body", "main.app-shell", "form", "div#goals-weight.card",
                "span.goal-target.goal-target-weight", "span.goal-stepper", "button.orb-x.goal-step");
        Cascade.Context phone = Cascade.Context.PHONE;
        assertThat(css.winner(list, "grid-template-columns", phone).value()).isEqualTo("repeat(2, minmax(0, 1fr))");
        assertThat(css.winner(list, "grid-auto-rows", phone).value()).isEqualTo("1fr");
        assertThat(css.winner(pick, "position", phone).value()).isEqualTo("relative");
        assertThat(css.winner(box, "opacity", phone).value()).isEqualTo("0");
        assertThat(css.winner(step, "display", Cascade.Context.PHONE_WITHOUT_SCRIPT).value()).isEqualTo("none");
        assertThat(css.winner(step, "display", phone).value()).isEqualTo("inline-grid");
    }

    /**
     * «Cosa alleni?» a tessere (24/10, Luca: <i>«Fammi mock per migliorare cosa alleni»</i>, dai mock la B, e sopra:
     * <i>«Togli icona modifica in alto a destra e tendini bottoni - + più piccola 27 px come i bottoni x»</i>, e sulla prima
     * versione, che aveva la tessera della configurazione guidata: <i>«Deve essere uguale a questo»</i>). La riga e' una
     * carta: l'icona, il nome e il cerchio della spunta; aperta, le sedute e i km fra − e +, e «I tuoi obiettivi» con
     * quelli scelti a destra.
     */
    @Test
    @DisplayName("«Cosa alleni?»: righe-carta con la spunta, − e +, gli obiettivi scelti nella piega chiusa, nessuna penna")
    void theDisciplinesAreTiles() {
        String page = BodyPages.render("user/goals", new BodyPages.Goals().get().model());
        String section = TemplatePages.element(page, "id=\"disciplines\"");

        assertThat(section).contains("class=\"discipline-list discipline-rows\"");
        assertThat(TemplatePages.element(section, "<summary")).as("la penna non c'e' piu'")
                .doesNotContain("discipline-edit").doesNotContain("card-fold-count");
        java.util.regex.Matcher row = java.util.regex.Pattern.compile("(?s)<li class=\"discipline\">(.*?)</li>\\s*(?=<li class=\"discipline\">|</ul>\\s*</details>)").matcher(section);
        int rows = 0;
        while (row.find()) {
            rows++;
            String li = row.group(1);
            assertThat(TemplatePages.element(li, "class=\"discipline-pick\"")).contains("type=\"checkbox\"")
                    .contains("class=\"discipline-pick-name\"").contains("class=\"discipline-pick-tick\"");
            String body = TemplatePages.element(li, "class=\"discipline-body\"");
            // Un campo solo, intero, con il tetto di tutta l'app (25/10: «Togli più e meno anche nelle sedute», «Il campo
            // è int», «Valore massimo 18»).
            java.util.regex.Matcher field = java.util.regex.Pattern.compile("<input[^>]*weeklySessions[^>]*>").matcher(body);
            assertThat(field.find()).as("le sedute").isTrue();
            assertThat(field.group()).contains("type=\"number\"").contains("step=\"1\"").contains("min=\"0\"")
                    .contains("max=\"" + app.myono.dto.DisciplineChoice.MAX_WEEKLY_SESSIONS + "\"");
            assertThat(body).doesNotContain("goal-step");
        }
        assertThat(rows).as("le discipline ci sono").isGreaterThanOrEqualTo(5);
        // I km un campo solo, senza − e + (25/10, «Togli + e - diventa solo una input»): il riquadro ha il campo e basta.
        java.util.regex.Matcher km = java.util.regex.Pattern.compile("(?s)<span class=\"discipline-target\">\\s*<span class=\"discipline-unit\">Km a settimana</span>(.*?)</span>").matcher(section);
        int kms = 0;
        while (km.find()) {
            kms++;
            assertThat(km.group(1)).contains("weeklyKm").doesNotContain("goal-step").doesNotContain("goal-stepper");
        }
        assertThat(kms).as("i km dove li chiede: corsa, trail e le altre").isGreaterThanOrEqualTo(2);
        String chosen = TemplatePages.element(TemplatePages.element(section, "class=\"goal-fold\""), "class=\"goal-fold-chosen\"");
        assertThat(chosen).as("la piega chiusa dice quali sono scelti, o che non ce n'e'").isNotEmpty()
                .containsPattern("<span>[^<]+</span>");
        // E la frase di quando non ce n'e' nessuno sta sulla riga, per lo script che la riscrive mentre si spunta (25/10).
        assertThat(chosen).contains("data-none=\"Nessuno scelto\"");
    }

    /** La carta scelta ha il bagliore in alto a sinistra, e una non scelta non mostra i suoi campi: sul foglio, perche' sono {@code :has}. */
    @Test
    @DisplayName("scelta, la carta ha il bagliore in alto a sinistra e nessun bordo nell'accento; spenta, i campi non si vedono")
    void theChosenCardIsAccented() throws java.io.IOException {
        String css = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        // Il bagliore in alto a sinistra e nessun bordo dell'accento (25/10: «Le card devono avere il bagliore in alto a
        // sinistra dove c'è l'icona e togli il bordo verde esterno»).
        String chosen = css.substring(css.indexOf(".discipline-rows > .discipline:has(.discipline-pick input:checked) {"));
        chosen = chosen.substring(0, chosen.indexOf('}'));
        assertThat(chosen).contains("radial-gradient(130% 90% at 0 0, color-mix(in srgb, var(--accent) 16%, transparent)")
                .contains("border-color: var(--accent);").as("un pixel e l'alone fuori, come le carte delle schede (mock A): niente anello dentro")
                .contains("0 0 0 3px var(--accent-soft)").doesNotContain("inset");
        assertThat(css)
                .contains(".discipline-rows .discipline:not(:has(.discipline-pick input:checked)) .discipline-body { display: none; }");
        // Nessun anello sulla testa della carta dopo un tocco («La linea che indico non ci deve essere», 25/10): il fuoco
        // della tastiera sta attorno al cerchio.
        assertThat(css).doesNotContainPattern("\\.discipline-rows \\.discipline-pick:focus-within")
                .contains(".discipline-rows .discipline-pick input:focus-visible ~ .discipline-pick-tick {");
    }

    /**
     * I − e + del peso target sono tessere da 27, il segno nell'accento (le sedute e i km non li hanno piu' dal 25/10); il
     * riquadro delle sedute sta sul fondo scuro; e la freccia della piega torna in fondo al titolo.
     */
    @Test
    @DisplayName("i − e + da 27 nell'accento, e la freccia di «Cosa alleni?» a destra")
    void theStepsAreTwentySeven() throws java.io.IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> weight = Cascade.chain("html", "body", "main.app-shell", "form", "div#goals-weight.card",
                "span.goal-target.goal-target-weight", "span.goal-stepper", "button.orb-x.goal-step");
        List<Cascade.El> target = Cascade.chain("html", "body", "main.app-shell", "form",
                "details#disciplines.card.card-fold.discipline-card", "ul.discipline-list.discipline-rows", "li.discipline",
                "div.discipline-body", "div.discipline-steps", "span.discipline-target");
        for (List<Cascade.El> step : List.of(weight)) {
            assertThat(Cascade.px(css.winner(step, "width", Cascade.Context.PHONE, "::before"))).isEqualTo(27);
            assertThat(Cascade.px(css.winner(step, "width", Cascade.Context.PHONE))).as("il bersaglio").isEqualTo(44);
            assertThat(css.winner(step, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--accent-text)");
        }
        // Il riquadro sulla superficie scura, come nel mock (25/10, «È più scuro»): con --field usciva un velo chiaro.
        assertThat(css.winner(target, "background", Cascade.Context.PHONE).value())
                .isEqualTo("var(--surface-2)");
        List<Cascade.El> mark = Cascade.chain("html", "body", "main.app-shell", "form",
                "details#disciplines.card.card-fold.discipline-card", "summary", "span.session-detail-mark");
        assertThat(css.winner(mark, "margin-left", Cascade.Context.PHONE).value()).isEqualTo("auto");
    }

    /** La carta di una disciplina come quella di «Scegli la scheda» (25/10, dai mock la A): chiesto alla cascata. */
    @Test
    @DisplayName("la carta della disciplina ha la faccia, l'angolo, il nome e il cerchio delle carte delle schede")
    void theCardIsLikeTheScheduleCard() throws java.io.IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> card = Cascade.chain("html", "body", "main.app-shell", "form",
                "details#disciplines.card.card-fold.discipline-card", "ul.discipline-list.discipline-rows", "li.discipline");
        Cascade.Context phone = Cascade.Context.PHONE;
        // La carta stessa sul foglio: la regola della carta scelta e' un :has, che la cascata non sa valutare sul <li>.
        String sheet = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        String face = sheet.substring(sheet.indexOf(".discipline-rows > .discipline {"));
        face = face.substring(0, face.indexOf('}'));
        assertThat(face).contains("border-radius: var(--r-sm);").contains("background: var(--metal-face);")
                .contains("box-shadow: var(--edge-lit), var(--lift-edge), var(--shadow-card);");
        List<Cascade.El> pick = new java.util.ArrayList<>(card);
        pick.add(Cascade.El.of("label.discipline-pick"));
        assertThat(Cascade.px(css.winner(pick, "font-size", phone))).isEqualTo(17);
        List<Cascade.El> tick = new java.util.ArrayList<>(pick);
        tick.add(Cascade.El.of("span.discipline-pick-tick"));
        assertThat(Cascade.px(css.winner(tick, "width", phone))).isEqualTo(28);
    }
}
