package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.Sex;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.model.WorkoutSetLog;

/**
 * Le calorie di una seduta di palestra fatta qui vengono dal lavoro, non dall'orologio.
 *
 * <p><b>Segnalato così:</b> <i>«10 min di allenamento senza serie confermate: 50 kcal. Ma ero fermo
 * immobile, e Garmin stima 1 kcal.»</i> E poi: <i>«non eliminare serie e battito dal calcolo; il
 * battito va inserito solo se arriva da app o wearable esterno, altrimenti stimato al 45% del
 * battito massimo»</i>.
 */
class GymEnergyFromTheWorkTest {

    private final WorkoutEnergyEstimate estimate = new WorkoutEnergyEstimate();
    private static final WorkoutEnergyEstimate.Athlete LUCA =
            new WorkoutEnergyEstimate.Athlete(new BigDecimal("80"), 36, Sex.MALE, 185);

    @Test
    @DisplayName("dieci minuti senza una serie spuntata: l'1 dell'orologio, non 50")
    void noSetsNoCalories() {
        WorkoutSession session = session(0, "10", "40", (short) 90);
        assertThat(estimate.estimateGymKcal(session, 600, null, LUCA)).isEqualTo(1);
        assertThat(estimate.estimateGymKcal(session, 600, 150, LUCA))
                .as("nemmeno con un battito alto: senza serie non c'e' tempo da contare")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("contano le serie spuntate, non i minuti: stessa durata, piu' serie, piu' calorie")
    void theSetsDecide() {
        int poche = estimate.estimateGymKcal(session(5, "10", "40", (short) 90), 4980, null, LUCA);
        int tante = estimate.estimateGymKcal(session(19, "10", "40", (short) 90), 4980, null, LUCA);
        assertThat(tante).isGreaterThan(poche * 3);
        // 19 serie da 10 a 40 kg, un'ora e 23: nell'ordine delle calorie attive di un orologio, non
        // le 400 lorde della stima a minuti.
        assertThat(tante).isBetween(150, 260);
    }

    @Test
    @DisplayName("il carico conta: stesse serie, chili diversi")
    void theLoadCounts() {
        int leggera = estimate.estimateGymKcal(session(19, "10", "20", (short) 90), 4980, null, LUCA);
        int pesante = estimate.estimateGymKcal(session(19, "10", "80", (short) 90), 4980, null, LUCA);
        assertThat(pesante).isGreaterThan(leggera);
    }

    @Test
    @DisplayName("a braccio o gamba singola il lavoro è di due lati: più calorie delle stesse serie a due")
    void oneSideAtATimeIsTwiceTheWork() {
        WorkoutSession both = session(10, "10", "40", (short) 90);
        WorkoutSession oneSide = session(10, "10", "40", (short) 90);
        oneSide.getExercises().forEach(exercise -> exercise.singleLimb(true));
        assertThat(estimate.estimateGymKcal(oneSide, 4980, null, LUCA))
                .isGreaterThan(estimate.estimateGymKcal(both, 4980, null, LUCA));
    }

    @Test
    @DisplayName("il battito misurato vince sulla stima; senza, il 45% del massimo")
    void theHeartRateDecidesTheIntensity() {
        WorkoutSession session = session(19, "10", "40", (short) 90);
        int stimato = estimate.estimateGymKcal(session, 4980, null, LUCA);
        int misurato = estimate.estimateGymKcal(session, 4980, 130, LUCA);
        assertThat(misurato).as("130 bpm misurati contro gli 83 stimati").isGreaterThan(stimato);
        assertThat(estimate.estimateGymKcal(session, 4980,
                (int) Math.round(185 * 0.45), LUCA))
                .as("senza misura, il battito e' il 45% del massimo")
                .isEqualTo(stimato);
    }

    @Test
    @DisplayName("il tempo contato non supera mai la durata vera")
    void neverMoreThanTheClock() {
        WorkoutSession session = session(19, "10", "40", (short) 90);
        assertThat(estimate.estimateGymKcal(session, 300, null, LUCA))
                .isLessThan(estimate.estimateGymKcal(session, 4980, null, LUCA));
    }

    @Test
    @DisplayName("senza peso nessuna stima; senza eta' o sesso, il MET netto al posto del battito")
    void whatIsMissing() {
        WorkoutSession session = session(19, "10", "40", (short) 90);
        assertThat(estimate.estimateGymKcal(session, 4980, null,
                new WorkoutEnergyEstimate.Athlete(null, 36, Sex.MALE, 185))).isNull();
        assertThat(estimate.estimateGymKcal(session, 4980, null,
                new WorkoutEnergyEstimate.Athlete(new BigDecimal("80"), null, null, null)))
                .isPositive();
    }

    @Test
    @DisplayName("le ripetizioni che contano sono quelle del tonnellaggio: la stessa regola")
    void theRepsRuleIsTheTonnageRule() throws IOException {
        for (String file : java.util.List.of("WorkoutSessionRepository.java", "StoryFactsRepository.java")) {
            String repository = Files.readString(Path.of("src/main/java/app/myono/repository/" + file));
            assertThat(repository).as(file)
                    .contains("l.reps ~ '" + WorkoutEnergyEstimate.COUNTED_REPS + "'")
                    // Il filtro lascia passare «8-10», quindi il valore si legge dal numero in testa:
                    // un CAST della stringa intera farebbe fallire la query su quella riga (S-074).
                    .contains("CAST(substring(l.reps from '^[0-9]{1,4}') AS integer)")
                    .doesNotContain("CAST(l.reps AS integer)");
        }
        assertThat(WorkoutEnergyEstimate.countedReps("10")).isEqualTo(10);
        assertThat(WorkoutEnergyEstimate.countedReps("8-10")).as("il più basso della forbice (S-074)").isEqualTo(8);
        assertThat(WorkoutEnergyEstimate.countedReps("max")).isNull();
    }

    /** Una seduta con {@code done} serie spuntate su un esercizio, e due non spuntate. */
    private static WorkoutSession session(int done, String reps, String kg, short rest) {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), "A");
        WorkoutExerciseLog exercise = session.addExercise(UUID.randomUUID(), UUID.randomUUID(),
                "Panca");
        for (int i = 0; i < done + 2; i++) {
            WorkoutSetLog set = exercise.addSet(UUID.randomUUID(), reps, new BigDecimal(kg), rest);
            if (i < done) {
                set.toggle();
            }
        }
        return session;
    }
}
