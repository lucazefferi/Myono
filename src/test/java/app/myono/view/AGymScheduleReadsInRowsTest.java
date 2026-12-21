package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.TrainingPlanView;

/**
 * Luca, 04/12, dopo le schede a blocchi a righe strette: <i>«E scheda palestra a righe strette»</i>. Sulla scheda di palestra
 * salvata ogni carta è una piega: chiusa è una riga - il nome, le serie, la prima («4 serie · 8 × 60 kg») - e l'elenco chiuso è
 * un riquadro solo; un tocco apre un esercizio alla volta (app.js).
 */
class AGymScheduleReadsInRowsTest {

    /**
     * Dal 04/12 (DA-FARE §120) le righe sono quelle della creazione, nella bozza: chiusa, una carta dice il nome e quante serie,
     * come mentre la si scrive; il dettaglio della prima serie, che la riga di prima diceva, si legge aprendola.
     */
    @Test
    @DisplayName("la scheda di palestra salvata è a righe strette: chiuse, col nome e le serie, nella bozza")
    void theCardsAreRows() {
        TrainingPlanView plan = GymPages.daLeggere();
        String page = GymPages.planPage(new GymPages.Server().open(plan, null));
        String draft = TemplatePages.element(page, "id=\"palestra\"").replaceAll("(?s)<template.*?</template>", "");
        String list = TemplatePages.element(draft, "data-plan-create-exercise-list");
        assertThat(list).startsWith("<div class=\"plan-create-exercise-list is-glance\"");
        assertThat(list.split("<details class=\"plan-create-exercise-card\"", -1)).as("una piega per esercizio")
                .hasSize(plan.exercises().size() + 1);
        assertThat(list).as("tutte chiuse").doesNotContainPattern("data-plan-create-exercise-row\\s+open");
        assertThat(list).contains(">Panca piana<").containsPattern(">4 (serie|× [^<]+)<").as("anche un esercizio senza serie ha la sua riga")
                .contains(">Plank<");
    }

    @Test
    @DisplayName("una scheda di un esercizio solo ha la sua carta già aperta, come in creazione")
    void aSingleCardIsOpen() {
        TrainingPlanView plan = GymPages.scheda("Solo panca", GymPages.esercizio("Panca piana", 3));
        String page = GymPages.planPage(new GymPages.Server().open(plan, null));
        assertThat(TemplatePages.element(page, "data-plan-create-exercise-list"))
                .containsPattern("data-plan-create-exercise-row\\s+open");
    }
}
