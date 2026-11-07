package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.hybrx.dto.ResultView;
import app.hybrx.dto.ScannedSchedule.ScannedExercise;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.WorkoutExerciseLog;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.AthleteResultRepository;
import app.hybrx.repository.TestLoadAnswerRepository;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;

/**
 * Il test di forza ha la sua scheda da eseguire (06/11, Davide: «Quando programma un test di forza deve anche creare la scheda
 * eseguibile corrispondente»; e le scelte: «2 a salire + 1 da 5», «Stacco da terra», il risultato «dalla serie da 5»). Squat,
 * panca piana e stacco da terra, ognuno 1×8 leggera, 1×5 media e 1×5 al massimo pulito, 3′ di recupero; la seduta del test del
 * piano la apre; finita, il foglio del risultato arriva con chili e ripetizioni della serie più pesante di ogni alzata.
 */
class TheStrengthTestHasItsCardTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static ResourceBundleMessageSource words() {
        ResourceBundleMessageSource words = new ResourceBundleMessageSource();
        words.setBasename("messages");
        words.setDefaultEncoding("UTF-8");
        words.setFallbackToSystemLocale(false);
        return words;
    }

    @Test
    @DisplayName("la scheda: squat, panca e stacco dal catalogo, 8-5-5 con 3′ di recupero, e il nome del test")
    void theCard() {
        TrainingPlanService.CoachPlanDraft draft = StrengthTestCard.draft(words(), Locale.ITALIAN);
        assertThat(draft.name()).isEqualTo("Test di forza");
        assertThat(draft.exercises()).extracting(ScannedExercise::catalogId)
                .containsExactly("Barbell_Squat", "Barbell_Bench_Press_-_Medium_Grip", "Barbell_Deadlift");
        for (ScannedExercise exercise : draft.exercises()) {
            assertThat(exercise.sets()).extracting(set -> set.reps()).containsExactly("8", "5", "5");
            assertThat(exercise.sets()).allMatch(set -> set.restSeconds() == 180 && set.weightKg() == null);
            assertThat(StrengthTestLoads.liftOf(exercise.name())).as(exercise.name()).isNotNull();
            assertThat(exercise.notes()).contains("5");
        }
    }

    @Test
    @DisplayName("il risultato dalla seduta: la serie spuntata più pesante di ogni alzata, con le sue ripetizioni")
    void theLiftsFromTheSession() {
        WorkoutSession done = new WorkoutSession(UUID.randomUUID(), ATHLETE, UUID.randomUUID(), "Test di forza");
        WorkoutExerciseLog squat = done.addExercise(UUID.randomUUID(), null, "Squat con bilanciere");
        squat.addSet(UUID.randomUUID(), "8", new BigDecimal("50"), (short) 180).toggle();
        squat.addSet(UUID.randomUUID(), "5", new BigDecimal("70"), (short) 180).toggle();
        squat.addSet(UUID.randomUUID(), "5", new BigDecimal("85"), (short) 180).toggle();
        WorkoutExerciseLog bench = done.addExercise(UUID.randomUUID(), null, "Panca piana con bilanciere");
        bench.addSet(UUID.randomUUID(), "5", new BigDecimal("60"), (short) 180).toggle();
        bench.addSet(UUID.randomUUID(), "4", new BigDecimal("70"), (short) 180).toggle();
        bench.addSet(UUID.randomUUID(), "5", new BigDecimal("90"), (short) 180);
        done.addExercise(UUID.randomUUID(), null, "Stacco da terra").addSet(UUID.randomUUID(), "5", null, (short) 180);

        ResultView.Test lifts = StrengthTestCard.liftsOf(done);

        assertThat(lifts.squatKg()).isEqualByComparingTo("85");
        assertThat(lifts.squatReps()).isEqualTo((short) 5);
        assertThat(lifts.benchKg()).as("la serie non spuntata non conta").isEqualByComparingTo("70");
        assertThat(lifts.benchReps()).isEqualTo((short) 4);
        assertThat(lifts.deadliftKg()).as("senza chili non c'è un risultato").isNull();
        assertThat(lifts.deadliftReps()).isNull();
    }

    @Test
    @DisplayName("il calendario: la palestra del giorno di un test di forza prende la scheda; la corsa del test della corsa no")
    void theTestDayTakesTheCard() {
        LocalDate monday = LocalDate.of(2026, 11, 9);
        PlannedSession gym = new PlannedSession(ATHLETE);
        gym.describe(SportType.STRENGTH, monday, null, null, (short) 60, null, "Test · 60′");
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, monday.plusDays(2), null, new BigDecimal("8"), null, null, "Test dei 5 km");
        PlannedSession otherGym = new PlannedSession(ATHLETE);
        otherGym.describe(SportType.STRENGTH, monday.plusDays(4), null, null, (short) 60, null, "Forza");
        List<PlanTests.Test> tests = List.of(
                new PlanTests.Test(monday, SportType.STRENGTH, PlanWriter.Workout.GYM_TEST, List.of(60), "Test", 60),
                new PlanTests.Test(monday.plusDays(2), SportType.RUNNING, PlanWriter.Workout.RUN_TEST, List.of(5), "Test", 45));
        UUID card = UUID.randomUUID();

        PlanCalendar.giveTheTestItsCard(new ArrayList<>(List.of(gym, run, otherGym)), tests, card);

        assertThat(gym.getPlanId()).isEqualTo(card);
        assertThat(run.getPlanId()).isNull();
        assertThat(otherGym.getPlanId()).as("una palestra d'altro giorno resta del generatore").isNull();
    }

    @Test
    @DisplayName("la scheda del test non riceve la proposta dei carichi nuovi dal test: è lei a misurarli")
    void theTestCardIsNotRecalibrated() {
        WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
        AthleteResultRepository results = mock(AthleteResultRepository.class);
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        UUID cardId = UUID.randomUUID();
        TrainingPlan card = new TrainingPlan(cardId, ATHLETE, "Test di forza");
        card.markAsStrengthTest();
        WorkoutSession running = new WorkoutSession(UUID.randomUUID(), ATHLETE, cardId, "Test di forza");
        when(sessions.findByIdAndUserId(running.getId(), ATHLETE)).thenReturn(Optional.of(running));
        when(plans.findByIdAndUserId(cardId, ATHLETE)).thenReturn(Optional.of(card));

        StrengthTestLoads loads = new StrengthTestLoads(sessions, results, plans, mock(TestLoadAnswerRepository.class));

        assertThat(loads.forSession(ATHLETE, running.getId(), LocalDate.of(2026, 11, 6))).isEmpty();
        verify(results, never()).testsSince(any(), any());
    }

    /** Le alzate lette come le dice il coach (07/11): con la virgola dei decimali, e solo quelle lette. */
    @Test
    @org.junit.jupiter.api.DisplayName("la riga delle alzate: «Squat 82,5×5, Stacco da terra 100×5»")
    void theLiftsAreSaidInALine() {
        var lifts = new app.hybrx.dto.ResultView.Test(null, new java.math.BigDecimal("82.5"), (short) 5, null, null,
                new java.math.BigDecimal("100.0"), (short) 5);
        assertThat(StrengthTestCard.said(AStaleYesNeverReachesTheModelTest.bundle(), lifts, java.util.Locale.ITALIAN))
                .isEqualTo("Squat 82,5×5, Stacco da terra 100×5");
    }
}
