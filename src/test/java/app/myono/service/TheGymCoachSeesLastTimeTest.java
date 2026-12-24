package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.LoadPoint;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSetLog;

/**
 * Il coach della palestra vede la volta prima dello stesso esercizio, e la differenza la fa Java.
 *
 * <p>Fino al 03/10 commentava una seduta con le serie fatte e le note, senza l'ultima esecuzione: non
 * poteva dire «sei salito di 2,5 kg rispetto a lunedì». E' lo strato 3 del contesto - le ultime
 * esecuzioni per esercizio - che il piano del 03/10 (lotto C1) mette qui; il modello riceve chili,
 * mai una divisione da fare.
 */
class TheGymCoachSeesLastTimeTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final UUID PLAN_EXERCISE = UUID.randomUUID();

    @Test
    @DisplayName("con la volta prima il contesto dice il giorno, il carico di allora, quello di oggi e la differenza")
    void lastTimeIsWrittenWithTheDifference() {
        WorkoutExerciseLog squat = exercise("Squat", set(true, "8", "62.5"), set(true, "8", "60"), set(false, null, null));
        LoadPoint lastTime = new LoadPoint(PLAN_EXERCISE, Instant.parse("2026-09-28T17:30:00Z"), new BigDecimal("60.0"));

        String context = new GymCoachPrompt().exerciseContext(squat, lastTime, ROME);

        assertThat(context)
                .contains("LAST TIME on this exercise (28/09): heaviest 60 kg")
                .contains("today's heaviest 62.5 kg (+2.5 kg)")
                .doesNotContain("FIRST TIME");
    }

    /**
     * 23/12, Luca: a variant («braccio singolo») halves the load. Without the line the coach read 20 kg against the 40 of
     * the schedule and called it a step back.
     */
    @Test
    @DisplayName("una variante è detta al coach: il carico lontano dalla scheda è la variante, non un passo indietro")
    void aVariantIsSaid() {
        WorkoutExerciseLog pushdown = exercise("Push down al cavo", set(true, "10", "20"));
        assertThat(new GymCoachPrompt().exerciseContext(pushdown, null, ROME)).doesNotContain("VARIANT");

        when(pushdown.getVariant()).thenReturn("braccio singolo");

        assertThat(new GymCoachPrompt().exerciseContext(pushdown, null, ROME))
                .contains("DONE AS A VARIANT the athlete named «braccio singolo»").contains("not a regression");
    }

    @Test
    @DisplayName("senza una volta prima lo dice, invece di confrontare con niente")
    void firstTimeSaysSo() {
        WorkoutExerciseLog squat = exercise("Squat", set(true, "8", "60"));

        String context = new GymCoachPrompt().exerciseContext(squat, null, ROME);

        assertThat(context).contains("FIRST TIME on this exercise in this schedule");
    }

    @Test
    @DisplayName("un esercizio fuori scheda non ha una volta prima, e non la cerca")
    void anExerciseOffThePlanHasNoLastTime() {
        WorkoutExerciseLog added = exercise("Curl", set(true, "12", "10"));
        when(added.getPlanExerciseId()).thenReturn(null);

        String context = new GymCoachPrompt().exerciseContext(added, null, ROME);

        assertThat(context).doesNotContain("FIRST TIME").doesNotContain("LAST TIME");
    }

    private static WorkoutExerciseLog exercise(String name, WorkoutSetLog... sets) {
        WorkoutExerciseLog exercise = mock(WorkoutExerciseLog.class);
        when(exercise.getExerciseName()).thenReturn(name);
        when(exercise.countsForThePlan()).thenReturn(true);
        when(exercise.getPlanExerciseId()).thenReturn(PLAN_EXERCISE);
        when(exercise.getSets()).thenReturn(List.of(sets));
        return exercise;
    }

    private static WorkoutSetLog set(boolean done, String reps, String kg) {
        WorkoutSetLog set = mock(WorkoutSetLog.class);
        when(set.isCompleted()).thenReturn(done);
        when(set.getReps()).thenReturn(reps);
        when(set.getWeightKg()).thenReturn(kg == null ? null : new BigDecimal(kg));
        when(set.getPlannedReps()).thenReturn("8");
        return set;
    }
}
