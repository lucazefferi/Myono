package app.hybrx.view;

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
                "span.goal-target.goal-target-weight", "span.goal-stepper", "button.btn.btn-secondary.goal-step");
        Cascade.Context phone = Cascade.Context.PHONE;
        assertThat(css.winner(list, "grid-template-columns", phone).value()).isEqualTo("repeat(2, minmax(0, 1fr))");
        assertThat(css.winner(list, "grid-auto-rows", phone).value()).isEqualTo("1fr");
        assertThat(css.winner(pick, "position", phone).value()).isEqualTo("relative");
        assertThat(css.winner(box, "opacity", phone).value()).isEqualTo("0");
        assertThat(css.winner(step, "display", Cascade.Context.PHONE_WITHOUT_SCRIPT).value()).isEqualTo("none");
        assertThat(css.winner(step, "display", phone).value()).isEqualTo("grid");
    }
}
