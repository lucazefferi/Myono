package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.MuscleMap;
import app.myono.model.Limb;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;

/**
 * «Muscoli al lavoro» (10/12, Davide): the tonnage of a workout shared among the muscles of its exercises, the main ones full
 * and the helping ones half, the body weight where there is no load, twice with «Gamba singola».
 */
class MuscleWorkTest {

    private static CatalogExercise exercise(String id, CatalogExercise.Dose dose, List<Muscle> main, List<Muscle> helping) {
        CatalogExercise row = CatalogRows.row(id, id, id, List.of(), List.of(), false);
        return new CatalogExercise(row.id(), row.source(), row.nameIt(), row.nameEn(), row.aliases(), row.searchWords(),
                row.pattern(), row.equipment(), row.level(), row.role(), row.technique(), row.unilateral(), row.load(),
                row.minPlace(), row.serves(), dose, row.cueIt(), row.cueEn(), main, helping, row.retired(),
                row.illustration(), Limb.LEGS);
    }

    private static final CatalogExercise SQUAT = exercise("squat", CatalogExercise.Dose.REPS,
            List.of(Muscle.QUADRICEPS), List.of(Muscle.GLUTES));
    private static final CatalogExercise CRUNCH = exercise("crunch", CatalogExercise.Dose.REPS,
            List.of(Muscle.ABDOMINALS), List.of());
    private static final CatalogExercise PLANK = exercise("plank", CatalogExercise.Dose.SECONDS,
            List.of(Muscle.ABDOMINALS), List.of());

    private final WorkoutSession session = new WorkoutSession(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Gambe");

    private WorkoutExerciseLog done(String name, String reps, String kg) {
        WorkoutExerciseLog exercise = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), name);
        exercise.addSet(UUID.randomUUID(), reps, kg == null ? null : new BigDecimal(kg), (short) 90).toggle();
        return exercise;
    }

    private static Optional<MuscleMap> map(List<WorkoutExerciseLog> exercises, Map<String, CatalogExercise> known,
            String bodyKg) {
        return MuscleWork.of(exercises, e -> Optional.ofNullable(known.get(e.getExerciseName())),
                bodyKg == null ? null : new BigDecimal(bodyKg), false);
    }

    @Test
    @DisplayName("i principali pieni, gli aiutanti metà, e le quote fanno il tutto")
    void mainFullHelpingHalf() {
        MuscleMap map = map(List.of(done("Squat", "10", "60")), Map.of("Squat", SQUAT), null).orElseThrow();

        assertThat(map.totalKg()).isEqualTo(600);
        assertThat(map.groups()).extracting(MuscleMap.Group::muscle).containsExactly(Muscle.QUADRICEPS, Muscle.GLUTES);
        assertThat(map.groups()).extracting(MuscleMap.Group::kg).containsExactly(400L, 200L);
        assertThat(map.groups()).extracting(MuscleMap.Group::percent).containsExactly(67, 33);
        assertThat(map.groups().get(0).colour()).as("il più lavorato è rosso").isEqualTo("#f01e32");
    }

    @Test
    @DisplayName("senza carico conta il peso corporeo; senza peso nel profilo non conta")
    void bodyWeightWhereThereIsNoLoad() {
        List<WorkoutExerciseLog> crunch = List.of(done("Crunch", "20", null));

        assertThat(map(crunch, Map.of("Crunch", CRUNCH), "75").orElseThrow().totalKg()).isEqualTo(1500);
        assertThat(map(crunch, Map.of("Crunch", CRUNCH), null)).isEmpty();
    }

    @Test
    @DisplayName("con Gamba singola il lavoro conta due volte")
    void singleLimbCountsTwice() {
        WorkoutExerciseLog lunge = done("Squat", "10", "16");
        lunge.singleLimb(true);

        assertThat(map(List.of(lunge), Map.of("Squat", SQUAT), null).orElseThrow().totalKg()).isEqualTo(320);
    }

    @Test
    @DisplayName("un esercizio sconosciuto, a tempo o non fatto non porta niente")
    void whatCannotBePlacedLiftsNothing() {
        WorkoutExerciseLog notDone = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Squat");
        notDone.addSet(UUID.randomUUID(), "10", new BigDecimal("100"), (short) 90);

        assertThat(map(List.of(done("Qualcosa", "10", "50"), done("Plank", "60", null), notDone),
                Map.of("Plank", PLANK, "Squat", SQUAT), "75")).isEmpty();
    }

    @Test
    @DisplayName("un esercizio scritto a mano lavora sul gruppo scelto dall'atleta, o su quelli letti dal modello")
    void aHandWrittenExerciseLiftsOnItsGroup() {
        WorkoutExerciseLog mine = done("Spinte strane", "10", "40");
        mine.muscle("CHEST");

        MuscleMap map = MuscleWork.of(List.of(mine), e -> Optional.empty(),
                e -> MuscleWork.groupNamed(e.getMuscle()).map(m -> Map.of(m, 1.0)).orElse(Map.of()), null, false)
                .orElseThrow();

        assertThat(map.groups()).extracting(MuscleMap.Group::muscle).containsExactly(Muscle.CHEST);
        assertThat(map.totalKg()).isEqualTo(400);
        assertThat(MuscleWork.groupNamed("NON_UN_MUSCOLO")).isEmpty();
        assertThat(MuscleWork.mainOf(java.util.EnumSet.of(app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.QUADS)))
                .contains(Muscle.QUADRICEPS);
        assertThat(MuscleWork.mainOf(java.util.EnumSet.of(app.myono.model.BodyArea.SHOULDER, app.myono.model.BodyArea.CHEST,
                app.myono.model.BodyArea.TRICEPS))).contains(Muscle.CHEST);
        assertThat(MuscleWork.mainOf(java.util.EnumSet.of(app.myono.model.BodyArea.ELBOW))).isEmpty();
    }

    @Test
    @DisplayName("la scala va dal blu al rosso passando per giallo e arancione")
    void theScale() {
        assertThat(MuscleMap.colour(0, 10)).isEqualTo("#3d7bff");
        assertThat(MuscleMap.colour(10, 10)).isEqualTo("#f01e32");
        assertThat(MuscleMap.colour(3.5, 10)).isEqualTo("#ffc828");
    }
}
