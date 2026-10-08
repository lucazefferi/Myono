package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.WorkoutExerciseLogView;
import app.hybrx.dto.WorkoutSessionView;

/**
 * <b>La carta chiusa dice a che punto è l'esercizio</b> (Luca, 08/10, sulla cattura della seduta «Metabolico»):
 * <i>«se comprimiamo un esercizio completato deve apparire una spunta, se completato solo parzialmente il numero delle serie
 * fatte / serie da fare in totale»</i>. Con le carte chiuse l'unica cosa che si vede è il nome, e un esercizio a due serie su tre
 * si leggeva come uno intatto. Una spunta a serie tutte fatte, «2/3» a metà, niente se non è cominciato; il controller è quello
 * vero, la pagina è resa.
 */
class AClosedCardSaysHowFarItIsTest {

    private static String summaryOf(String page, UUID exercise) {
        int card = page.indexOf("id=\"session-exercise-" + exercise + "\"");
        assertThat(card).as("la carta c'è").isGreaterThan(0);
        int from = page.indexOf("<summary", card);
        return page.substring(from, page.indexOf("</summary>", from));
    }

    @Test
    @DisplayName("tutte fatte: una spunta; a metà: «2/3»; non cominciato o tolto per oggi: niente")
    void theStateIsTickedFractionOrNothing() {
        WorkoutExerciseLogView done = TrackerPages.esercizio("Squat", List.of(TrackerPages.serie("8", "60", true),
                TrackerPages.serie("8", "60", true)));
        WorkoutExerciseLogView half = TrackerPages.esercizio("Abduzioni", List.of(TrackerPages.serie("10", "77.5", true),
                TrackerPages.serie("10", "77.5", true), TrackerPages.serie("10", "77.5", false)));
        WorkoutExerciseLogView fresh = TrackerPages.esercizio("Croci", 3);
        WorkoutExerciseLogView out = TrackerPages.toltoPerOggi("Affondi");
        WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Metabolico",
                Instant.parse("2026-10-08T09:00:00Z"), null, null, null, List.of(done, half, fresh, out), null);

        assertThat(done.doneCount()).isEqualTo(2);
        assertThat(half.doneCount()).isEqualTo(2);
        assertThat(half.setCount()).isEqualTo(3);

        String page = new TrackerPages().with(workout).open(workout.id()).page();

        assertThat(summaryOf(page, done.id())).contains("session-progress is-complete").contains("session-progress-done")
                .doesNotContain("2/2");
        String partial = summaryOf(page, half.id());
        assertThat(partial).contains("session-progress").contains(">2/3<").contains("Serie fatte: 2 su 3")
                .doesNotContain("session-progress-done");
        assertThat(summaryOf(page, fresh.id())).as("non cominciato").doesNotContain("session-progress");
        assertThat(summaryOf(page, out.id())).as("tolto per oggi").doesNotContain("session-progress");
    }
}
