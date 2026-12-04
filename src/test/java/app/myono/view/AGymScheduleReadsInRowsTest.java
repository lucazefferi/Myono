package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.TrainingPlanView;

/**
 * Luca, 04/12, dopo le schede a blocchi a righe strette: <i>«E scheda palestra a righe strette»</i>. Sulla scheda di palestra
 * salvata ogni carta è una piega: chiusa è una riga - il nome, le serie, la prima («4 serie · 8 × 60 kg») - e l'elenco chiuso è
 * un riquadro solo; un tocco apre un esercizio alla volta (app.js). Una carta che torna da un suo comando torna aperta, o si
 * chiuderebbe sotto al dito.
 */
class AGymScheduleReadsInRowsTest {

    @Test
    @DisplayName("la scheda di palestra salvata è a righe strette: chiuse, col nome e la prima serie")
    void theCardsAreRows() {
        TrainingPlanView plan = GymPages.daLeggere();
        String page = GymPages.planPage(new GymPages.Server().open(plan, null));
        String list = TemplatePages.element(page, "class=\"plan-read-list");
        assertThat(list).startsWith("<ol class=\"plan-read-list is-glance\"");
        assertThat(list.split("<details class=\"plan-read-fold\" data-plan-read-fold", -1)).as("una piega per esercizio")
                .hasSize(4);
        assertThat(list).as("tutte chiuse").doesNotContainPattern("data-plan-read-fold\\s+open")
                .doesNotContain("is-open");
        String row = TemplatePages.element(list, "class=\"plan-create-exercise-summary has-thumb plan-read-summary\"");
        assertThat(row).contains(">Panca piana<").contains("4 serie · 8 × 60 kg");
        assertThat(list).as("anche un esercizio senza serie ha la sua riga").contains(">Plank<");
    }

    @Test
    @DisplayName("una carta che torna da un suo comando torna aperta")
    void aCommandedCardComesBackOpen() {
        TrainingPlanView plan = GymPages.daLeggere();
        Map<String, Object> model = new GymPages.Server().open(plan, null);
        model.put("cardOpen", true);
        String page = GymPages.planPage(model);
        assertThat(TemplatePages.element(page, "class=\"plan-read-list")).containsPattern("data-plan-read-fold\\s+open")
                .contains("card plan-read-item is-open");
    }
}
