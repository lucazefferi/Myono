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

    /**
     * The grip is for writing a plan, not for reading one: a saved plan moves its rows with «Riordina» (Luca, 09/12: «Le schede
     * spostabili devono essere solo nella sezione di creazione e modifica schede»). Until then every saved block and exercise
     * had one.
     */
    @Test
    @DisplayName("la palestra in lettura non ha la presa; in «Modifica» sì, i blocchi salvati sì, la creazione anche nello stampo")
    void onlyTheCreationHasTheGrip() {
        var run = new app.myono.dto.TrainingPlanView(UUID.randomUUID(), "Ripetute", null, List.of(), 0,
                app.myono.model.SportType.RUNNING, List.of(
                        app.myono.dto.UniformBlocks.view(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WARMUP,
                                1, 2000, null, null, null, null),
                        app.myono.dto.UniformBlocks.view(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WORK,
                                4, 1000, null, null, 90, null)));
        String savedBlocks = AScheduleOfEverySportTest.blocksPage(new GymPages.Server(), run, java.util.Map.of());
        assertThat(savedBlocks).as("la scheda a blocchi salvata si scrive sempre: la presa c'è (21/12)")
                .contains("data-plan-create-block-list").contains("data-row-grip").doesNotContain("data-rows-still")
                .contains("<noscript><a class=\"plan-reorder-open\"");

        String savedGym = GymPages.planPage(new GymPages.Server().read(GymPages.forzaA()));
        assertThat(savedGym).contains("data-plan-create-exercise-list").doesNotContain("data-row-grip")
                .contains("data-rows-still=\"still\"");
        assertThat(savedGym).as("«Riordina» solo senza script (21/12): con lo script si trascina in «Modifica»")
                .contains("<noscript><a class=\"plan-reorder-open\"");
        // In «Modifica» the saved gym card has the grip (21/12, a tester: «a fianco quando apri il modifica quella barretta
        // che ti permette di trascinarlo»).
        String editedGym = GymPages.planPage(new GymPages.Server().open(GymPages.forzaA(), null));
        assertThat(editedGym).contains("data-plan-create-exercise-list").contains("data-row-grip")
                .doesNotContain("data-rows-still");

        java.util.Map<String, Object> runModel = new java.util.HashMap<>();
        new GymPages.Server().newPlan("RUNNING", runModel);
        String creation = TemplatePages.main("plan/new", runModel);
        assertThat(creation).contains("data-plan-create-block-list").contains("data-row-grip")
                .doesNotContain("data-rows-still");
        String stencil = TemplatePages.element(creation, "data-plan-create-block-template");
        assertThat(stencil).as("un blocco nuovo nasce con la presa").contains("data-row-grip");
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

    /**
     * «Modifica» of a saved gym card keeps the rows of the reading view (21/12, a tester: «quando vai in modifica [...] diventa
     * tutto più piccolo invece dovrebbe rimanere tutto come la visualizzazione»), with room on the left for the grip. And since
     * 29/12 the creation too, where a card read from photos kept rows of 28 («Qui sono troppo piccoli. Allarghiamo»).
     */
    @Test
    @DisplayName("in creazione, in «Modifica» e nei blocchi le righe sono alte come in lettura, con lo spazio per la presa")
    void theEditedRowsReadLikeTheReadOnes() throws java.io.IOException {
        for (String mode : List.of("is-reading", "is-writing", "blocks", "creation")) {
            var specs = new java.util.ArrayList<>(SHELL);
            specs.addAll("blocks".equals(mode)
                    ? List.of("form.plan-blocks", "div.plan-create-exercise-list.is-glance[data-plan-create-block-list]",
                            "details.plan-create-exercise-card", "summary.plan-create-exercise-summary.has-thumb")
                    : List.of("creation".equals(mode) ? "form.plan-create-wizard" : "form.plan-create-wizard.plan-gym-draft." + mode,
                            "div.plan-create-exercise-list.is-glance"
                    + "[data-plan-create-exercise-list]", "details.plan-create-exercise-card",
                    "summary.plan-create-exercise-summary.has-thumb"));
            var chain = new java.util.ArrayList<>(Cascade.chain(specs.toArray(String[]::new)));
            int row = SHELL.size() + 2;
            chain.set(row, chain.get(row).at(true, false));
            var won = Cascade.app().winner(chain, "min-height", Cascade.Context.PHONE);
            assertThat(won == null ? null : won.value()).as(mode).isEqualTo("64px");
            chain.addAll(Cascade.chain("span.exercise-thumb"));
            assertThat(Cascade.app().winner(chain, "width", Cascade.Context.PHONE).value()).as("la miniatura, " + mode)
                    .isEqualTo("40px");
            chain.remove(chain.size() - 1);
            chain.addAll(Cascade.chain("span.plan-create-exercise-summary-copy", "strong.plan-create-exercise-summary-name"));
            assertThat(Cascade.app().winner(chain, "white-space", Cascade.Context.PHONE).value()).as("un nome lungo va a capo, " + mode)
                    .isEqualTo("normal");
            chain.subList(chain.size() - 2, chain.size()).clear();
            if (!"is-reading".equals(mode)) {
                var pad = Cascade.app().winner(chain, "padding-left", Cascade.Context.PHONE);
                assertThat(pad == null ? null : pad.value()).as("lo spazio della presa").isEqualTo("32px");
            }
        }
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
        assertThat(winner("padding-left", list + "[data-rows-still]", card + "[open]", "summary.plan-create-exercise-summary"))
                .as("sulla scheda salvata il posto della presa non resta vuoto").isEqualTo("16px");
        assertThat(winner("padding-left", list + "[data-rows-still]", card, "summary.plan-create-exercise-summary"))
                .isEqualTo("0");
        assertThat(winner("background", list, card + ".is-dragging"))
                .as("la regola delle righe strette toglie il fondo; la riga in aria lo riprende").isEqualTo("var(--surface)");
    }
}
