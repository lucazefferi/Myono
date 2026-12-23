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
import app.myono.dto.PlanExerciseView;
import app.myono.dto.PlanSetView;
import app.myono.model.Limb;
import app.myono.model.TrainingPlanBlock;
import app.myono.model.WorkoutBlockLog;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;

/**
 * «Muscoli al lavoro» (10/12, Davide): the work of a workout shared among the muscles of its exercises, the main ones full
 * and the helping ones half, twice with «Gamba singola». Since 16/12 (Luca) the share and the colour are the reps, not the
 * kilos; the kilos stay as the tonnage, with the body weight where there is no load.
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
        assertThat(map.groups().get(0).colour()).as("il più lavorato è rosso").isEqualTo("#e81c24");
    }

    @Test
    @DisplayName("senza carico i chili sono il peso corporeo; senza peso nel profilo le ripetizioni contano lo stesso")
    void bodyWeightWhereThereIsNoLoad() {
        List<WorkoutExerciseLog> crunch = List.of(done("Crunch", "20", null));

        assertThat(map(crunch, Map.of("Crunch", CRUNCH), "75").orElseThrow().totalKg()).isEqualTo(1500);
        MuscleMap noWeight = map(crunch, Map.of("Crunch", CRUNCH), null).orElseThrow();
        assertThat(noWeight.totalKg()).isZero();
        assertThat(noWeight.groups()).extracting(MuscleMap.Group::percent).containsExactly(100);
    }

    /**
     * 16/12, Luca: «risulta rosso solo petto perché ho fatto esercizi di forza mentre altro ho fatto esercizi bfr». Heavy
     * and few reps must not outweigh light and many: the share is the reps on the group over the reps of the workout.
     */
    @Test
    @DisplayName("le quote e il colore vanno con le ripetizioni, non con i chili")
    void repsNotKilosDecideTheShare() {
        CatalogExercise bench = exercise("panca", CatalogExercise.Dose.REPS, List.of(Muscle.CHEST), List.of());
        CatalogExercise curl = exercise("curl", CatalogExercise.Dose.REPS, List.of(Muscle.BICEPS), List.of());

        MuscleMap map = map(List.of(done("Panca", "5", "100"), done("Curl", "30", "5")),
                Map.of("Panca", bench, "Curl", curl), null).orElseThrow();

        assertThat(map.groups()).extracting(MuscleMap.Group::muscle).containsExactly(Muscle.BICEPS, Muscle.CHEST);
        assertThat(map.groups()).extracting(MuscleMap.Group::percent).containsExactly(86, 14);
        assertThat(map.groups()).extracting(MuscleMap.Group::kg).containsExactly(150L, 500L);
        assertThat(map.groups().get(0).colour()).as("il più lavorato a ripetizioni è rosso").isEqualTo("#e81c24");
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

    /** 23/12, Luca, with 11.539 kg on the page and 8.149 on the story of the same workout: «Conta il volume più alto sempre». */
    @Test
    @DisplayName("the map's total is the workout's whole volume: also the written loads of what no muscle takes")
    void theTotalIsTheWholeVolume() {
        WorkoutExerciseLog lunge = done("Squat", "10", "20");
        lunge.singleLimb(true);

        // Squat one side at a time 10 × 20 × 2, crunch at body weight 20 × 75, an unknown exercise 10 × 50, a plank with 10 kg.
        MuscleMap map = map(List.of(lunge, done("Crunch", "20", null), done("Qualcosa", "10", "50"), done("Plank", "60", "10"),
                done("Altro", "12", null)), Map.of("Squat", SQUAT, "Crunch", CRUNCH, "Plank", PLANK), "75").orElseThrow();

        assertThat(map.totalKg()).as("400 + 1500 on the muscles, 500 + 600 written and unplaced, nothing for no load")
                .isEqualTo(3000);
        assertThat(map.groups().stream().mapToLong(MuscleMap.Group::kg).sum()).as("the groups keep what they took")
                .isEqualTo(1900);
    }

    @Test
    @DisplayName("un esercizio scritto a mano lavora sul gruppo scelto dall'atleta")
    void aHandWrittenExerciseLiftsOnItsGroup() {
        WorkoutExerciseLog mine = done("Spinte strane", "10", "40");
        mine.muscle("CHEST");

        MuscleMap map = MuscleWork.of(List.of(mine), e -> Optional.empty(),
                e -> MuscleWork.groupNamed(e.getMuscle()).map(m -> Map.of(m, 1.0)).orElse(Map.of()), null, false)
                .orElseThrow();

        assertThat(map.groups()).extracting(MuscleMap.Group::muscle).containsExactly(Muscle.CHEST);
        assertThat(map.totalKg()).isEqualTo(400);
        assertThat(MuscleWork.groupNamed("NON_UN_MUSCOLO")).isEmpty();
    }

    @Test
    @DisplayName("la scala va dal verde salvia al rosso passando per giallo e arancione")
    void theScale() {
        assertThat(MuscleMap.colour(0, 10)).isEqualTo("#96b88c");
        assertThat(MuscleMap.colour(10, 10)).isEqualTo("#e81c24");
        assertThat(MuscleMap.colour(3.5, 10)).isEqualTo("#eecd53");
    }

    private WorkoutBlockLog block(Integer reps, String kg, boolean done) {
        WorkoutBlockLog block = session.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK, null, null, null, null, null,
                true);
        var rep = block.addRep(UUID.randomUUID(), new TrainingPlanBlock.SetPlan(null, null, null, null, null, null, reps,
                kg == null ? null : new BigDecimal(kg)));
        if (done) {
            rep.toggle();
        }
        return block;
    }

    /**
     * CrossFit by its blocks (13/12, Luca: «muscoli anche su CrossFit»): a ticked set of a block that names an exercise of the
     * catalogue lifts its planned reps × kg, the body weight without a load, once per round of an AMRAP; a block without reps,
     * or not ticked, lifts nothing.
     */
    @Test
    @DisplayName("un WOD lavora sui muscoli dei suoi blocchi del catalogo, giri compresi")
    void aWodLiftsByItsBlocks() {
        WorkoutBlockLog thrusters = block(10, "40", true);
        WorkoutBlockLog situps = block(20, null, true);
        situps.getReps().get(0).roundsDone(3);
        WorkoutBlockLog notDone = block(10, "100", false);
        WorkoutBlockLog forTime = block(null, null, true);
        Map<WorkoutBlockLog, CatalogExercise> known = Map.of(thrusters, SQUAT, situps, CRUNCH, notDone, SQUAT, forTime, SQUAT);

        MuscleMap map = MuscleWork.of(List.of(), e -> Optional.empty(), e -> Map.of(),
                List.of(thrusters, situps, notDone, forTime), b -> Optional.ofNullable(known.get(b)), new BigDecimal("75"),
                false).orElseThrow();

        assertThat(map.totalKg()).as("10 × 40, e 20 × 75 per tre giri").isEqualTo(400 + 4500);
        assertThat(map.groups()).extracting(MuscleMap.Group::muscle)
                .containsExactly(Muscle.ABDOMINALS, Muscle.QUADRICEPS, Muscle.GLUTES);
        assertThat(MuscleWork.of(List.of(), e -> Optional.empty(), e -> Map.of(), List.of(thrusters),
                b -> Optional.empty(), null, false)).as("un blocco senza esercizio del catalogo non porta niente").isEmpty();
    }

    /** A card's exercise with {@code sets} sets of {@code reps}, without a load, written by hand with a group or not. */
    private static PlanExerciseView planned(String name, int sets, String reps, String muscle, boolean singleLimb) {
        List<PlanSetView> rows = new java.util.ArrayList<>();
        for (short set = 0; set < sets; set++) {
            rows.add(new PlanSetView(UUID.randomUUID(), set, reps, null, (short) 90));
        }
        return new PlanExerciseView(UUID.randomUUID(), name, null, rows, null, muscle, singleLimb);
    }

    private static Optional<MuscleMap> planMap(List<PlanExerciseView> exercises, Map<String, CatalogExercise> known) {
        return MuscleWork.ofPlan(exercises, e -> Optional.ofNullable(known.get(e.name())), false);
    }

    @Test
    @DisplayName("una scheda salvata fatta tutta: ogni serie conta le sue ripetizioni previste, come un allenamento")
    void aSavedCardDoneWhole() {
        // 4 x 6 squat = 24 reps shared as 2:1 (quads 16, glutes 8), 3 x 20 crunch = 60 (abs); the plank is in seconds.
        MuscleMap map = planMap(List.of(planned("Squat", 4, "6", null, false), planned("Crunch", 3, "20", null, false),
                planned("Plank", 3, "40", null, false)), Map.of("Squat", SQUAT, "Crunch", CRUNCH, "Plank", PLANK))
                .orElseThrow();

        assertThat(map.groups()).extracting(MuscleMap.Group::muscle)
                .containsExactly(Muscle.ABDOMINALS, Muscle.QUADRICEPS, Muscle.GLUTES);
        assertThat(map.groups()).extracting(MuscleMap.Group::percent).containsExactly(71, 19, 10);
        assertThat(map.groups().get(0).colour()).as("il più lavorato è rosso").isEqualTo("#e81c24");
    }

    @Test
    @DisplayName("una scheda: un lato alla volta conta doppio, «8-10» conta 8, e un esercizio scritto a mano lavora il suo gruppo")
    void aSavedCardCountsLikeAWorkout() {
        MuscleMap map = planMap(List.of(planned("Squat bulgaro", 2, "8-10", null, true),
                planned("Il mio esercizio", 2, "16", "BICEPS", false)), Map.of("Squat bulgaro", SQUAT)).orElseThrow();

        // squat 2 x 8 x 2 sides = 32 reps shared 2:1 (quads 21.3, glutes 10.7); hand-written 2 x 16 = 32 on the biceps.
        assertThat(map.group(Muscle.BICEPS).percent()).isEqualTo(50);
        assertThat(map.group(Muscle.QUADRICEPS).percent()).isEqualTo(33);
        assertThat(map.group(Muscle.GLUTES).percent()).isEqualTo(17);
    }

    @Test
    @DisplayName("una scheda senza niente da mettere su un muscolo non ha la mappa")
    void aCardWithNothingPlacedHasNoMap() {
        assertThat(planMap(List.of(planned("Plank", 3, "40", null, false), planned("Mistero", 3, "10", null, false)),
                Map.of("Plank", PLANK))).isEmpty();
    }

    /** 22/12: the recovery figure counts sets, not reps or kilos. */
    @Test
    @DisplayName("le serie di un gruppo: una intera sul muscolo principale, mezza su chi aiuta, e solo quelle spuntate")
    void theSetsOfEachGroup() {
        WorkoutExerciseLog squat = done("Squat", "10", "60");
        squat.addSet(UUID.randomUUID(), "8", new BigDecimal("70"), (short) 90).toggle();
        squat.addSet(UUID.randomUUID(), "8", new BigDecimal("70"), (short) 90);
        done("Plank", "60", null);
        ExerciseCatalog catalog = org.mockito.Mockito.mock(ExerciseCatalog.class);
        org.mockito.Mockito.when(catalog.find(null)).thenReturn(Optional.empty());
        org.mockito.Mockito.when(catalog.recognised("Squat")).thenReturn(Optional.of(SQUAT));
        org.mockito.Mockito.when(catalog.recognised("Plank")).thenReturn(Optional.of(PLANK));

        assertThat(new MuscleWork(null, null, null, catalog).sets(session)).as("due serie fatte, la terza no, il plank a secondi no")
                .isEqualTo(Map.of(Muscle.QUADRICEPS, 2.0, Muscle.GLUTES, 1.0));
    }
}
