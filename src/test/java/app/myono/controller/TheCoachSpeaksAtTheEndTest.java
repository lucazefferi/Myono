package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.PostMapping;

import app.myono.dto.WorkoutBlockLogView;
import app.myono.dto.WorkoutBlockRepView;
import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;
import app.myono.view.TemplatePages;

/**
 * Sotto gli esercizi della scheda in esecuzione non c'è più «Chiedi al coach» (Luca, 02/11, con la cattura della seduta
 * in corso: <i>«Elimina chiedi al coach sotto ogni esercizio, lascia solo commento alla fine»</i>).
 *
 * <p>Il coach parla della seduta intera nel riepilogo dopo «Termina» ({@code TheCoachAtTheEndIsSaidOnceTest}), e la
 * riga «Chiedi al coach» in fondo alla pagina apriva la chat su questo allenamento: dal 02/12 non c'è più nemmeno quella
 * (DA-FARE §118 C, Luca: «elimina tutti i messaggi per chiedere valutazione di un singolo esercizio dall'esecuzione
 * schede»). Sotto ogni carta - un
 * esercizio della palestra o un blocco di una seduta a blocchi - non c'è più un bottone, e il controller non ha più la
 * strada che lo pagava.
 */
class TheCoachSpeaksAtTheEndTest {

    @Test
    @DisplayName("la palestra in corso: nessuna carta ha «Chiedi al coach», e nemmeno il fondo della pagina")
    void noCoachUnderAnExercise() {
        WorkoutSessionView open = TrackerPages.inCorso();
        String page = new TrackerPages().with(open).open(open.id()).page();

        for (WorkoutExerciseLogView exercise : open.exercises()) {
            String card = TemplatePages.element(page, "id=\"session-exercise-" + exercise.id() + "\"");
            assertThat(card).as("la carta di %s c'è", exercise.exerciseName()).isNotEmpty();
            assertThat(card).as("sotto %s", exercise.exerciseName())
                    .doesNotContain("/feedback\"").doesNotContain("Chiedi al coach");
        }
        assertThat(page).as("nessuna riga in fondo che chiede al coach")
                .doesNotContain("session-ask").doesNotContain("action=\"/chat/ask\"").doesNotContain("Chiedi al coach");
    }

    @Test
    @DisplayName("una seduta a blocchi in corso: nessun blocco ha «Chiedi al coach»")
    void noCoachUnderABlock() {
        WorkoutBlockLogView block = new WorkoutBlockLogView(UUID.randomUUID(), 1, Kind.WORK, 1000, null, "4:30/km", 90,
                null, null, false, SportType.RUNNING, List.of(
                        new WorkoutBlockRepView(UUID.randomUUID(), 1, 267, null, 90, true, false),
                        new WorkoutBlockRepView(UUID.randomUUID(), 2, null, null, null, false, false)));
        WorkoutSessionView open = new WorkoutSessionView(UUID.randomUUID(), "Ripetute 6×1000",
                Instant.now().minusSeconds(1200), null, null, null, List.of(), null, SportType.RUNNING, List.of(block));
        String page = new TrackerPages().with(open).open(open.id()).page();

        String card = TemplatePages.element(page, "id=\"session-block-" + block.id() + "\"");
        assertThat(card).isNotEmpty();
        assertThat(card).doesNotContain("/feedback\"").doesNotContain("Chiedi al coach");
    }

    @Test
    @DisplayName("il controller non ha più una strada …/feedback sotto una carta")
    void noFeedbackRoute() {
        List<String> routes = Arrays.stream(WorkoutSessionController.class.getDeclaredMethods())
                .map(method -> method.getAnnotation(PostMapping.class)).filter(java.util.Objects::nonNull)
                .flatMap(mapping -> Arrays.stream(mapping.value())).toList();
        assertThat(routes).as("le strade del tracker si leggono davvero").isNotEmpty();
        assertThat(routes).noneMatch(route -> route.endsWith("/feedback"));
        assertThat(Arrays.stream(WorkoutSessionController.class.getDeclaredMethods()).map(Method::getName))
                .doesNotContain("requestFeedback", "requestBlockFeedback");
    }
}
