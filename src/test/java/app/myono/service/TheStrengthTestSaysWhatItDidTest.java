package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.AthleteResult;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.repository.AthleteResultRepository;
import app.myono.repository.TestLoadAnswerRepository;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * <b>Il test di forza scrive i carichi che mancano, e dice sempre cosa ha fatto</b> (26/11, Luca: «A ok, B ok, C ok», sulle tre
 * proposte nate dalla sua domanda: «ho fatto finora solo un test di forza, ma non mi sembra che l'abbia usato per cambiare
 * nulla»). A: un esercizio della scheda senza carico prende quello del test, mentre prima si saltava. B: la Home dice per sette
 * giorni cosa ha fatto il test, anche quando non cambia niente. C: la proposta c'è anche sulla pagina della scheda.
 */
class TheStrengthTestSaysWhatItDidTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 26);

    private final AthleteResultRepository results = mock(AthleteResultRepository.class);
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final TestLoadAnswerRepository answers = mock(TestLoadAnswerRepository.class);
    private final StrengthTestLoads loads = new StrengthTestLoads(mock(WorkoutSessionRepository.class), results, plans,
            answers);
    private final UUID resultId = UUID.randomUUID();

    /** Panca 75 kg per 5 il {@code day}: il massimale è circa 84, e per 6 ripetute con due in riserva 67,5. */
    private void aBenchTest(LocalDate day) {
        AthleteResult test = mock(AthleteResult.class);
        when(test.getId()).thenReturn(resultId);
        when(test.getSport()).thenReturn(SportType.STRENGTH);
        when(test.getBenchKg()).thenReturn(new BigDecimal("75"));
        when(test.getBenchReps()).thenReturn((short) 5);
        when(test.getHappenedOn()).thenReturn(day);
        when(results.testsSince(eq(ATHLETE), any())).thenReturn(List.of(test));
        when(answers.answeredPlans(ATHLETE, resultId)).thenReturn(Set.of());
    }

    private TrainingPlan aCard(String exercise, BigDecimal load) {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Spinta");
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), exercise, null);
        for (int i = 0; i < 4; i++) {
            bench.addSet(UUID.randomUUID(), "6", load, (short) 120);
        }
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
        when(plans.findByUserIdOrderByPositionAscUpdatedAtDesc(ATHLETE)).thenReturn(List.of(plan));
        return plan;
    }

    @Test
    @DisplayName("A e C: una scheda senza carico sulla panca riceve quello del test, dalla sua pagina, su ogni serie")
    void aCardWithoutLoadsGetsTheTests() {
        aBenchTest(TODAY.minusDays(2));
        TrainingPlan plan = aCard("Panca piana", null);

        StrengthTestLoads.Proposal proposal = loads.forPlan(ATHLETE, plan.getId(), TODAY).orElseThrow();
        assertThat(proposal.rows()).singleElement().satisfies(row -> {
            assertThat(row.before()).isNull();
            assertThat(row.after()).isEqualByComparingTo("67.5");
        });
        assertThat(loads.applyToPlan(ATHLETE, plan.getId(), TODAY)).isTrue();
        assertThat(plan.getExercises().get(0).getSets())
                .allSatisfy(set -> assertThat(set.getWeightKg()).isEqualByComparingTo("67.5"));
    }

    @Test
    @DisplayName("B: la Home dice le schede che cambiano, o che il test conferma, o che nessuna scheda ha le tre alzate")
    void theHomeSaysWhatTheTestDid() {
        aBenchTest(TODAY.minusDays(2));
        aCard("Panca piana", new BigDecimal("60"));
        StrengthTestLoads.Summary changes = loads.summary(ATHLETE, TODAY).orElseThrow();
        assertThat(changes.outcome()).isEqualTo(StrengthTestLoads.Outcome.CHANGES);
        assertThat(changes.cards()).singleElement().satisfies(card -> assertThat(card.planName()).isEqualTo("Spinta"));

        aCard("Panca piana", new BigDecimal("67.5"));
        assertThat(loads.summary(ATHLETE, TODAY).orElseThrow().outcome()).isEqualTo(StrengthTestLoads.Outcome.CONFIRMED);

        aCard("Military press", new BigDecimal("40"));
        assertThat(loads.summary(ATHLETE, TODAY).orElseThrow().outcome()).isEqualTo(StrengthTestLoads.Outcome.NO_LIFTS);
    }

    @Test
    @DisplayName("B: dopo sette giorni la carta se ne va, e dopo una risposta non dice più «conferma»")
    void theCardGoes() {
        aBenchTest(TODAY.minusDays(StrengthTestLoads.SUMMARY_DAYS + 1));
        aCard("Panca piana", new BigDecimal("60"));
        assertThat(loads.summary(ATHLETE, TODAY)).isEmpty();

        aBenchTest(TODAY.minusDays(1));
        TrainingPlan plan = aCard("Panca piana", new BigDecimal("67.5"));
        when(answers.answeredPlans(ATHLETE, resultId)).thenReturn(Set.of(plan.getId()));
        assertThat(loads.summary(ATHLETE, TODAY)).isEmpty();
    }
}
