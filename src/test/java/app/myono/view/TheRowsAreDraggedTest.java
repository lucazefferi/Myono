package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Luca, 04/12: <i>«metti ovunque la logica di trascinare blocchi per spostarli durante la creazione e modifica»</i>. Ogni riga
 * degli elenchi della creazione e della scheda a blocchi salvata ha la presa nel suo sommario ({@code data-row-grip}); il gesto
 * è in app.js, e dopo lo spostamento i due moduli che conoscono gli elenchi rinumerano i nomi dei campi. Il gesto col dito si
 * prova nel browser (DECISIONI 2026-12-04 (14)); qui le parti che lo tengono insieme.
 */
class TheRowsAreDraggedTest {

    private static final List<String> SHELL = List.of("html", "body", "main.app-shell");

    /** Chi vince per l'ultimo elemento; la riga ({@code details}) non è figlia unica: una presa c'è solo con due righe. */
    private static String winner(String property, String... tail) throws java.io.IOException {
        var specs = new java.util.ArrayList<>(SHELL);
        specs.addAll(List.of(tail));
        var chain = new java.util.ArrayList<>(Cascade.chain(specs.toArray(String[]::new)));
        int row = SHELL.size() + 1;
        chain.set(row, chain.get(row).at(true, false));
        var won = Cascade.app().winner(chain, property, Cascade.Context.PHONE);
        return won == null ? null : won.value();
    }

    @Test
    @DisplayName("ogni blocco della scheda salvata ha la presa, e anche lo stampo di un blocco nuovo")
    void everyBlockHasItsGrip() {
        var run = new app.myono.dto.TrainingPlanView(UUID.randomUUID(), "Ripetute", null, List.of(), 0,
                app.myono.model.SportType.RUNNING, List.of(
                        app.myono.dto.UniformBlocks.view(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WARMUP,
                                1, 2000, null, null, null, null),
                        app.myono.dto.UniformBlocks.view(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WORK,
                                4, 1000, null, null, 90, null)));
        String page = AScheduleOfEverySportTest.blocksPage(new GymPages.Server(), run, java.util.Map.of());
        assertThat(page.split("data-row-grip", -1)).as("due blocchi e lo stampo").hasSize(4);
    }

    @Test
    @DisplayName("le carte degli esercizi della palestra in creazione hanno la presa, anche quella nuova")
    void everyExerciseCardHasItsGrip() throws java.io.IOException {
        String create = Files.readString(Path.of("src/main/resources/templates/fragments/plan-create.html"));
        assertThat(create.split("data-row-grip", -1)).as("la carta proposta e lo stampo").hasSize(3);
    }

    @Test
    @DisplayName("lo spostamento rinumera i campi dei blocchi e degli esercizi, e il tocco sulla presa non apre la riga")
    void theMoveRenumbers() throws java.io.IOException {
        String script = Files.readString(Path.of("src/main/resources/static/js/app.js"));
        assertThat(script).contains("list.dispatchEvent(new CustomEvent('plan-rows-moved'");
        assertThat(script.split("addEventListener\\('plan-rows-moved'", -1)).as("i blocchi e gli esercizi").hasSize(3);
        assertThat(script).contains("event.target.closest('[data-row-grip]')");
    }

    @Test
    @DisplayName("la presa c'è solo negli elenchi da scrivere, e la riga trascinata è piena anche fra le righe strette")
    void theGripAndTheLiftedRow() throws java.io.IOException {
        String list = "div.plan-create-exercise-list.is-glance[data-plan-create-block-list]";
        String card = "details.plan-create-exercise-card";
        assertThat(winner("display", list, card, "summary.plan-create-exercise-summary", "span.plan-grip.plan-row-grip"))
                .isEqualTo("flex");
        assertThat(winner("display", "div.plan-read", card, "summary.plan-create-exercise-summary",
                "span.plan-grip.plan-row-grip")).as("fuori dagli elenchi da scrivere").isEqualTo("none");
        assertThat(winner("background", list, card + ".is-dragging"))
                .as("la regola delle righe strette toglie il fondo; la riga in aria lo riprende").isEqualTo("var(--surface)");
    }
}
