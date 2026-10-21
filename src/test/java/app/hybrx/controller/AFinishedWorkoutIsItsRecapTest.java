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
import app.hybrx.view.TemplatePages;

/**
 * Una seduta di palestra finita mostra gli esercizi come in esecuzione, chiusi e in sola lettura.
 *
 * <p>Luca, 21/10, con la cattura di «Un attimo…» sotto «Termina allenamento»: <i>«deve passare immediatamente a una
 * schermata di riepilogo della scheda fatta, con tutti gli esercizi come in esecuzione ma chiusi di default, inoltre
 * deve esserci l'opzione trend dei carichi […] Ogni esercizio deve mostrare nella card il totale dei kg
 * sollevati»</i>. Sostituisce la richiesta del 25/09 (<i>«non deve ripetere lo stesso form che è presente durante
 * l'esecuzione»</i>), che aveva fatto il riepilogo a righe «Cosa hai fatto».
 */
class AFinishedWorkoutIsItsRecapTest {

    private static final UUID SESSION = UUID.randomUUID();
    private static final UUID PRESS = UUID.randomUUID();

    private static WorkoutSessionView workout(Instant finishedAt, List<WorkoutSetLogView> sets) {
        return new WorkoutSessionView(SESSION, "Metabolico", Instant.parse("2026-09-25T16:55:00Z"),
                finishedAt, null, null,
                List.of(new WorkoutExerciseLogView(PRESS, "Distensioni - presa stretta", null,
                        "<p>Carico giusto.</p>", false, null, false, sets)),
                null);
    }

    private static WorkoutSetLogView set(boolean done) {
        return new WorkoutSetLogView(UUID.randomUUID(), "12", new BigDecimal("67.5"), (short) 90,
                "12", new BigDecimal("67.5"), (short) 90, done);
    }

    private static String card(String html) {
        return TemplatePages.element(html, "id=\"session-exercise-" + PRESS + "\"");
    }

    @Test
    @DisplayName("finita: la carta dell'esercizio, chiusa, in sola lettura, con il trend e il commento del coach")
    void theCardClosedAndReadOnly() {
        String html = TheNoteSitsBesideTheSetsTest.render(workout(Instant.parse("2026-09-25T16:57:00Z"),
                List.of(set(true), set(true))));

        String card = card(html);
        assertThat(card.substring(0, card.indexOf("<summary"))).doesNotContain("open=\"open\"");
        assertThat(card).contains("session-trend-entry")
                .contains("/sessions/" + SESSION + "/exercises/" + PRESS + "/trend")
                .contains("Carico giusto.")
                .doesNotContain("name=\"conclude\"").doesNotContain("name=\"addSet\"")
                .doesNotContain("Concluso");
        assertThat(card.split("class=\"session-box\"", -1)).hasSize(7);
        assertThat(card.split("readonly=\"readonly\"", -1)).as("ogni scatola").hasSize(7);
        assertThat(html).doesNotContain("session-recap");
    }

    @Test
    @DisplayName("nella testata il totale dei kg sollevati, solo delle serie spuntate")
    void theCardSaysTheTotalLifted() {
        String html = TheNoteSitsBesideTheSetsTest.render(workout(Instant.parse("2026-09-25T16:57:00Z"),
                List.of(set(true), set(true), set(false))));

        String head = card(html).substring(0, card(html).indexOf("</summary>"));
        assertThat(head).as("2 × 12 × 67,5: la terza, seminata dal piano e non spuntata, non conta")
                .contains("1.620 kg");
    }

    /**
     * Una serie non fatta non si legge come fatta. Le colonne del fatto sono seminate dal piano quando la seduta
     * comincia, quindi una serie che nessuno ha toccato ha «12 × 67,5» nelle scatole: una seduta con sei serie su
     * trentuno sembrava fatta alla lettera, e ha ingannato anche il coach (26/09). In sola lettura la riga non
     * spuntata si spegne, e la spunta resta spenta.
     */
    @Test
    @DisplayName("finita: una serie non spuntata si spegne, anche con i numeri seminati dal piano")
    void aSetNotDoneIsDimmed() {
        String html = TheNoteSitsBesideTheSetsTest.render(workout(Instant.parse("2026-09-25T16:57:00Z"),
                List.of(set(true), set(false))));

        assertThat(card(html).split("is-skipped", -1).length - 1).as("il numero e le tre scatole della seconda")
                .isEqualTo(4);
    }

    @Test
    @DisplayName("in corso: le carte aperte e scrivibili, senza totale e senza righe spente")
    void aRunningWorkoutKeepsItsCards() {
        String html = TheNoteSitsBesideTheSetsTest.render(workout(null, List.of(set(true), set(false))));

        assertThat(card(html)).contains("open=\"open\"").doesNotContain("readonly")
                .doesNotContain("is-skipped").doesNotContain("1.620 kg").doesNotContain("810 kg");
    }
}
