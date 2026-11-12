package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutBlockLogView;
import app.myono.dto.WorkoutBlockRepView;
import app.myono.dto.WorkoutSessionView;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;
import app.myono.model.TrainingPlanBlock.SetPlan;
import app.myono.view.TemplatePages;

/**
 * Le serie diverse di un blocco nel tracker (V157, il mock approvato «tracker serie»: «Ripetute · 4 serie», dal 19/10
 * «4 sessioni»; sotto «5 km · passo 4:25–4:40», il piano di ogni serie piccolo sopra le sue caselle, «2 km» sotto il
 * numero della serie che non e' da mille), sulla pagina resa dal controller vero.
 */
class TheSetsOfABlockReachTheTrackerTest {

    private static WorkoutBlockRepView rep(int n, Integer time, SetPlan plan) {
        return new WorkoutBlockRepView(UUID.randomUUID(), n, time, null, time == null ? null : 90, time != null, false,
                null, plan);
    }

    @Test
    @DisplayName("il titolo dice le serie, sotto il totale e il passo, e ogni riga il piano della sua serie")
    void eachRowCarriesItsSet() {
        WorkoutBlockLogView block = new WorkoutBlockLogView(UUID.randomUUID(), 2, Kind.WORK, 1000, null, "4:30", 90,
                null, null, false, SportType.RUNNING, List.of(
                        rep(1, 268, new SetPlan(1000, null, "4:30", 90)),
                        rep(2, 271, new SetPlan(1000, null, "4:30", 90)),
                        rep(3, null, new SetPlan(1000, null, "4:25", 120)),
                        rep(4, null, new SetPlan(2000, null, "4:40", null))));
        WorkoutSessionView open = new WorkoutSessionView(UUID.randomUUID(), "Serie", Instant.now().minusSeconds(900),
                null, null, null, List.of(), null, SportType.RUNNING, List.of(block));

        String card = TemplatePages.element(new TrackerPages().with(open).open(open.id()).page(),
                "id=\"session-block-" + block.id() + "\"");

        assertThat(card).contains(">Ripetute · 4 sessioni<").contains(">5 km<").contains(">4:25–4:40<")
                .as("la prima serie non ripete la sua misura; la quarta si'").contains(">2 km<")
                .as("il piano di ogni serie sopra le caselle").contains(">9:20<").contains(">4:25<").contains(">2:00<")
                .as("il timer della terza parte dal suo recupero").contains("data-rest-plan=\"120\"");
        assertThat(card).as("non «4 × 1000 m»: le serie non sono uguali").doesNotContain("4 × 1000 m");

        WorkoutBlockLogView same = new WorkoutBlockLogView(UUID.randomUUID(), 1, Kind.WORK, 1000, null, "4:30/km", 90,
                null, null, false, SportType.RUNNING, List.of(rep(1, null, new SetPlan(1000, null, "4:30/km", 90)),
                        rep(2, null, new SetPlan(1000, null, "4:30/km", null))));
        assertThat(same.uniform()).isTrue();
        assertThat(same.measure()).as("le serie uguali si dicono come prima").isEqualTo("2 × 1000 m");
        assertThat(same.rows()).extracting(WorkoutBlockLogView.Row::measure).containsOnly("");
    }
}
