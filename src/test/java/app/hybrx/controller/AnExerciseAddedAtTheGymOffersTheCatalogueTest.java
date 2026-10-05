package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.WorkoutExerciseLogView;
import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.dto.WorkoutSetLogView;
import app.hybrx.view.TemplatePages;

/**
 * <b>In palestra, il nome di un esercizio aggiunto ha il menu a tendina del catalogo</b> (04/10,
 * `docs/lavoro/CATALOGO-ESERCIZI.md` §7.1, punto 3): l'id scelto accanto al nome, nello stesso modulo, e la scelta
 * salva una volta sola («catalog-picked»), senza aspettare l'uscita dal campo. Un esercizio della scheda non si
 * rinomina qui, e non ha né il campo né il consiglio.
 */
class AnExerciseAddedAtTheGymOffersTheCatalogueTest {

    private static final String LAT = "Wide-Grip_Lat_Pulldown";

    @Test
    @DisplayName("l'esercizio aggiunto ha il menu, l'id salvato e il consiglio; quello della scheda no")
    void theAddedExerciseOffersTheList() {
        WorkoutExerciseLogView added = new WorkoutExerciseLogView(UUID.randomUUID(), "Lat machine", null, null,
                true, null, false, List.of(new WorkoutSetLogView(UUID.randomUUID(), null, null, null, null, null,
                        null, false)), false, null, true, false, LAT);
        WorkoutExerciseLogView planned = TrackerPages.esercizio("Squat", 2);
        WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Tirata",
                java.time.Instant.parse("2026-10-04T17:00:00Z"), null, null, null, List.of(planned, added), null);

        String page = new TrackerPages().with(workout).open(workout.id()).page();
        String addedCard = TemplatePages.element(page, "id=\"session-exercise-" + added.id() + "\"");
        String plannedCard = TemplatePages.element(page, "id=\"session-exercise-" + planned.id() + "\"");

        assertThat(addedCard)
                .contains("data-catalog-field")
                .contains("hx-trigger=\"blur changed, catalog-picked\"")
                .containsPattern("<input type=\"hidden\" name=\"catalogId\" data-catalog-id value=\"" + LAT + "\">")
                .contains("class=\"explain catalog-hint\"").contains("Meglio un nome della lista");
        assertThat(plannedCard).doesNotContain("data-catalog-field").doesNotContain("catalog-hint")
                .doesNotContain("name=\"catalogId\"");
    }
}
