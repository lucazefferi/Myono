package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.GoalsForm;
import app.myono.model.Experience;
import app.myono.model.SportType;

/**
 * {@code /goals} is the mock of 15/12 since 16/12 (Luca: «Obiettivi implementalo»): «Dimmi in cosa posso aiutarti», two
 * tiles that open their part, the disciplines as the tiles of «Nuovo piano» with «Altro», and how long each has been
 * practised in five bands. Sessions, km and sport goals are no longer asked: the plan decides them.
 */
class TheGoalsPageTest {

    @Test
    @DisplayName("la testata, le due tessere, le discipline, il peso, il salva, il disclaimer ultimo; niente pieghe")
    void theOrder() {
        String page = BodyPages.render("user/goals", new BodyPages.Goals().get().model());

        assertThat(page).containsPattern("<header class=\"page-top\">\\s*<h1 class=\"page-title\">Obiettivi</h1>"
                + "\\s*<p class=\"muted\">Per cosa ti alleni: il coach li legge sempre.</p>");
        TheWeightPageReadsLikeTheMockTest.assertInOrder(page, "class=\"page-top\"", "Dimmi in cosa posso aiutarti",
                "data-goals-switch=\"training\"", "data-goals-switch=\"weight\"", "id=\"disciplines\"",
                "id=\"goals-weight\"", "class=\"goals-save\"", "class=\"card disclaimer\"");
        assertThat(TemplatePages.element(page, "class=\"goals-parts\"")).doesNotContain("<details");
    }

    @Test
    @DisplayName("ogni tessera apre la sua parte, ed è spuntata quando la parte ha già una risposta")
    void eachTileOpensItsPart() {
        String page = BodyPages.render("user/goals", new BodyPages.Goals().get().model());

        assertThat(TemplatePages.element(page, "data-goals-part=\"training\"")).contains("id=\"disciplines\"");
        assertThat(TemplatePages.element(page, "data-goals-part=\"weight\"")).contains("id=\"goals-weight\"");
        assertThat(page).as("la corsa scelta: «Allenarmi» spuntata")
                .containsPattern("<input type=\"checkbox\"[^>]*data-goals-switch=\"training\"[^>]*checked")
                .as("il peso target: «Gestire il peso» spuntata")
                .containsPattern("<input type=\"checkbox\"[^>]*data-goals-switch=\"weight\"[^>]*checked");

        BodyPages.Goals empty = new BodyPages.Goals();
        when(empty.users.getGoalsForm(BodyPages.ATHLETE)).thenReturn(GoalsForm.of(List.of(), null, List.of()));
        String blank = BodyPages.render("user/goals", empty.get().model());
        assertThat(blank).as("chi non ha risposto le trova spente")
                .doesNotContainPattern("<input type=\"checkbox\"[^>]*data-goals-switch=\"[a-z]+\"[^>]*checked");
    }

    /** The disciplines are the one discipline tile of the app (src/main/resources/CLAUDE.md), with «Altro» and its name. */
    @Test
    @DisplayName("le discipline sono le tessere di «Nuovo piano», con «Altro» e il suo nome")
    void theDisciplinesAreTiles() {
        String page = BodyPages.render("user/goals", new BodyPages.Goals().get().model());
        String section = TemplatePages.element(page, "id=\"disciplines\"");

        for (SportType sport : SportType.declarable()) {
            String suffix = sport == SportType.OTHER ? "other" : sport.id().toLowerCase();
            assertThat(section).as(sport.id()).containsPattern("class=\"plan-tile\" data-sport=\"[a-z_]+\"")
                    .contains("data-goals-sport=\"" + suffix + "\"");
        }
        java.util.regex.Matcher running = java.util.regex.Pattern
                .compile("<input type=\"checkbox\" name=\"disciplines\\[\\d+\\]\\.selected\" value=\"true\"[^>]*>")
                .matcher(section);
        String runningBox = "";
        while (running.find()) {
            if (running.group().contains("data-goals-sport=\"running\"")) runningBox = running.group();
        }
        assertThat(runningBox).as("la corsa di Giulia è spuntata").contains("checked");
        assertThat(TemplatePages.element(section, "class=\"goals-other\"")).contains("sportName")
                .contains("maxlength=\"" + app.myono.dto.TextLimits.OTHER_SPORT_NAME + "\"");
        assertThat(section).as("le sedute e i km non si chiedono più").doesNotContain("type=\"number\"");
    }

    /** Five bands, five levels (Luca, 16/12): one dropdown per discipline, the saved band chosen. */
    @Test
    @DisplayName("da quanto: una tendina per disciplina, cinque fasce con il livello, la fascia salvata scelta")
    void howLongIsADropdown() {
        BodyPages.Goals server = new BodyPages.Goals();
        AthleteDiscipline running = new AthleteDiscipline(SportType.RUNNING, new BigDecimal("12.50"), 3);
        running = new AthleteDiscipline(running.sport(), running.weeklyKm(), running.weeklySessions(),
                new AthleteDiscipline.Level(null, null, null, null, null, null, null, null, null, Experience.TWO_TO_FOUR));
        when(server.users.getGoalsForm(BodyPages.ATHLETE)).thenReturn(GoalsForm.of(List.of(), null, List.of(running)));
        String page = BodyPages.render("user/goals", server.get().model());

        String years = TemplatePages.element(page, "data-goals-years");
        assertThat(years).contains("Da quanto le pratichi?");
        String row = TemplatePages.element(years, "data-goals-for=\"running\"");
        assertThat(row).contains("<select").contains("Appena iniziato · esordiente").contains("Meno di un anno · principiante")
                .contains("1-2 anni · amatore").contains("2-4 anni · avanzato").contains("Più di 5 anni · esperto")
                .containsPattern("value=\"TWO_TO_FOUR\" selected");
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

    /** I − e + del peso target sono tessere da 27, il segno nell'accento. */
    @Test
    @DisplayName("i − e + da 27 nell'accento")
    void theStepsAreTwentySeven() throws java.io.IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> weight = Cascade.chain("html", "body", "main.app-shell", "form", "div#goals-weight.card",
                "span.goal-target.goal-target-weight", "span.goal-stepper", "button.orb-x.goal-step");
        for (List<Cascade.El> step : List.of(weight)) {
            assertThat(Cascade.px(css.winner(step, "width", Cascade.Context.PHONE, "::before"))).isEqualTo(27);
            assertThat(Cascade.px(css.winner(step, "width", Cascade.Context.PHONE))).as("il bersaglio").isEqualTo(44);
            assertThat(css.winner(step, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--accent-text)");
        }
    }
}
