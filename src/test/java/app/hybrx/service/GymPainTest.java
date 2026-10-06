package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.event.UnreadExercisesSeen;
import app.hybrx.model.BodyArea;
import app.hybrx.model.CatalogLinkedBy;
import app.hybrx.model.ExerciseLoad;
import app.hybrx.model.TrainingPlan;
import app.hybrx.repository.TrainingPlanExerciseRepository;

/**
 * Quale scheda carica una zona che fa male (lotto 2, 06/10): vero, falso, o non si sa. Uno sconosciuto non è leggero,
 * e chi lo trova lo fa leggere.
 */
class GymPainTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final TrainingPlanExerciseRepository exercises = mock(TrainingPlanExerciseRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final GymPain gymPain = new GymPain(exercises, new ExerciseCatalog(new ObjectMapper()), events);

    private final TrainingPlan legs = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Gambe");
    private final TrainingPlan chest = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Petto");
    private final TrainingPlan mystery = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Misteri");
    private final TrainingPlan empty = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Vuota");

    private Map<UUID, Boolean> verdict(BodyArea area) {
        when(exercises.inPlans(eq(ATHLETE), anyCollection())).thenReturn(java.util.stream.Stream
                .of(legs, chest, mystery).flatMap(plan -> plan.getExercises().stream()).toList());
        return gymPain.plansLoading(ATHLETE, List.of(legs.getId(), chest.getId(), mystery.getId(), empty.getId()),
                area);
    }

    @Test
    @DisplayName("il ginocchio: lo squat sì, la panca no, un nome mai letto non si sa, una scheda vuota no")
    void eachPlanSaysWhetherItLoadsTheKnee() {
        legs.addExercise(UUID.randomUUID(), "Squat", null).linkToCatalog("Barbell_Squat", CatalogLinkedBy.CHOICE);
        chest.addExercise(UUID.randomUUID(), "Panca", null)
                .linkToCatalog("Barbell_Bench_Press_-_Medium_Grip", CatalogLinkedBy.CHOICE);
        chest.addExercise(UUID.randomUUID(), "Plank", null).linkToCatalog("Plank", CatalogLinkedBy.CHOICE);
        mystery.addExercise(UUID.randomUUID(), "Il giro della morte", null);

        Map<UUID, Boolean> knee = verdict(BodyArea.KNEE);

        assertThat(knee.get(legs.getId())).isTrue();
        assertThat(knee.get(chest.getId())).isFalse();
        assertThat(knee.get(mystery.getId())).as("non si sa: assente, come in HeavyLegs").isNull();
        assertThat(knee.get(empty.getId())).isFalse();
        verify(events).publishEvent(any(UnreadExercisesSeen.class));
    }

    @Test
    @DisplayName("un nome letto «gambe pesanti» carica il ginocchio; letto «busto» non si sa, e non si rilegge")
    void aCoarseReadingCountsOnlyWhenItIsSure() {
        var press = legs.addExercise(UUID.randomUUID(), "Pressa a modo mio", null);
        press.read("Pressa a modo mio", ExerciseLoad.HEAVY_LEGS, null);
        var curl = chest.addExercise(UUID.randomUUID(), "Curl strano", null);
        curl.read("Curl strano", ExerciseLoad.UPPER, null);

        Map<UUID, Boolean> knee = verdict(BodyArea.KNEE);

        assertThat(knee.get(legs.getId())).isTrue();
        assertThat(knee.get(chest.getId())).as("non si sa").isNull();
        verify(events, never()).publishEvent(any());
    }
}
