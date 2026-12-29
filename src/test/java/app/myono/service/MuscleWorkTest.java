package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.ExerciseKey;
import app.myono.dto.MuscleMap;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.PlanSetView;
import app.myono.dto.SetBest;
import app.myono.model.Limb;
import app.myono.model.TrainingPlanBlock;
import app.myono.model.WorkoutBlockLog;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.repository.GymRecordRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * «Muscoli al lavoro» (10/12, Davide): the work of a workout shared among the muscles of its exercises, the main ones full
 * and the helping ones half. Since 29/12 (Davide) the share and the colour are the sets, the reps, the kilos and the size of
 * the muscle together ({@link MuscleShare}); beside them the kilos stay as the volume, twice with «Gamba singola», with the
 * body weight where there is no load.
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
    @DisplayName("senza carico i chili sono il peso corporeo; senza peso nel profilo la serie conta lo stesso")
    void bodyWeightWhereThereIsNoLoad() {
        List<WorkoutExerciseLog> crunch = List.of(done("Crunch", "20", null));

        assertThat(map(crunch, Map.of("Crunch", CRUNCH), "75").orElseThrow().totalKg()).isEqualTo(1500);
        MuscleMap noWeight = map(crunch, Map.of("Crunch", CRUNCH), null).orElseThrow();
        assertThat(noWeight.totalKg()).isZero();
        assertThat(noWeight.groups()).extracting(MuscleMap.Group::percent).containsExactly(100);
    }

    /** A row, whose helping muscles take nothing from the back. */
    private static final CatalogExercise ROW = exercise("rematore", CatalogExercise.Dose.REPS, List.of(Muscle.MIDDLE_BACK),
            List.of(Muscle.LATS, Muscle.BICEPS, Muscle.SHOULDERS));

    /** An exercise with these ticked sets, all the same. */
    private WorkoutExerciseLog done(String name, int sets, String reps, String kg) {
        WorkoutExerciseLog exercise = done(name, reps, kg);
        for (int more = 1; more < sets; more++) {
            exercise.addSet(UUID.randomUUID(), reps, kg == null ? null : new BigDecimal(kg), (short) 90).toggle();
        }
        return exercise;
    }

    private static Map<Muscle, Integer> percents(MuscleMap map) {
        return map.groups().stream().collect(java.util.stream.Collectors.toMap(MuscleMap.Group::muscle, MuscleMap.Group::percent));
    }

    /**
     * 29/12, Davide: «Perché dorso e quad sono così bassi pur avendo così tanto volume??», then «Il calcolo deve considerare numero
     * di serie, rep, volume, dimensione del muscolo». Six light sets at the cables keep the shoulders first, and three heavy
     * sets of rows come right after, not at the bottom with the crunches.
     */
    @Test
    @DisplayName("spalle ai cavi prime per le tante serie, dorso secondo per il carico e la grandezza, addominali in fondo")
    void aHeavyRowIsNotABackAtTheBottom() {
        CatalogExercise raise = exercise("alzate", CatalogExercise.Dose.REPS, List.of(Muscle.SHOULDERS), List.of());
        CatalogExercise curl = exercise("curl", CatalogExercise.Dose.REPS, List.of(Muscle.BICEPS), List.of());

        MuscleMap map = map(List.of(done("Rematore", 3, "10", "80"), done("Alzate", 6, "15", "10"), done("Crunch", 3, "15", "10"),
                done("Curl", 3, "10", "20")), Map.of("Rematore", ROW, "Alzate", raise, "Crunch", CRUNCH, "Curl", curl), null)
                .orElseThrow();

        assertThat(map.groups()).extracting(MuscleMap.Group::muscle)
                .containsExactly(Muscle.SHOULDERS, Muscle.MIDDLE_BACK, Muscle.BICEPS, Muscle.ABDOMINALS);
        assertThat(map.groups()).extracting(MuscleMap.Group::percent).containsExactly(36, 27, 24, 13);
    }

    @Test
    @DisplayName("una serie vale di più su un muscolo grande, e il dorso è una riga sola, disegnata con i dorsali")
    void theBackIsOneRowAndBigger() {
        MuscleMap map = map(List.of(done("Rematore", 3, "10", "80"), done("Crunch", 3, "15", null)),
                Map.of("Rematore", ROW, "Crunch", CRUNCH), "75").orElseThrow();

        assertThat(percents(map)).as("i crunch senza carico contano per le serie, non per i 3.375 chili del corpo")
                .isEqualTo(Map.of(Muscle.MIDDLE_BACK, 41, Muscle.ABDOMINALS, 30, Muscle.BICEPS, 15, Muscle.SHOULDERS, 15));
        assertThat(map.group(Muscle.MIDDLE_BACK).kg()).as("dorso e dorsali insieme: 1,5 su 2,5 dei 2.400").isEqualTo(1440L);
        assertThat(map.group(Muscle.LATS)).isEqualTo(map.group(Muscle.MIDDLE_BACK));
        assertThat(map.shapes("back", false)).filteredOn(shape -> shape.muscle() == Muscle.MIDDLE_BACK)
                .as("le due forme della schiena, nello stesso colore").hasSize(2)
                .allSatisfy(shape -> assertThat(shape.colour()).isEqualTo("#e81c24"));
    }

    @Test
    @DisplayName("una serie di rematore vale intera per il dorso: chi aiuta non toglie niente")
    void aSetCountsWholeOnItsMainMuscle() {
        MuscleMap map = map(List.of(done("Rematore", "10", "60"), done("Crunch", "10", "20")),
                Map.of("Rematore", ROW, "Crunch", CRUNCH), null).orElseThrow();

        assertThat(percents(map)).isEqualTo(Map.of(Muscle.MIDDLE_BACK, 43, Muscle.ABDOMINALS, 28, Muscle.BICEPS, 15,
                Muscle.SHOULDERS, 15));
        assertThat(map.groups()).as("the kg are shared: together they are the volume").extracting(MuscleMap.Group::kg)
                .containsExactlyInAnyOrder(360L, 120L, 120L, 200L);
        assertThat(map.totalKg()).isEqualTo(800);
    }

    /**
     * 16/12, Luca: «risulta rosso solo petto perché ho fatto esercizi di forza mentre altro ho fatto esercizi bfr». By the
     * kilos the light arms were a third of the workout after twice the sets of the bench; beside their sets they are half.
     */
    @Test
    @DisplayName("una panca pesante non lascia ferme le braccia allenate leggere: contano anche le serie")
    void aHeavyBenchDoesNotHideTheArms() {
        CatalogExercise bench = exercise("panca", CatalogExercise.Dose.REPS, List.of(Muscle.CHEST), List.of());
        CatalogExercise curl = exercise("curl", CatalogExercise.Dose.REPS, List.of(Muscle.BICEPS), List.of());
        WorkoutExerciseLog curls = done("Curl", "30", "5");
        curls.addSet(UUID.randomUUID(), "30", new BigDecimal("5"), (short) 60).toggle();

        MuscleMap map = map(List.of(done("Panca", "5", "100"), curls), Map.of("Panca", bench, "Curl", curl), null)
                .orElseThrow();

        assertThat(map.groups()).extracting(MuscleMap.Group::muscle).containsExactly(Muscle.CHEST, Muscle.BICEPS);
        assertThat(map.groups()).extracting(MuscleMap.Group::percent).as("una serie da 500 chili e due da 150")
                .containsExactly(51, 49);
        assertThat(map.groups()).extracting(MuscleMap.Group::kg).containsExactly(500L, 300L);
        assertThat(map.groups().get(0).colour()).as("il più lavorato è rosso").isEqualTo("#e81c24");
    }

    /**
     * 23/12, Luca: a leg extension in BFR, four sets of many reps at a very low weight, was 30% of a workout of arms. Against
     * the athlete's best in that exercise each of those sets is worth less than one; the curls, at their best, are whole.
     */
    @Test
    @DisplayName("una serie leggera contro il proprio meglio vale meno di una serie: il BFR non fa i quadricipiti i più lavorati")
    void aLightSetAgainstTheBestIsWorthLess() {
        CatalogExercise extension = exercise("leg", CatalogExercise.Dose.REPS, List.of(Muscle.QUADRICEPS), List.of());
        CatalogExercise curl = exercise("curl", CatalogExercise.Dose.REPS, List.of(Muscle.BICEPS), List.of());
        WorkoutExerciseLog legs = done("Leg extension", "25", "15");
        WorkoutExerciseLog arms = done("Curl", "10", "14");
        for (int more = 0; more < 3; more++) {
            legs.addSet(UUID.randomUUID(), "25", new BigDecimal("15"), (short) 30).toggle();
            arms.addSet(UUID.randomUUID(), "10", new BigDecimal("14"), (short) 90).toggle();
        }
        Map<String, CatalogExercise> known = Map.of("Leg extension", extension, "Curl", curl);
        // The best: 60 kg for 10, a strength of 80; a set of 25 at 15 kg is 27.5, worth .5 + .5 × 27.5 / 80 = .67.
        Map<String, Double> bests = Map.of(ExerciseKey.slot(legs.key().value(), false, true), 80.0);

        MuscleMap measured = MuscleWork.of(List.of(legs, arms), e -> Optional.ofNullable(known.get(e.getExerciseName())),
                e -> Map.of(), List.of(), b -> Optional.empty(), null, false,
                new SetBests.Measure(bests, Map.of())).orElseThrow();

        assertThat(measured.groups()).extracting(MuscleMap.Group::muscle).containsExactly(Muscle.BICEPS, Muscle.QUADRICEPS);
        assertThat(measured.groups()).extracting(MuscleMap.Group::percent).as("4 serie contro 4 × 0,67, e i chili un terzo").containsExactly(52, 48);
        assertThat(measured.group(Muscle.QUADRICEPS).kg()).as("il volume resta quello sollevato").isEqualTo(1500L);
        assertThat(percents(map(List.of(legs, arms), known, null).orElseThrow())).as("senza storico si misura su sé stesso")
                .isEqualTo(Map.of(Muscle.QUADRICEPS, 65, Muscle.BICEPS, 35));
    }

    @Test
    @DisplayName("con Gamba singola i chili contano due volte, e la serie una")
    void singleLimbLiftsTwiceAndIsOneSet() {
        WorkoutExerciseLog lunge = done("Squat", "10", "16");
        lunge.singleLimb(true);

        MuscleMap map = map(List.of(lunge, done("Crunch", "15", null)), Map.of("Squat", SQUAT, "Crunch", CRUNCH), null)
                .orElseThrow();

        assertThat(map.totalKg()).isEqualTo(320);
        assertThat(map.group(Muscle.ABDOMINALS).percent()).as("una serie di crunch e una di affondi, su muscoli più grandi").isEqualTo(33);
        assertThat(map.group(Muscle.QUADRICEPS).percent()).isEqualTo(44);
        assertThat(map.group(Muscle.GLUTES).percent()).isEqualTo(22);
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
     * catalogue counts one and lifts its planned reps × kg, the body weight without a load, once per round of an AMRAP; a
     * block without reps, or not ticked, counts and lifts nothing.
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
        assertThat(map.groups()).extracting(MuscleMap.Group::percent).as("tre giri contro una serie").containsExactly(60, 27, 13);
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
    @DisplayName("una scheda salvata fatta tutta: ogni serie prevista conta una, come un allenamento al proprio meglio")
    void aSavedCardDoneWhole() {
        // 4 sets of squat (quads 4, glutes 2), 3 sets of crunch (abs 3); the plank is in seconds.
        MuscleMap map = planMap(List.of(planned("Squat", 4, "6", null, false), planned("Crunch", 3, "20", null, false),
                planned("Plank", 3, "40", null, false)), Map.of("Squat", SQUAT, "Crunch", CRUNCH, "Plank", PLANK))
                .orElseThrow();

        assertThat(map.groups()).extracting(MuscleMap.Group::muscle)
                .containsExactly(Muscle.QUADRICEPS, Muscle.ABDOMINALS, Muscle.GLUTES);
        assertThat(map.groups()).extracting(MuscleMap.Group::percent).containsExactly(48, 27, 24);
        assertThat(map.groups().get(0).colour()).as("il più lavorato è rosso").isEqualTo("#e81c24");
    }

    @Test
    @DisplayName("una scheda: un lato alla volta è una serie, «8-10» è una serie, e un esercizio scritto a mano lavora il suo gruppo")
    void aSavedCardCountsLikeAWorkout() {
        MuscleMap map = planMap(List.of(planned("Squat bulgaro", 2, "8-10", null, true),
                planned("Il mio esercizio", 2, "30", "BICEPS", false)), Map.of("Squat bulgaro", SQUAT)).orElseThrow();

        // squat: 2 sets (quads 2, glutes 1), whatever the sides; hand-written: 2 sets on the biceps.
        assertThat(map.group(Muscle.BICEPS).percent()).isEqualTo(33);
        assertThat(map.group(Muscle.QUADRICEPS).percent()).isEqualTo(44);
        assertThat(map.group(Muscle.GLUTES).percent()).isEqualTo(22);
    }

    @Test
    @DisplayName("una scheda senza niente da mettere su un muscolo non ha la mappa")
    void aCardWithNothingPlacedHasNoMap() {
        assertThat(planMap(List.of(planned("Plank", 3, "40", null, false), planned("Mistero", 3, "10", null, false)),
                Map.of("Plank", PLANK))).isEmpty();
    }

    /** 22/12: the recovery figure counts sets; since 23/12 each is worth what it is against the athlete's best. */
    @Test
    @DisplayName("le serie di un gruppo: una intera sul muscolo principale, mezza su chi aiuta, e solo quelle spuntate")
    void theSetsOfEachGroup() {
        WorkoutExerciseLog squat = done("Squat", "10", "60");
        squat.addSet(UUID.randomUUID(), "10", new BigDecimal("60"), (short) 90).toggle();
        squat.addSet(UUID.randomUUID(), "8", new BigDecimal("70"), (short) 90);
        done("Plank", "60", null);
        ExerciseCatalog catalog = org.mockito.Mockito.mock(ExerciseCatalog.class);
        org.mockito.Mockito.when(catalog.find(null)).thenReturn(Optional.empty());
        org.mockito.Mockito.when(catalog.recognised("Squat")).thenReturn(Optional.of(SQUAT));
        org.mockito.Mockito.when(catalog.recognised("Plank")).thenReturn(Optional.of(PLANK));

        MuscleWork work = new MuscleWork(null, null, null, catalog, null);
        assertThat(work.sets(session, Map.of())).as("due serie fatte, la terza no, il plank a secondi no")
                .isEqualTo(Map.of(Muscle.QUADRICEPS, 2.0, Muscle.GLUTES, 1.0));
        // Against a best of 160 the two sets of 10 at 60 kg (a strength of 80) are worth three quarters each.
        assertThat(work.sets(session, Map.of(ExerciseKey.slot(squat.key().value(), false, true), 160.0)))
                .as("contro un meglio doppio ogni serie vale tre quarti")
                .isEqualTo(Map.of(Muscle.QUADRICEPS, 1.5, Muscle.GLUTES, 0.75));
    }

    // ---------------------------------------------------------------- the year (27/12)

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final CatalogExercise BENCH = exercise("panca", CatalogExercise.Dose.REPS, List.of(Muscle.CHEST), List.of());

    private final WorkoutSessionRepository workouts = mock(WorkoutSessionRepository.class);
    private final GymRecordRepository bests = mock(GymRecordRepository.class);
    private final ExerciseCatalog catalogue = mock(ExerciseCatalog.class);

    private static WorkoutSession workoutOn(String start) {
        WorkoutSession workout = new WorkoutSession(UUID.randomUUID(), ATHLETE, UUID.randomUUID(), "Scheda");
        ReflectionTestUtils.setField(workout, "startedAt", Instant.parse(start));
        return workout;
    }

    /** An exercise of a workout with this many ticked sets, all the same. */
    private static WorkoutExerciseLog ticked(WorkoutSession workout, String name, int sets, String reps, String kg) {
        WorkoutExerciseLog exercise = workout.addExercise(UUID.randomUUID(), UUID.randomUUID(), name);
        for (int set = 0; set < sets; set++) {
            exercise.addSet(UUID.randomUUID(), reps, kg == null ? null : new BigDecimal(kg), (short) 90).toggle();
        }
        return exercise;
    }

    /** The service over these workouts, with a catalogue that knows the squat, the bench and the crunch by name. */
    private MuscleWork over(WorkoutSession... year) {
        when(workouts.findByUserIdAndIdIn(ATHLETE, ids(year))).thenReturn(List.of(year));
        when(catalogue.find(any())).thenReturn(Optional.empty());
        when(catalogue.recognised(any())).thenReturn(Optional.empty());
        when(catalogue.recognised("Squat")).thenReturn(Optional.of(SQUAT));
        when(catalogue.recognised("Panca")).thenReturn(Optional.of(BENCH));
        when(catalogue.recognised("Crunch")).thenReturn(Optional.of(CRUNCH));
        return new MuscleWork(workouts, null, null, catalogue, bests);
    }

    private static List<UUID> ids(WorkoutSession... year) {
        return java.util.Arrays.stream(year).map(WorkoutSession::getId).toList();
    }

    @Test
    @DisplayName("i chili dell'anno sono la somma di quelli delle pagine, arrotondati come loro; senza mappa valgono i carichi scritti")
    void theYearIsTheSumOfItsPages() {
        WorkoutSession one = workoutOn("2026-03-01T17:00:00Z");
        ticked(one, "Squat", 1, "10", "60.04");
        WorkoutSession two = workoutOn("2026-03-04T17:00:00Z");
        ticked(two, "Squat", 1, "10", "60.04");
        two.getExercises().get(0).addSet(UUID.randomUUID(), "10", new BigDecimal("100"), (short) 90);
        WorkoutSession unknown = workoutOn("2026-03-07T17:00:00Z");
        ticked(unknown, "Qualcosa", 2, "5", "50.05");
        WorkoutSession opened = workoutOn("2026-03-09T17:00:00Z");
        opened.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Squat")
                .addSet(UUID.randomUUID(), "10", new BigDecimal("100"), (short) 90);
        MuscleWork work = over(one, two, unknown, opened);
        List<UUID> year = ids(one, two, unknown, opened);
        when(workouts.volumesLifted(ids(unknown, opened), ATHLETE)).thenReturn(
                java.util.Collections.singletonList(new Object[] {unknown.getId(), new BigDecimal("500.50")}));

        MuscleWork.YearOfLifting told = work.ofAll(ATHLETE, year, null, false);

        verify(catalogue).recognised("Squat");
        assertThat(told.kilos()).as("600 e 600, non 1201 da 600,4 due volte; e 500,5 che diventa 501")
                .isEqualTo(600 + 600 + 501);
        assertThat(told.kilos() - 501).as("i totali delle pagine").isEqualTo(
                work.ofSessions(ATHLETE, year, null, false).values().stream().mapToLong(MuscleMap::totalKg).sum());
        assertThat(told.muscles().totalKg()).isEqualTo(told.kilos());
        assertThat(told.sessions()).as("quello aperto e basta non conta").isEqualTo(3);
    }

    /** 29/12, Davide: a load well over the last times must show in the share of its group. */
    @Test
    @DisplayName("il record battuto del 20% alza la quota del suo gruppo, non i chili; la sagoma del recupero non lo conta")
    void aBeatenRecordRaisesItsGroup() {
        WorkoutSession before = workoutOn("2025-01-10T17:00:00Z");
        WorkoutSession today = workoutOn("2026-06-01T17:00:00Z");
        WorkoutExerciseLog bench = ticked(today, "Panca", 3, "10", "60");
        ticked(today, "Squat", 3, "10", "60");
        MuscleWork work = over(today);
        String slot = ExerciseKey.slot(bench.key().value(), false, true);
        when(bests.bestSets(any(), any(), any())).thenReturn(List.of(new SetBest(slot, today.getStartedAt(), 80, 60)));
        MuscleMap plain = work.ofSessions(ATHLETE, ids(today), null, false).get(today.getId());

        when(bests.bestSets(any(), any(), any())).thenReturn(List.of(new SetBest(slot, today.getStartedAt(), 80, 60),
                new SetBest(slot, before.getStartedAt(), 66.7, 50)));
        MuscleMap raised = work.ofSessions(ATHLETE, ids(today), null, false).get(today.getId());

        assertThat(plain.group(Muscle.CHEST).percent()).isEqualTo(45);
        assertThat(raised.group(Muscle.CHEST).percent()).as("10,69 su 21,6").isEqualTo(49);
        assertThat(raised.group(Muscle.CHEST).kg()).as("il volume resta quello sollevato").isEqualTo(1800L);
        assertThat(work.sets(today, Map.of(slot, 40.0))).as("la sagoma del recupero, con un meglio battuto").containsEntry(Muscle.CHEST, 3.0);
    }

    @Test
    @DisplayName("ogni allenamento si misura con il meglio di prima di lui, non con quello di fine anno")
    void eachWorkoutAgainstTheBestsBeforeIt() {
        WorkoutSession march = workoutOn("2026-03-01T17:00:00Z");
        WorkoutExerciseLog bench = ticked(march, "Panca", 1, "10", "60");
        WorkoutSession june = workoutOn("2026-06-01T17:00:00Z");
        ticked(june, "Crunch", 1, "20", null);
        MuscleWork work = over(march, june);
        // The March set is a strength of 80: a whole set that day, three quarters against the 160 of June.
        when(bests.bestSets(any(), any(), any())).thenReturn(List.of(
                new SetBest(ExerciseKey.slot(bench.key().value(), false, true), june.getStartedAt(), 160, 120)));

        MuscleMap map = work.ofAll(ATHLETE, ids(march, june), null, false).muscles();

        assertThat(map.group(Muscle.CHEST).percent()).as("una serie intera su un muscolo grande").isEqualTo(57);
        assertThat(map.group(Muscle.ABDOMINALS).percent()).isEqualTo(43);
        verify(bests).bestSets(ATHLETE, march.getStartedAt().minus(SetEffort.LOOK_BACK), june.getStartedAt().plusSeconds(1));
    }

    @Test
    @DisplayName("le quote dell'anno vengono da tutte le serie, non dalla media delle quote degli allenamenti")
    void theSharesComeFromAllTheSets() {
        WorkoutSession shortOne = workoutOn("2026-03-01T17:00:00Z");
        ticked(shortOne, "Crunch", 1, "20", null);
        WorkoutSession longOne = workoutOn("2026-03-04T17:00:00Z");
        ticked(longOne, "Panca", 3, "10", "60");
        MuscleWork work = over(shortOne, longOne);

        MuscleMap map = work.ofAll(ATHLETE, ids(shortOne, longOne), null, true).muscles();

        assertThat(map.groups()).extracting(MuscleMap.Group::muscle).containsExactly(Muscle.CHEST, Muscle.ABDOMINALS);
        assertThat(map.groups()).extracting(MuscleMap.Group::percent).as("tre serie contro una").containsExactly(80, 20);
        assertThat(map.female()).isTrue();
        verify(workouts, never()).volumesLifted(any(), any());
    }

    @Test
    @DisplayName("nell'anno un lato alla volta alza due volte ed è una serie, e senza peso nel profilo il corpo non pesa")
    void theYearKeepsTheRulesOfAWorkout() {
        WorkoutSession one = workoutOn("2026-03-01T17:00:00Z");
        ticked(one, "Squat", 1, "10", "16").singleLimb(true);
        ticked(one, "Crunch", 1, "20", null);
        MuscleWork work = over(one);

        MuscleWork.YearOfLifting noWeight = work.ofAll(ATHLETE, ids(one), null, false);
        assertThat(noWeight.kilos()).isEqualTo(320);
        assertThat(work.ofAll(ATHLETE, ids(one), new BigDecimal("75"), false).kilos()).isEqualTo(320 + 1500);
    }

    /** 28/12, Luca: «il tuo esercizio preferito». */
    @Test
    @DisplayName("l'esercizio preferito ha più serie spuntate, sotto tutti i nomi con cui è scritto")
    void theFavouriteExercise() {
        WorkoutSession one = workoutOn("2026-03-01T17:00:00Z");
        ticked(one, "Qualcosa", 3, "5", "50");
        ticked(one, "Panca", 2, "10", "60");
        one.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Squat")
                .addSet(UUID.randomUUID(), "10", new BigDecimal("100"), (short) 90);
        WorkoutSession two = workoutOn("2026-03-04T17:00:00Z");
        ticked(two, "Panca piana", 2, "10", "60");
        MuscleWork work = over(one, two);
        when(catalogue.recognised("Panca piana")).thenReturn(Optional.of(BENCH));

        assertThat(work.ofAll(ATHLETE, ids(one, two), null, false).favourite()).as("quattro serie con due nomi, contro tre")
                .isEqualTo(new app.myono.dto.YearRecap.Favourite(BENCH, null));
        assertThat(over(one).ofAll(ATHLETE, ids(one), null, false).favourite().name("it")).as("uno che il catalogo non ha")
                .isEqualTo("Qualcosa");
    }

    @Test
    @DisplayName("un anno senza allenamenti in palestra non legge niente e non ha una mappa")
    void aYearWithoutGymReadsNothing() {
        MuscleWork.YearOfLifting none = new MuscleWork(workouts, null, null, catalogue, bests)
                .ofAll(ATHLETE, List.of(), new BigDecimal("75"), false);

        assertThat(none).isEqualTo(new MuscleWork.YearOfLifting(null, 0, null, 0));
        verifyNoInteractions(workouts, bests);
    }
}
