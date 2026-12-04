package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Luca, 04/12, sulla scheda di un Hyrox a righe strette, con «Corsa» arancione fra le stazioni arancioni: <i>«I blocchi di
 * corsa falli con font bianco»</i>. Nell'Hyrox e nell'OCR l'elenco porta {@code has-runs}, e il nome di un blocco di lavoro
 * senza stazione né esercizio ({@code data-run-block}) prende l'inchiostro del testo; le stazioni restano nel colore del
 * lavoro. In una scheda di corsa ogni blocco è una corsa, e lì il colore resta quello del tipo.
 */
class ARunBlockReadsWhiteTest {

    private static final List<String> LIST = List.of("html", "body", "main.app-shell");

    private static String nameColour(String list, String card) throws java.io.IOException {
        var chain = new java.util.ArrayList<>(LIST);
        chain.add(list);
        chain.add(card);
        chain.add("summary.plan-create-exercise-summary");
        chain.add("span.plan-create-exercise-summary-copy");
        chain.add("strong.plan-create-exercise-summary-name");
        return Cascade.app().winner(Cascade.chain(chain.toArray(String[]::new)), "color", Cascade.Context.PHONE).value();
    }

    @Test
    @DisplayName("nell'Hyrox il nome di una corsa è bianco, quello di una stazione resta nel colore del lavoro")
    void aRunIsWhite() throws java.io.IOException {
        String hyroxList = "div.plan-create-exercise-list.is-glance.has-runs";
        assertThat(nameColour(hyroxList, "details.plan-create-exercise-card[data-block-kind=WORK][data-run-block]"))
                .isEqualTo("var(--ink)");
        assertThat(nameColour(hyroxList, "details.plan-create-exercise-card[data-block-kind=WORK]"))
                .isEqualTo("var(--block-tone)");
        assertThat(nameColour("div.plan-create-exercise-list.is-glance",
                "details.plan-create-exercise-card[data-block-kind=WORK][data-run-block]"))
                .as("in una scheda di corsa ogni blocco corre, e resta nel colore del tipo").isEqualTo("var(--block-tone)");
        assertThat(nameColour(hyroxList, "details.plan-create-exercise-card[data-block-kind=WARMUP][data-run-block]"))
                .as("il riscaldamento resta azzurro").isEqualTo("var(--block-tone)");
    }

    @Test
    @DisplayName("l'elenco dell'Hyrox porta has-runs, quello della corsa no")
    void theListSaysItHasRuns() {
        var hyrox = new app.myono.dto.TrainingPlanView(UUID.randomUUID(), "Stazioni", null, List.of(), 0,
                app.myono.model.SportType.HYROX, List.of(app.myono.dto.UniformBlocks.view(UUID.randomUUID(),
                        app.myono.model.TrainingPlanBlock.Kind.WORK, 1, 1000, null, null, null, null)));
        String page = AScheduleOfEverySportTest.blocksPage(new GymPages.Server(), hyrox, java.util.Map.of());
        assertThat(page).contains("plan-create-exercise-list is-glance has-runs");
        // Un elenco solo (04/12): unendo #286 su main un'apertura del contenitore era rimasta doppia, senza la sua chiusura.
        assertThat(page.split("data-plan-create-block-list", -1)).as("un elenco dei blocchi").hasSize(2);
        var run = new app.myono.dto.TrainingPlanView(UUID.randomUUID(), "Ripetute", null, List.of(), 0,
                app.myono.model.SportType.RUNNING, List.of(app.myono.dto.UniformBlocks.view(UUID.randomUUID(),
                        app.myono.model.TrainingPlanBlock.Kind.WORK, 4, 1000, null, null, 90, null)));
        assertThat(AScheduleOfEverySportTest.blocksPage(new GymPages.Server(), run, java.util.Map.of()))
                .doesNotContain("has-runs");
    }
}
