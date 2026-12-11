package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.dto.WorkoutSetLogView;
import app.myono.view.TemplatePages;

/**
 * Una seduta di palestra finita mostra la scheda corta: una riga per esercizio, con le serie fatte e il totale, spenta
 * quella non fatta (11/12, Davide: <i>«Nel riepilogo di cosa hai fatto deve essere mostrata la scheda corta, con in grigio
 * spenti gli esercizi non fatti»</i>). Dal 21/10 all'11/12 erano le carte dell'esecuzione, chiuse e in sola lettura:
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
                        false, null, false, sets)),
                null);
    }

    private static WorkoutSetLogView set(boolean done) {
        return new WorkoutSetLogView(UUID.randomUUID(), "12", new BigDecimal("67.5"), (short) 90,
                "12", new BigDecimal("67.5"), (short) 90, done);
    }

    private static String row(String html) {
        return TemplatePages.element(html, "class=\"session-recap-row");
    }

    private static String card(String html) {
        return TemplatePages.element(html, "id=\"session-exercise-" + PRESS + "\"");
    }

    @Test
    @DisplayName("finita: una riga corta, chiusa, senza scatole, con il trend dentro")
    void theRowClosedWithTheTrend() {
        String html = TheNoteSitsBesideTheSetsTest.render(workout(Instant.parse("2026-09-25T16:57:00Z"),
                List.of(set(true), set(true))));

        String row = row(html);
        assertThat(row.substring(0, row.indexOf("<summary"))).doesNotContain("open=\"open\"");
        assertThat(row).contains("Distensioni - presa stretta").contains("2/2 serie")
                .contains("session-trend-entry").contains("/sessions/" + SESSION + "/exercises/" + PRESS + "/trend")
                .doesNotContain("is-skipped");
        assertThat(html).doesNotContain("class=\"session-box\"").doesNotContain("id=\"session-exercise-")
                .doesNotContain("name=\"conclude\"").doesNotContain("name=\"addSet\"");
    }

    @Test
    @DisplayName("nella riga il totale dei kg sollevati, solo delle serie spuntate")
    void theRowSaysTheTotalLifted() {
        String html = TheNoteSitsBesideTheSetsTest.render(workout(Instant.parse("2026-09-25T16:57:00Z"),
                List.of(set(true), set(true), set(false))));

        String head = row(html).substring(0, row(html).indexOf("</summary>"));
        assertThat(head).as("2 × 12 × 67,5: la terza, seminata dal piano e non spuntata, non conta")
                .contains("2/3 serie").contains("1.620 kg");
    }

    /**
     * Una serie non fatta non si legge come fatta. Le colonne del fatto sono seminate dal piano quando la seduta
     * comincia, quindi una serie che nessuno ha toccato ha «12 × 67,5»: una seduta con sei serie su trentuno sembrava
     * fatta alla lettera, e ha ingannato anche il coach (26/09). Nella riga aperta la serie non spuntata si spegne, e un
     * esercizio senza una serie fatta si spegne tutto.
     */
    @Test
    @DisplayName("finita: una serie non spuntata si spegne, e un esercizio non fatto è grigio")
    void aSetNotDoneIsDimmed() {
        String html = TheNoteSitsBesideTheSetsTest.render(workout(Instant.parse("2026-09-25T16:57:00Z"),
                List.of(set(true), set(false))));
        assertThat(row(html).split("is-skipped", -1).length - 1).as("la seconda serie").isEqualTo(1);

        String none = TheNoteSitsBesideTheSetsTest.render(workout(Instant.parse("2026-09-25T16:57:00Z"),
                List.of(set(false), set(false))));
        assertThat(none).contains("class=\"session-recap-row is-skipped\"");
    }

    @Test
    @DisplayName("in corso: le carte aperte e scrivibili, senza totale e senza righe spente")
    void aRunningWorkoutKeepsItsCards() {
        String html = TheNoteSitsBesideTheSetsTest.render(workout(null, List.of(set(true), set(false))));

        assertThat(card(html)).contains("open=\"open\"").doesNotContain("readonly")
                .doesNotContain("is-skipped").doesNotContain("1.620 kg").doesNotContain("810 kg");
    }
}
