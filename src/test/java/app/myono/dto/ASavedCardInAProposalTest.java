package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Davide, 28/12, on the proposal of a plan with their own gym cards: <i>«Scelte io le schede palestra e non me le mostra»</i>.
 * A saved card is read there as one Myono writes: the same exercises, sets and rests, and the variant in the name.
 */
class ASavedCardInAProposalTest {

    @Test
    @DisplayName("una scheda salvata si legge nella proposta con gli esercizi, le serie, i recuperi e la variante")
    void theSavedCardIsReadWhole() {
        PlanExerciseView squat = new PlanExerciseView(UUID.randomUUID(), "Squat", "Lento a scendere",
                List.of(new PlanSetView(UUID.randomUUID(), (short) 0, "6-8", new BigDecimal("80"), (short) 120, (short) 150)),
                "Barbell_Squat", null, false, (short) 2, null);
        PlanExerciseView push = new PlanExerciseView(UUID.randomUUID(), "Push down", null,
                List.of(new PlanSetView(UUID.randomUUID(), (short) 0, "12", null, (short) 60)), "Triceps_Pushdown", null, true,
                null, "con la corda");
        GymCard card = GymCard.of(new TrainingPlanView(UUID.randomUUID(), "Gambe forza", null, List.of(squat, push), 2));

        assertThat(card.name()).isEqualTo("Gambe forza");
        assertThat(card.exercises()).hasSize(2);
        ScannedSchedule.ScannedExercise first = card.exercises().get(0);
        assertThat(first.catalogId()).as("la foto dell'esercizio").isEqualTo("Barbell_Squat");
        assertThat(first.notes()).isEqualTo("Lento a scendere");
        assertThat(first.sets()).singleElement().satisfies(set -> {
            assertThat(set.reps()).isEqualTo("6-8");
            assertThat(set.weightKg()).isEqualByComparingTo("80");
            assertThat(set.restForInput()).isEqualTo("120/150");
        });
        assertThat(card.exercises().get(1).name()).isEqualTo(push.named()).contains("con la corda");
        assertThat(card.exercises().get(1).singleLimb()).isTrue();
        assertThat(GymCard.of(new TrainingPlanView(UUID.randomUUID(), "Vuota", null, null, 0)).exercises()).isEmpty();
    }
}
