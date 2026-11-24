package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import app.myono.dto.CatalogWorkout;
import app.myono.dto.CatalogWorkout.Effort;
import app.myono.dto.CatalogWorkout.Format;
import app.myono.dto.CatalogWorkout.Pace;
import app.myono.dto.CatalogWorkout.Part;
import app.myono.dto.CatalogWorkout.Step;
import app.myono.dto.CatalogWorkout.Stimulus;
import app.myono.dto.CatalogWorkout.Version;
import app.myono.dto.PlanBlocksForm;
import app.myono.dto.PlanBlocksForm.BlockRow;
import app.myono.dto.TextLimits;
import app.myono.model.HyroxStation;
import app.myono.model.Sex;
import app.myono.model.SkillLevel;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock.Kind;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Il catalogo degli allenamenti</b> di Hyrox, CrossFit e OCR (24/11, DA-FARE §104, lotto 1; Davide: <i>«un database
 * di schede sensate da cui attingere»</i>): il file si legge, ogni allenamento ha le sue tre versioni, ogni versione
 * diventa una scheda che il salvataggio accetta, e una riga sbagliata si rifiuta con il suo perché.
 *
 * <p>Il file si controlla qui prima del push: all'avvio un file sbagliato non fa partire l'applicazione, come una
 * migrazione sbagliata e come il catalogo degli esercizi.
 */
class TheWorkoutCatalogTest {

    private static final ExerciseCatalog EXERCISES = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final WorkoutCatalog CATALOG = new WorkoutCatalog(app.myono.TestJson.mapper(), EXERCISES);
    private static final WorkoutBlocks BLOCKS = new WorkoutBlocks(EXERCISES, messages());

    /** Un atleta da 4:30 al chilometro secco, con 5:19 di corsa in gara: lento 6:05, soglia 4:55, ripetute 4:40. */
    private static final WorkoutBlocks.Paces PACES = new WorkoutBlocks.Paces(365, 319, 295, 280);

    private static ReloadableResourceBundleMessageSource messages() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("file:" + Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    @Test
    @DisplayName("il file si legge: gli allenamenti di Hyrox, ognuno con due nomi, il perché e le tre versioni")
    void theFileReads() {
        assertThat(CATALOG.all()).hasSizeGreaterThanOrEqualTo(15);
        Set<Format> formats = EnumSet.noneOf(Format.class);
        Set<Stimulus> stimuli = EnumSet.noneOf(Stimulus.class);
        Set<Pace> paces = EnumSet.noneOf(Pace.class);
        Set<Effort> efforts = EnumSet.noneOf(Effort.class);
        for (CatalogWorkout workout : CATALOG.all()) {
            assertThat(workout.id()).matches(WorkoutCatalog.ID);
            assertThat(CATALOG.find(workout.id())).contains(workout);
            assertThat(workout.versions()).as(workout.id()).containsOnlyKeys(SkillLevel.values());
            formats.add(workout.format());
            stimuli.add(workout.stimulus());
            for (Version version : workout.versions().values()) {
                for (Part part : version.parts()) {
                    for (Step step : part.steps()) {
                        if (step.isRun()) {
                            paces.add(step.pace());
                        } else {
                            efforts.add(step.effort());
                        }
                    }
                }
            }
        }
        // Una voce che nessun allenamento usa è una regola che nessuno ha provato: si toglie, o si scrive il suo allenamento.
        assertThat(formats).as("ogni forma ha i suoi allenamenti").isEqualTo(EnumSet.allOf(Format.class));
        assertThat(stimuli).as("ogni stimolo ha i suoi allenamenti").isEqualTo(EnumSet.allOf(Stimulus.class));
        assertThat(paces).as("ogni passo è usato").isEqualTo(EnumSet.allOf(Pace.class));
        assertThat(efforts).as("ogni sforzo è usato").isEqualTo(EnumSet.allOf(Effort.class));
        assertThat(CATALOG.find("non_c_e")).isEmpty();
        assertThat(CATALOG.find(null)).isEmpty();
    }

    @Test
    @DisplayName("ogni stazione di Hyrox è un esercizio del catalogo, uno solo, e non ritirato")
    void everyStationIsAnExercise() {
        Map<HyroxStation, String> seen = new EnumMap<>(HyroxStation.class);
        WorkoutCatalog.STATIONS.forEach((exercise, station) -> {
            assertThat(EXERCISES.find(exercise)).as(exercise).isPresent()
                    .hasValueSatisfying(row -> assertThat(row.retired()).isFalse());
            assertThat(seen.put(station, exercise)).as(station + " ha un esercizio solo").isNull();
            assertThat(WorkoutCatalog.stationOf(exercise)).isEqualTo(station);
        });
        assertThat(seen).containsOnlyKeys(HyroxStation.values());
        assertThat(WorkoutCatalog.stationOf("Barbell_Squat")).isNull();
        assertThat(WorkoutCatalog.stationOf(null)).isNull();
    }

    /**
     * Un allenamento che il salvataggio rifiuta sarebbe un modello che non si salva, o una seduta del piano senza la sua
     * scheda: ogni versione passa dal servizio vero, come {@code ScheduleTemplatesTest.everyTemplateSaves}.
     */
    @Test
    @DisplayName("ogni versione di ogni allenamento diventa una scheda che si salva, nelle due lingue, con i passi nei 40 caratteri")
    void everyVersionSavesAsASchedule() {
        TrainingPlanService service = new TrainingPlanService(mock(TrainingPlanRepository.class), new IdGenerator(),
                new RestPeriod(), mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG,
                CatalogLinks.NO_SWAPS, CatalogLinks.NO_HISTORY,
                mock(app.myono.repository.MacroCycleDayRepository.class));
        int saved = 0;
        for (CatalogWorkout workout : CATALOG.all()) {
            for (Map.Entry<SkillLevel, Version> version : workout.versions().entrySet()) {
                for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
                  for (Sex sex : java.util.Arrays.asList(null, Sex.FEMALE, Sex.MALE)) {
                    String where = workout.id() + " " + version.getKey() + " " + locale + " " + sex;
                    List<BlockRow> rows = BLOCKS.rows(version.getValue(), PACES, sex, locale);
                    assertThat(rows).as(where).isNotEmpty().hasSize(WorkoutCatalog.blocksOf(version.getValue()))
                            .hasSizeLessThanOrEqualTo(TrainingPlan.MOST_BLOCKS);
                    for (BlockRow row : rows) {
                        assertThat(row.getSets()).as(where).isNotEmpty().allSatisfy(set -> {
                            assertThat(set.getTarget()).as(where + ": una serie senza il suo passo").isNotBlank()
                                    .hasSizeLessThanOrEqualTo(TextLimits.BLOCK_TARGET)
                                    .as(where + ": una chiave senza la sua frase").doesNotContain("workoutCatalog.");
                        });
                    }
                    PlanBlocksForm form = new PlanBlocksForm();
                    form.setName(locale == Locale.ITALIAN ? workout.nameIt() : workout.nameEn());
                    form.setSport(workout.sports().get(0).id());
                    form.setBlocks(rows);
                    assertThat(service.createBlocks(UUID.randomUUID(), form, null).refusal()).as(where).isNull();
                    saved++;
                  }
                }
            }
        }
        assertThat(saved).as("tre livelli, due lingue, e chi non ha detto il sesso, una donna, un uomo")
                .isEqualTo(CATALOG.all().size() * 18);
    }

    /**
     * Le due prove qui sotto scrivono il loro allenamento, e non leggono quelli del file: i numeri del file li corregge
     * Davide, e una prova che li fissasse diventerebbe rossa a ogni correzione ({@code src/test/CLAUDE.md}).
     */
    @Test
    @DisplayName("i giri diventano blocchi nell'ordine in cui si fanno: stazione, corsa, recupero dopo il giro, non dopo l'ultimo")
    void theRoundsBecomeBlocksInOrder() {
        Version version = new Version(45, List.of(
                new Part(Kind.WARMUP, null, null, List.of(new Step(1500, Pace.EASY, null, null, null, null, null))),
                work(4, 60, station("own_wall_ball", null, 25), run(1000)),
                new Part(Kind.COOLDOWN, null, null, List.of(new Step(1000, Pace.EASY, null, null, null, null, null)))));
        List<BlockRow> rows = BLOCKS.rows(version, PACES, null, Locale.ITALIAN);

        assertThat(rows).hasSize(WorkoutCatalog.blocksOf(version));
        assertThat(rows).extracting(BlockRow::getKind).containsExactly("WARMUP", "WORK", "WORK", "WORK", "WORK", "WORK",
                "WORK", "WORK", "WORK", "COOLDOWN");
        assertThat(rows).extracting(BlockRow::getStation).containsExactly(null, "WALL_BALLS", null, "WALL_BALLS", null,
                "WALL_BALLS", null, "WALL_BALLS", null, null);
        BlockRow warmUp = rows.get(0);
        assertThat(warmUp.getSets().get(0).getAmount()).isEqualTo("1500");
        assertThat(warmUp.getSets().get(0).getTarget()).as("il lento").isEqualTo("6:05/km");
        BlockRow wallBalls = rows.get(1);
        assertThat(wallBalls.getSets()).hasSize(1);
        assertThat(wallBalls.getSets().get(0).getAmount()).as("i wall ball si contano: nessun metro").isEmpty();
        assertThat(wallBalls.getSets().get(0).getTarget()).as("chi non ha detto il sesso: il peso di gara a parole")
                .isEqualTo("25 × peso gara");
        assertThat(wallBalls.getSets().get(0).getRecovery()).as("fra la stazione e la corsa non ci si ferma").isEmpty();
        BlockRow run = rows.get(2);
        assertThat(run.getSets().get(0).getAmount()).isEqualTo("1000");
        assertThat(run.getSets().get(0).getTarget()).as("la corsa al passo di gara").isEqualTo("5:19/km");
        assertThat(run.getSets().get(0).getRecovery()).as("il recupero dopo il giro").isEqualTo("1:00");
        assertThat(rows.get(8).getSets().get(0).getRecovery()).as("dopo l'ultimo giro, il defaticamento").isEmpty();
        assertThat(BLOCKS.rows(version, PACES, null, Locale.ENGLISH).get(1).getSets().get(0).getTarget())
                .isEqualTo("25 × race weight");
    }

    /**
     * Davide, 24/11: <i>«wall balls e sotto 25 per 6 kg»</i>. Il peso di gara è un numero, e l'atleta lo carica: in chili,
     * quelli della categoria Open per il suo sesso. «Leggero» e «pesante» restano parole - di quanto non c'è una regola -
     * e un ergometro non ha chili.
     */
    @Test
    @DisplayName("il peso di gara è in chili, quelli del sesso dell'atleta: 25 × 6 kg, 25 × 4 kg; leggero e pesante restano parole")
    void theRaceWeightIsInKilos() {
        Version version = new Version(45, List.of(work(2, 60,
                station("own_wall_ball", null, 25),
                new Step(null, null, "Sled_Push", 50, null, null, Effort.RACE),
                new Step(null, null, "own_sled_pull", 50, null, null, Effort.RACE),
                new Step(null, null, "Farmers_Walk", 200, null, null, Effort.RACE),
                new Step(null, null, "own_sandbag_lunge", 100, null, null, Effort.RACE),
                new Step(null, null, "own_skierg", 1000, null, null, Effort.RACE),
                new Step(null, null, "own_wall_ball", null, null, 20, Effort.EASY),
                new Step(null, null, "Sled_Push", 25, null, null, Effort.HARD))));

        assertThat(BLOCKS.rows(version, PACES, Sex.MALE, Locale.ITALIAN).subList(0, 8))
                .extracting(row -> row.getSets().get(0).getTarget())
                .containsExactly("25 × 6 kg", "152 kg", "103 kg", "2 × 24 kg", "20 kg", "ritmo gara", "20 × leggero",
                        "pesante");
        assertThat(BLOCKS.rows(version, PACES, Sex.FEMALE, Locale.ENGLISH).subList(0, 8))
                .extracting(row -> row.getSets().get(0).getTarget())
                .containsExactly("25 × 4 kg", "102 kg", "78 kg", "2 × 16 kg", "10 kg", "race pace", "20 × light", "heavy");
        assertThat(BLOCKS.rows(version, PACES, null, Locale.ITALIAN).subList(0, 5))
                .extracting(row -> row.getSets().get(0).getTarget())
                .as("senza il sesso nessun numero: un peso sbagliato si carica").containsExactly("25 × peso gara",
                        "peso gara", "peso gara", "peso gara", "peso gara");
    }

    @Test
    @DisplayName("le ripetute di una stazione sono un blocco con le sue serie; un ergometro ha un ritmo, una slitta un peso")
    void theIntervalsAreOneBlockWithItsSets() {
        Version version = new Version(40, List.of(
                work(5, 90, new Step(null, null, "own_skierg", 500, null, null, Effort.HARD)),
                work(6, 120, new Step(null, null, "Sled_Push", 25, null, null, Effort.HARD)),
                work(4, 120, new Step(null, null, "own_sled_pull", 25, null, null, Effort.EASY)),
                work(3, null, new Step(null, null, "own_burpee_broad_jump", null, 60, null, Effort.EASY))));
        List<BlockRow> rows = BLOCKS.rows(version, PACES, Sex.MALE, Locale.ITALIAN);

        assertThat(rows).extracting(BlockRow::getStation).containsExactly("SKI_ERG", "SLED_PUSH", "SLED_PULL",
                "BURPEE_BROAD_JUMP");
        BlockRow ski = rows.get(0);
        assertThat(ski.getSets()).hasSize(5).allSatisfy(set -> {
            assertThat(set.getAmount()).isEqualTo("500");
            assertThat(set.getTarget()).as("un ergometro ha un ritmo").isEqualTo("forte");
        });
        assertThat(ski.getSets().get(0).getRecovery()).isEqualTo("1:30");
        assertThat(ski.getSets().get(4).getRecovery()).as("dopo l'ultima, niente").isEmpty();
        assertThat(rows.get(1).getSets().get(0).getTarget()).as("una slitta ha un peso").isEqualTo("pesante");
        assertThat(rows.get(2).getSets().get(0).getTarget()).isEqualTo("leggero");
        BlockRow burpees = rows.get(3);
        assertThat(burpees.byTime()).as("una stazione a tempo").isTrue();
        assertThat(burpees.getSets()).hasSize(3);
        assertThat(burpees.getSets().get(0).getAmount()).isEqualTo("1:00");
        assertThat(burpees.getSets().get(0).getTarget()).as("il corpo libero ha un ritmo").isEqualTo("facile");
        assertThat(burpees.getSets().get(0).getRecovery()).as("senza recupero scritto").isEmpty();
    }

    // ---------------------------------------------------------------- le regole del file

    private static Step run(int metres) {
        return new Step(metres, Pace.RACE, null, null, null, null, null);
    }

    private static Step station(String exercise, Integer metres, Integer reps) {
        return new Step(null, null, exercise, metres, null, reps, Effort.RACE);
    }

    private static Part work(Integer rounds, Integer restS, Step... steps) {
        return new Part(Kind.WORK, rounds, restS, List.of(steps));
    }

    private static CatalogWorkout workout(Format format, UnaryOperator<Map<SkillLevel, Version>> change, Part... parts) {
        Map<SkillLevel, Version> versions = new EnumMap<>(SkillLevel.class);
        for (SkillLevel level : SkillLevel.values()) {
            versions.put(level, new Version(40, List.of(parts)));
        }
        return new CatalogWorkout("prova", "Prova", "Trial", List.of(SportType.HYROX), format, Stimulus.RACE_PACE,
                "Perché sì.", "Because.", change.apply(versions));
    }

    private static void refused(String why, CatalogWorkout... workouts) {
        assertThatThrownBy(() -> WorkoutCatalog.of(List.of(workouts), EXERCISES))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining(why);
    }

    @Test
    @DisplayName("una riga giusta passa, e ognuna delle regole rifiuta la sua riga sbagliata dicendo perché")
    void theRulesRefuseWithTheirReason() {
        Part rounds = work(3, 60, run(1000), station("own_wall_ball", null, 20));
        CatalogWorkout good = workout(Format.ROUNDS, UnaryOperator.identity(), rounds);
        assertThat(WorkoutCatalog.of(List.of(good), EXERCISES).all()).containsExactly(good);

        refused("id doppio", good, good);
        refused("una per livello", workout(Format.ROUNDS, versions -> {
            versions.remove(SkillLevel.ADVANCED);
            return versions;
        }, rounds));
        refused("non è nel catalogo", workout(Format.ROUNDS, UnaryOperator.identity(),
                work(3, 60, run(1000), station("Inventato", null, 20))));
        refused("una delle otto stazioni", workout(Format.ROUNDS, UnaryOperator.identity(),
                work(3, 60, run(1000), station("Barbell_Squat", null, 20))));
        refused("una misura sola", workout(Format.ROUNDS, UnaryOperator.identity(),
                work(3, 60, run(1000), station("own_wall_ball", 50, 20))));
        refused("una misura sola", workout(Format.ROUNDS, UnaryOperator.identity(),
                work(3, 60, run(1000), station("own_wall_ball", null, null))));
        refused("solo i metri e il passo", workout(Format.ROUNDS, UnaryOperator.identity(),
                work(3, 60, new Step(1000, Pace.RACE, null, null, null, 20, null), station("own_wall_ball", null, 20))));
        refused("lo sforzo, non il passo", workout(Format.ROUNDS, UnaryOperator.identity(),
                work(3, 60, run(1000), new Step(null, Pace.RACE, "own_wall_ball", null, null, 20, null))));
        refused("vuole più di un giro", workout(Format.CONTINUOUS, UnaryOperator.identity(),
                work(1, 60, run(1000), station("own_wall_ball", null, 20))));
        refused("più passi ripetuto", workout(Format.ROUNDS, UnaryOperator.identity(),
                work(null, null, run(1000), station("own_wall_ball", null, 20))));
        refused("un passo solo, ripetuto", workout(Format.INTERVALS, UnaryOperator.identity(), rounds));
        refused("non ha giri", workout(Format.CONTINUOUS, UnaryOperator.identity(), rounds));
        refused("nell'ordine di gara", workout(Format.SIMULATION, UnaryOperator.identity(),
                work(null, null, run(1000), station("own_wall_ball", null, 20), run(1000),
                        station("own_skierg", 500, null))));
        refused("nessun lavoro", workout(Format.CONTINUOUS, UnaryOperator.identity(),
                new Part(Kind.WARMUP, null, null, List.of(run(1000)))));
        refused("non hanno giri", workout(Format.ROUNDS, UnaryOperator.identity(),
                new Part(Kind.WARMUP, 2, null, List.of(run(1000))), rounds));
        refused("più blocchi", workout(Format.ROUNDS, UnaryOperator.identity(),
                work(11, 60, run(1000), station("own_wall_ball", null, 20))));
        refused("fuori misura", workout(Format.ROUNDS, versions -> {
            versions.put(SkillLevel.BEGINNER, new Version(5, List.of(rounds)));
            return versions;
        }, rounds));
        List<CatalogWorkout> unnamed = new ArrayList<>();
        unnamed.add(new CatalogWorkout("Con Maiuscole", "Prova", "Trial", List.of(SportType.HYROX), Format.ROUNDS,
                Stimulus.RACE_PACE, "Perché sì.", "Because.", good.versions()));
        assertThatThrownBy(() -> WorkoutCatalog.of(unnamed, EXERCISES)).hasMessageContaining("forma giusta");
    }
}
