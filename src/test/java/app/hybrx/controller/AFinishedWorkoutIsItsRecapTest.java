package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.WorkoutExerciseLogView;
import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.dto.WorkoutSetLogView;

/**
 * Una seduta di palestra finita si legge in «Cosa hai fatto», e nient'altro sugli esercizi.
 *
 * <p>Luca, 25/09, con il riepilogo cerchiato: <i>«per la palestra deve mostrare solo cosa hai fatto
 * come cerchiato, non deve ripetere lo stesso form che è presente durante l'esecuzione, è una
 * ripetizione di informazioni. Deve mantenere però il tasto del trend come durante
 * l'esecuzione»</i>. Sotto il riepilogo c'erano le carte degli esercizi, con le stesse serie in
 * una tabella.
 */
class AFinishedWorkoutIsItsRecapTest {

    private static final UUID SESSION = UUID.randomUUID();
    private static final UUID PRESS = UUID.randomUUID();

    private static WorkoutSessionView workout(Instant finishedAt) {
        List<WorkoutSetLogView> sets = List.of(
                new WorkoutSetLogView(UUID.randomUUID(), (short) 1, "12", new BigDecimal("67.5"), (short) 90,
                        "12", new BigDecimal("67.5"), (short) 90, true),
                new WorkoutSetLogView(UUID.randomUUID(), (short) 2, "12", new BigDecimal("67.5"), (short) 90,
                        "12", new BigDecimal("67.5"), (short) 90, true));
        return new WorkoutSessionView(SESSION, "Metabolico", Instant.parse("2026-09-25T16:55:00Z"),
                finishedAt, null, null, false,
                List.of(new WorkoutExerciseLogView(PRESS, "Distensioni - presa stretta", null,
                        "<p>Carico giusto.</p>", false, null, false, sets)),
                null);
    }

    @Test
    @DisplayName("finita: il riepilogo con il trend di ogni esercizio, e nessuna carta che ripete le serie")
    void theRecapAndNothingElse() {
        String html = TheNoteSitsBesideTheSetsTest.render(workout(Instant.parse("2026-09-25T16:57:00Z")));

        int recap = html.indexOf("session-recap");
        assertThat(recap).as("il riepilogo c'è").isPositive();
        String riepilogo = html.substring(recap, html.indexOf("</section>", recap));
        assertThat(riepilogo)
                .as("con la virgola della lingua, come il trend: un carico si scrive in un modo solo "
                        + "(EveryLoadIsWrittenOneWayTest, 26/09)")
                .contains("12 × 67,5 kg")
                .as("il tasto del trend, come durante la seduta")
                .contains("session-trend-entry")
                .contains("/sessions/" + SESSION + "/exercises/" + PRESS + "/trend")
                .as("il commento del coach già scritto resta")
                .contains("Carico giusto.");
        assertThat(html).as("nessuna carta dell'esercizio sotto")
                .doesNotContain("id=\"session-exercise-" + PRESS + "\"")
                .doesNotContain("session-grid-read");
    }

    @Test
    @DisplayName("in corso: le carte degli esercizi ci sono, con il loro trend")
    void aRunningWorkoutKeepsItsCards() {
        String html = TheNoteSitsBesideTheSetsTest.render(workout(null));

        assertThat(html).contains("id=\"session-exercise-" + PRESS + "\"")
                .contains("/sessions/" + SESSION + "/exercises/" + PRESS + "/trend")
                .doesNotContain("session-recap");
    }
}
