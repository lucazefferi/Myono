package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;

/**
 * <b>«Imposta una variante» on the card of the exercise</b> (23/12, Luca: «Un comando "imposta una variante" che apre box
 * di testo, affianco un ? che apre fumetto che spiega a cosa serve», «rimane associata immagine di quell'esercizio ma
 * acquisisce il nome della variante inserito»). The command, its box bound like the column, the «?», the chips of the
 * variants already used, and the name of the variant under the name of the exercise.
 */
class AVariantIsSetOnTheCardTest {

    private static WorkoutExerciseLogView inVariant(WorkoutExerciseLogView open, String variant) {
        return new WorkoutExerciseLogView(open.id(), open.exerciseName(), open.note(), open.addedDuringSession(),
                open.coachRaiseStepKg(), open.coachRaisePending(), open.sets(), open.leftOut(), open.replacedFrom(),
                open.offersToKeep(), open.keepInPlan(), open.catalogId(), open.planExerciseId(), open.painEased(),
                open.concluded(), open.singleLimb(), open.noteKept(), variant);
    }

    private static String card(String page, UUID id) {
        int start = page.indexOf("id=\"session-exercise-" + id + "\"");
        assertThat(start).as("the card is there").isPositive();
        int next = page.indexOf("id=\"session-exercise-", start + 10);
        return page.substring(start, next < 0 ? page.length() : next);
    }

    @Test
    @DisplayName("il comando apre il box con il «?»; le varianti già usate sono lì; impostata, la carta porta il suo nome")
    void theCommandTheBoxAndTheName() {
        WorkoutExerciseLogView pushdown = TrackerPages.esercizio("Push down al cavo", 3);
        WorkoutExerciseLogView oneArm = inVariant(TrackerPages.esercizio("Curl con manubri", 3), "braccio singolo");
        WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Braccia", Instant.parse("2026-12-23T17:00:00Z"),
                null, null, null, List.of(pushdown, oneArm, TrackerPages.toltoPerOggi("Affondi")), null);
        TrackerPages pages = new TrackerPages().with(workout);
        when(pages.sessions.variantsUsed(TrackerPages.ATHLETE, workout.id()))
                .thenReturn(Map.of(pushdown.id(), List.of("con sbarra", "presa inversa")));

        String page = pages.open(workout.id()).page();

        String plain = card(page, pushdown.id());
        String at = "/sessions/" + workout.id() + "/exercises/" + pushdown.id() + "/variante";
        assertThat(plain).contains("Imposta una variante").doesNotContain("session-exercise-variant");
        assertThat(plain).as("the box is bound like the column, and sends the card back alone")
                .contains("name=\"variant\"").contains("maxlength=\"40\"").contains("action=\"" + at + "\"")
                .contains("hx-post=\"" + at + "\"").contains("hx-target=\"#session-exercise-" + pushdown.id() + "\"");
        assertThat(plain).as("the «?» is a balloon like the others").contains("<details class=\"explain session-variant-why\">")
                .contains("class=\"explain-mark\"").contains("Ogni variante ha il suo storico");
        assertThat(plain).as("the variants already used, one touch each").contains(">con sbarra</button>")
                .contains(">presa inversa</button>").doesNotContain("Nessuna variante");

        String varied = card(page, oneArm.id());
        assertThat(varied).as("under the name of the exercise")
                .contains("<span class=\"session-exercise-variant\">variante braccio singolo</span>");
        assertThat(varied).contains("Variante: braccio singolo").contains("Cambia").contains("value=\"braccio singolo\"")
                .contains(">Nessuna variante</button>");
        assertThat(page.substring(page.indexOf("Affondi"))).as("left out for today: nothing to set")
                .doesNotContain("session-variant-set");
    }

    @Test
    @DisplayName("il testo va al servizio com'è scritto, per l'atleta in sessione, e torna la carta sola")
    void theTextGoesToTheService() {
        WorkoutExerciseLogView pushdown = TrackerPages.esercizio("Push down al cavo", 3);
        WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Braccia", Instant.parse("2026-12-23T17:00:00Z"),
                null, null, null, List.of(pushdown), null);
        TrackerPages pages = new TrackerPages().with(workout);

        String view = pages.controller.variant(workout.id(), pushdown.id(), "braccio singolo", "true", new ExtendedModelMap(),
                new RedirectAttributesModelMap(), new MockHttpServletResponse());

        verify(pages.sessions).variant(TrackerPages.ATHLETE, workout.id(), pushdown.id(), "braccio singolo");
        assertThat(view).as("the card alone, for HTMX").contains("workout-tracker").contains("exercise");
    }
}
