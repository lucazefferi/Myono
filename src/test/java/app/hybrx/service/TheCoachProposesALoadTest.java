package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.util.IdGenerator;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.model.TrainingPlanSet;
import app.hybrx.repository.TrainingPlanRepository;

/**
 * Il carico proposto dal coach con «Applica» (31/10, «la proposta di cambio carico passa da Applica come le altre»): ogni
 * serie in proporzione, al mezzo chilo, e niente se l'atleta ha cambiato il carico nel frattempo.
 */
class TheCoachProposesALoadTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final TrainingPlanService service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
            mock(org.springframework.context.ApplicationEventPublisher.class),
            mock(CatalogLink.class), mock(GymCandidates.class), mock(ExerciseHistory.class),
            mock(app.hybrx.repository.MacroCycleDayRepository.class));
    private final TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Forza A");

    @Test
    @DisplayName("una piramide 60-65-70 portata a 75 resta una piramide, al mezzo chilo")
    void aPyramidStaysAPyramid() {
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        TrainingPlanSet first = bench.addSet(UUID.randomUUID(), "8", new BigDecimal("60"), (short) 90);
        TrainingPlanSet second = bench.addSet(UUID.randomUUID(), "6", new BigDecimal("65"), (short) 120);
        TrainingPlanSet third = bench.addSet(UUID.randomUUID(), "4", new BigDecimal("70"), (short) 150);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));

        assertThat(service.scaleLoad(ATHLETE, plan.getId(), bench.getId(), new BigDecimal("70"), new BigDecimal("75")))
                .isTrue();
        assertThat(List.of(first, second, third)).extracting(TrainingPlanSet::getWeightKg)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("64.5"), new BigDecimal("69.5"), new BigDecimal("75"));
        assertThat(third.getReps()).as("le ripetizioni e i recuperi restano").isEqualTo("4");
        assertThat(third.getRestSeconds()).isEqualTo((short) 150);
    }

    @Test
    @DisplayName("se l'atleta ha cambiato il carico dopo la proposta, vince il suo: niente cambia")
    void theAthletesChangeWins() {
        TrainingPlanExercise squat = plan.addExercise(UUID.randomUUID(), "Squat", null);
        TrainingPlanSet only = squat.addSet(UUID.randomUUID(), "5", new BigDecimal("100"), (short) 180);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));

        assertThat(service.scaleLoad(ATHLETE, plan.getId(), squat.getId(), new BigDecimal("95"), new BigDecimal("100")))
                .isFalse();
        assertThat(only.getWeightKg()).isEqualByComparingTo("100");
    }
}
