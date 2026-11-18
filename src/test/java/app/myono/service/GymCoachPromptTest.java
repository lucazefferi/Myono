package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;

/**
 * What the coach is told about a workout that was not finished.
 *
 * <p>An athlete ticked six sets out of thirty-one, pressed finish, and read "hai completato tutti i
 * set come pianificato". The count was in the prompt — one line saying {@code Sets completed: 6 /
 * 31} — and it was drowned. Underneath it were thirty-one lines each reading "planned 12 reps, 65
 * kg, actual 12 reps, 65 kg (as planned)", because the logged columns are seeded from the plan when
 * the workout starts and a set nobody touched reads back as a perfect copy of what was planned.
 *
 * <p>So the fix is not a firmer instruction, it is to stop describing work that did not happen. A
 * set that was never ticked has no "actual" worth printing.
 */
class GymCoachPromptTest {

    private final GymCoachPrompt prompt = new GymCoachPrompt();

    private static WorkoutSession sessionWithSets(int total, int completed) {
        WorkoutSession session =
                new WorkoutSession(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Metabolico");
        WorkoutExerciseLog exercise =
                session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Distensioni");
        for (int i = 0; i < total; i++) {
            var set = exercise.addSet(UUID.randomUUID(), "12", new BigDecimal("65"), (short) 90);
            if (i < completed) {
                set.toggle();
            }
        }
        return session;
    }

    @Test
    @DisplayName("a set nobody ticked is described as not done, with no figures beside it")
    void anUntickedSetHasNoActual() {
        String context = prompt.sessionContext(sessionWithSets(3, 1));

        assertThat(context).contains("NOT DONE");
        // One "actual" for the one set that happened, not three.
        assertThat(context.split("actual", -1).length - 1)
                .as("only performed sets have an actual")
                .isEqualTo(1);
        assertThat(context)
                .as("an untouched set must not read as one performed exactly to plan")
                .doesNotContain("- Set 2: planned 12 reps, 65 kg, 90s rest, actual");
    }

    @Test
    @DisplayName("an unfinished workout says so in words, not only as a ratio")
    void anUnfinishedWorkoutSaysSo() {
        String context = prompt.sessionContext(sessionWithSets(31, 6));

        assertThat(context).contains("Sets completed: 6 / 31");
        assertThat(context).contains("THIS WORKOUT WAS LEFT UNFINISHED");
        assertThat(context).contains("25 of 31 sets were never performed");
    }

    @Test
    @DisplayName("a workout that really was finished carries no such warning")
    void aFinishedWorkoutIsNotAccused() {
        String context = prompt.sessionContext(sessionWithSets(4, 4));

        assertThat(context).contains("Sets completed: 4 / 4");
        assertThat(context).doesNotContain("UNFINISHED");
        assertThat(context).doesNotContain("NOT DONE");
    }

    @Test
    @DisplayName("and the rules forbid congratulating an athlete for work they did not do")
    void theRulesSaySo() {
        assertThat(prompt.systemPrompt(app.myono.model.SupportedLanguage.ITALIAN))
                .contains("commenting on one gym workout. Reply in Italian.")
                .contains("5. A set that says \"NOT DONE\" was not performed.")
                .contains("unless every set is done, never describe unperformed sets as");
    }

    /** Davide, 18/11: «si limita a riepilogare cosa hai fatto, non ha senso, so già quante serie ho fatto». */
    @Test
    @DisplayName("the rules ask for a judgement and one thing to do, and forbid reading the sets back")
    void theCommentJudgesInsteadOfRecapping() {
        assertThat(prompt.systemPrompt(app.myono.model.SupportedLanguage.ITALIAN).replaceAll("\\s+", " "))
                .contains("WHAT THE COMMENT IS FOR")
                .contains("never list their sets, repetitions or loads back to them")
                .contains("ONE concrete thing to do");
    }
}
