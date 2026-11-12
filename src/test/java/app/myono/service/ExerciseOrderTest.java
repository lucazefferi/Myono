package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;

/**
 * The order of a schedule is part of the schedule.
 *
 * <p>"Se aggiungo un esercizio nuovo ora va automaticamente in fondo, e esercizi che erano alla fine vengono fagocitati
 * a metà scheda: la progressione nelle schede è importante." Appending is right - the bottom is where somebody is
 * writing - and what is needed is the way to carry it to where it belongs. Since 05/10 the schedule is edited where it
 * is read, and a card full of fields does not drag under a thumb that is also scrolling: the order changes in
 * «Riordina», a view of short rows with the grip (Luca, 05/10: «deve avere il solito simbolo per trascinare»), which
 * sends the whole order at the drop; without a script the arrows move one place at a time, like the library's
 * ({@code movePlan}). The page is {@code ThePlanIsEditedWhereItIsReadTest}.
 */
class ExerciseOrderTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    @Test
    @DisplayName("un esercizio sale o scende di un posto; ai bordi e con l'id di un altro non succede niente")
    void anExerciseMovesOnePlace() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Spinta");
        TrainingPlanExercise squat = plan.addExercise(UUID.randomUUID(), "Squat", null);
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca", null);
        TrainingPlanExercise row = plan.addExercise(UUID.randomUUID(), "Rematore", null);
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
        TrainingPlanService service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
                mock(ApplicationEventPublisher.class), CatalogLinks.NO_CATALOG, CatalogLinks.NO_SWAPS, CatalogLinks.NO_HISTORY,
                org.mockito.Mockito.mock(app.myono.repository.MacroCycleDayRepository.class));

        service.moveExercise(ATHLETE, plan.getId(), bench.getId(), true);
        assertThat(plan.getExercises()).containsExactly(bench, squat, row);
        assertThat(plan.getExercises()).extracting(TrainingPlanExercise::getPosition)
                .containsExactly((short) 1, (short) 2, (short) 3);

        service.moveExercise(ATHLETE, plan.getId(), bench.getId(), true);
        service.moveExercise(ATHLETE, plan.getId(), row.getId(), false);
        assertThat(plan.getExercises()).as("ai bordi non si muove").containsExactly(bench, squat, row);

        service.moveExercise(ATHLETE, plan.getId(), UUID.randomUUID(), false);
        service.moveExercise(UUID.randomUUID(), plan.getId(), squat.getId(), false);
        assertThat(plan.getExercises()).as("un id che non e' della scheda, una scheda di un altro")
                .containsExactly(bench, squat, row);
    }

    @Test
    @DisplayName("l'ordine trascinato arriva intero; un id estraneo non conta, una voce non nominata resta in fondo")
    void aDraggedOrderArrivesWhole() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Spinta");
        TrainingPlanExercise squat = plan.addExercise(UUID.randomUUID(), "Squat", null);
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca", null);
        TrainingPlanExercise row = plan.addExercise(UUID.randomUUID(), "Rematore", null);
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
        TrainingPlanService service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
                mock(ApplicationEventPublisher.class), CatalogLinks.NO_CATALOG, CatalogLinks.NO_SWAPS, CatalogLinks.NO_HISTORY,
                org.mockito.Mockito.mock(app.myono.repository.MacroCycleDayRepository.class));

        service.orderExercises(ATHLETE, plan.getId(), java.util.List.of(row.getId(), squat.getId(), bench.getId()));
        assertThat(plan.getExercises()).containsExactly(row, squat, bench);
        assertThat(plan.getExercises()).extracting(TrainingPlanExercise::getPosition)
                .containsExactly((short) 1, (short) 2, (short) 3);

        service.orderExercises(ATHLETE, plan.getId(), java.util.List.of(UUID.randomUUID(), bench.getId()));
        assertThat(plan.getExercises()).as("l'estraneo non conta, e chi non e' nominato resta dopo, nel suo ordine")
                .containsExactly(bench, row, squat);

        service.orderExercises(UUID.randomUUID(), plan.getId(), java.util.List.of(squat.getId()));
        assertThat(plan.getExercises()).as("la scheda di un altro non si trova").containsExactly(bench, row, squat);
    }
}
