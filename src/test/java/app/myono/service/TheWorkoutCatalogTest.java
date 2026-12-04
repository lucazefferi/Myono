package app.myono.service;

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
 * <b>Il catalogo degli allenamenti</b> di Hyrox, CrossFit e OCR (24/11, DA-FARE §108, lotto 1; Davide: <i>«un database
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
                        } else if (step.effort() != null) {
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
                new RestPeriod(), mock(org.springframework.context.ApplicationEventPublisher.class),
                CatalogLinks.on(EXERCISES), CatalogLinks.NO_SWAPS, CatalogLinks.NO_HISTORY,
                mock(app.myono.repository.MacroCycleDayRepository.class));
        int saved = 0;
        for (CatalogWorkout workout : CATALOG.all()) {
            for (Map.Entry<SkillLevel, Version> version : workout.versions().entrySet()) {
                for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
                  for (Sex sex : java.util.Arrays.asList(null, Sex.FEMALE, Sex.MALE)) {
                    String where = workout.id() + " " + version.getKey() + " " + locale + " " + sex;
                    List<BlockRow> rows = BLOCKS.rows(version.getValue(), PACES, sex, locale, workout.sports().get(0));
                    assertThat(rows).as(where).isNotEmpty().hasSize(WorkoutCatalog.blocksOf(version.getValue()))
                            .hasSizeLessThanOrEqualTo(TrainingPlan.MOST_BLOCKS);
                    for (BlockRow row : rows) {
                        assertThat(row.getSets()).as(where).isNotEmpty().allSatisfy(set -> {
                            // Dal 03/12 (V272) le ripetute e i chili stanno nei loro campi: una serie dice il passo, o
                            // quelli, o tutti e due.
                            assertThat(said(row, set)).as(where + ": una serie che non dice niente").isNotBlank();
                            if (set.getTarget() != null) {
                                assertThat(set.getTarget()).hasSizeLessThanOrEqualTo(TextLimits.BLOCK_TARGET)
                                        .as(where + ": una chiave senza la sua frase").doesNotContain("workoutCatalog.");
                            }
                        });
                    }
                    PlanBlocksForm form = new PlanBlocksForm();
                    form.setName(locale == Locale.ITALIAN ? workout.nameIt() : workout.nameEn());
                    form.setSport(workout.sports().get(0).id());
                    form.setBlocks(rows);
                    // Fuori dall'Hyrox ogni blocco di un esercizio lo nomina, con un nome che il salvataggio riconosce
                    // (V251): il blocco che dice il tempo di un AMRAP e la corsa non nominano niente.
                    // Una stazione di Hyrox è la stazione; ogni altro esercizio si nomina, come nel CrossFit (25/11).
                    boolean hyrox = workout.sports().get(0) == app.myono.model.SportType.HYROX;
                    if (!hyrox) {
                        assertThat(rows).as(where).allSatisfy(row -> assertThat(row.getStation()).isNull());
                    }
                    assertThat(rows).as(where).allSatisfy(row -> assertThat(row.getStation() != null
                            && row.getExercise() != null).as("un nome solo").isFalse());
                    assertThat(rows.stream().filter(row -> row.getExercise() != null).count()).as(where)
                            .isEqualTo(named(version.getValue(), hyrox));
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
     * Quanti blocchi di {@code version} nominano un esercizio: uno per passo che non è corsa - e nell'Hyrox nemmeno una
     * stazione - contato come i blocchi.
     */
    private static long named(Version version, boolean hyrox) {
        long named = 0;
        for (Part part : version.parts()) {
            long exercises = part.steps().stream().filter(step -> !step.isRun()
                    && !(hyrox && WorkoutCatalog.stationOf(step.exercise()) != null)).count();
            named += part.amrapS() != null || part.steps().size() == 1 ? exercises : exercises * part.rounds();
        }
        return named;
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
        List<BlockRow> rows = BLOCKS.rows(version, PACES, null, Locale.ITALIAN, app.myono.model.SportType.HYROX);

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
        assertThat(said(wallBalls, wallBalls.getSets().get(0))).as("chi non ha detto il sesso: il peso di gara a parole")
                .isEqualTo("25 rip. · peso gara");
        assertThat(wallBalls.getSets().get(0).getReps()).as("le ripetute nel loro campo (V272)").isEqualTo("25");
        assertThat(wallBalls.getSets().get(0).getRecovery()).as("fra la stazione e la corsa non ci si ferma").isEmpty();
        BlockRow run = rows.get(2);
        assertThat(run.getSets().get(0).getAmount()).isEqualTo("1000");
        assertThat(run.getSets().get(0).getTarget()).as("la corsa al passo di gara").isEqualTo("5:19/km");
        assertThat(run.getSets().get(0).getRecovery()).as("nell'Hyrox niente recupero, anche dopo il giro (03/12)")
                .isEmpty();
        assertThat(rows.get(8).getSets().get(0).getRecovery()).as("dopo l'ultimo giro, il defaticamento").isEmpty();
        BlockRow english = BLOCKS.rows(version, PACES, null, Locale.ENGLISH, app.myono.model.SportType.HYROX).get(1);
        assertThat(said(english, english.getSets().get(0))).isEqualTo("25 rip. · race weight");
    }

    /**
     * Davide, 24/11: <i>«wall balls e sotto 25 per 6 kg»</i>. Il peso di gara è un numero, e l'atleta lo carica: in chili,
     * quelli della categoria Open per il suo sesso. E dal 25/11 anche leggero e pesante (Luca: <i>«leggero a 2/3 del carico,
     * pesante al 110%»</i>), arrotondati al chilo; un ergometro non ha chili, e senza il sesso restano le parole.
     */
    @Test
    @DisplayName("il peso di una stazione è in chili, quelli del sesso dell'atleta: di gara, leggero a due terzi, pesante al 110%")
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

        // Dal 03/12 (V272) i chili e le ripetute stanno nei loro campi, e nel passo solo quello che non è un numero.
        assertThat(BLOCKS.rows(version, PACES, Sex.MALE, Locale.ITALIAN, app.myono.model.SportType.HYROX).subList(0, 8))
                .extracting(row -> said(row, row.getSets().get(0)))
                .containsExactly("25 × 6 kg", "152 kg", "103 kg", "24 kg · per mano", "20 kg", "ritmo gara", "20 × 4 kg",
                        "167 kg");
        assertThat(BLOCKS.rows(version, PACES, Sex.FEMALE, Locale.ENGLISH, app.myono.model.SportType.HYROX).subList(0, 8))
                .extracting(row -> said(row, row.getSets().get(0)))
                .containsExactly("25 × 4 kg", "102 kg", "78 kg", "16 kg · per hand", "10 kg", "race pace", "20 × 3 kg",
                        "112 kg");
        BlockRow wallBalls = BLOCKS.rows(version, PACES, Sex.MALE, Locale.ITALIAN, app.myono.model.SportType.HYROX).get(0);
        assertThat(wallBalls.getSets().get(0).getReps()).isEqualTo("25");
        assertThat(wallBalls.getSets().get(0).getKg()).as("un numero che si cambia, non una parola").isEqualTo("6");
        assertThat(WorkoutBlocks.raceKg(app.myono.model.HyroxStation.FARMERS_CARRY, Sex.MALE, Effort.EASY))
                .as("due terzi di 24, a ogni kettlebell").isEqualTo("2 × 16 kg");
        assertThat(WorkoutBlocks.raceKg(app.myono.model.HyroxStation.SLED_PULL, Sex.FEMALE, Effort.HARD))
                .as("il 110% di 78, al chilo").isEqualTo("86 kg");
        assertThat(WorkoutBlocks.raceKg(app.myono.model.HyroxStation.ROWING, Sex.MALE, Effort.HARD))
                .as("un ergometro non ha chili").isNull();
        assertThat(BLOCKS.rows(version, PACES, null, Locale.ITALIAN, app.myono.model.SportType.HYROX).subList(0, 5))
                .extracting(row -> said(row, row.getSets().get(0)))
                .as("senza il sesso nessun numero: un peso sbagliato si carica").containsExactly("25 rip. · peso gara",
                        "peso gara", "peso gara", "peso gara", "peso gara");
        assertThat(BLOCKS.rows(version, PACES, null, Locale.ITALIAN, app.myono.model.SportType.HYROX).subList(6, 8))
                .extracting(row -> said(row, row.getSets().get(0))).containsExactly("20 rip. · leggero", "pesante");
    }

    @Test
    @DisplayName("le ripetute di una stazione sono un blocco con le sue serie; un ergometro ha un ritmo, una slitta un peso")
    void theIntervalsAreOneBlockWithItsSets() {
        Version version = new Version(40, List.of(
                work(5, 90, new Step(null, null, "own_skierg", 500, null, null, Effort.HARD)),
                work(6, 120, new Step(null, null, "Sled_Push", 25, null, null, Effort.HARD)),
                work(4, 120, new Step(null, null, "own_sled_pull", 25, null, null, Effort.EASY)),
                work(3, null, new Step(null, null, "own_burpee_broad_jump", null, 60, null, Effort.EASY))));
        List<BlockRow> rows = BLOCKS.rows(version, PACES, Sex.MALE, Locale.ITALIAN, app.myono.model.SportType.HYROX);

        assertThat(rows).extracting(BlockRow::getStation).containsExactly("SKI_ERG", "SLED_PUSH", "SLED_PULL",
                "BURPEE_BROAD_JUMP");
        BlockRow ski = rows.get(0);
        assertThat(ski.getSets()).hasSize(5).allSatisfy(set -> {
            assertThat(set.getAmount()).isEqualTo("500");
            assertThat(set.getTarget()).as("un ergometro ha un ritmo").isEqualTo("forte");
        });
        assertThat(ski.getSets().get(0).getRecovery()).as("nell'Hyrox niente recupero (03/12)").isEmpty();
        assertThat(ski.getSets().get(4).getRecovery()).as("dopo l'ultima, niente").isEmpty();
        assertThat(rows.get(1).getSets().get(0).getKg()).as("una slitta ha un peso: pesante, il 110% di 152")
                .isEqualTo("167");
        assertThat(rows.get(1).getSets().get(0).getTarget()).as("e il passo resta vuoto").isNull();
        assertThat(rows.get(2).getSets().get(0).getKg()).as("leggero, due terzi di 103").isEqualTo("69");
        BlockRow burpees = rows.get(3);
        assertThat(burpees.byTime()).as("una stazione a tempo").isTrue();
        assertThat(burpees.getSets()).hasSize(3);
        assertThat(burpees.getSets().get(0).getAmount()).isEqualTo("1:00");
        assertThat(burpees.getSets().get(0).getTarget()).as("il corpo libero ha un ritmo").isEqualTo("facile");
        assertThat(burpees.getSets().get(0).getRecovery()).as("senza recupero scritto").isEmpty();
    }

    /**
     * Quello che una serie dice, come lo leggerebbe l'atleta: le ripetute e i chili dei loro campi (V272, 03/12), poi il
     * passo - «25 × 6 kg», «24 kg · per mano», «25 rip. · peso gara». Prima del 03/12 era tutto nel passo.
     */
    private static String said(BlockRow row, PlanBlocksForm.SetRow set) {
        String load = null;
        if (row.takesLoad()) {
            String reps = set.getReps() == null ? "" : set.getReps();
            String kilos = set.getKg() == null ? null : set.getKg() + " kg";
            load = reps.isEmpty() ? kilos : kilos == null ? reps + " rip." : reps + " × " + kilos;
        }
        return java.util.stream.Stream.of(load, set.getTarget()).filter(java.util.Objects::nonNull)
                .filter(text -> !text.isBlank()).collect(java.util.stream.Collectors.joining(" · "));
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

    /** Un allenamento di CrossFit di prova: le stesse parti nelle tre versioni. */
    private static CatalogWorkout crossfit(Format format, Part... parts) {
        Map<SkillLevel, Version> versions = new EnumMap<>(SkillLevel.class);
        for (SkillLevel level : SkillLevel.values()) {
            versions.put(level, new Version(40, List.of(parts)));
        }
        return new CatalogWorkout("prova_cf", "Prova", "Trial", List.of(SportType.CROSSFIT), format, Stimulus.THRESHOLD,
                "Perché sì.", "Because.", versions);
    }

    private static Step move(String exercise, Integer reps, Integer metres, List<java.math.BigDecimal> kg) {
        return new Step(null, null, exercise, metres, null, reps, null, kg);
    }

    private static List<java.math.BigDecimal> kg(String women, String men) {
        return List.of(new java.math.BigDecimal(women), new java.math.BigDecimal(men));
    }

    /**
     * Il lotto 2 (24/11): un WOD di CrossFit. Scritto qui e non letto dal file, come le prove sopra. Un «più giri
     * possibile» è il blocco con il suo tempo e poi un giro dei suoi passi; un EMOM è un blocco per finestra, con dentro
     * quello che c'è da fare; i chili sono quelli del sesso dell'atleta; e ogni blocco nomina il suo esercizio con il nome
     * del catalogo nella lingua della pagina - mai una stazione, che è solo dell'Hyrox.
     */
    @Test
    @DisplayName("un AMRAP dice il tempo e poi un giro, un EMOM è un blocco per finestra, e i chili sono quelli dell'atleta")
    void theTimedWorksBecomeBlocks() {
        Version amrap = new Version(30, List.of(new Part(Kind.WORK, null, null, 720, null, List.of(
                move("own_thruster", 10, null, kg("29", "43")), move("Pullups", 5, null, null),
                new Step(null, null, "Rowing_Stationary", 250, null, null, Effort.HARD)))));
        List<BlockRow> rows = BLOCKS.rows(amrap, PACES, Sex.MALE, Locale.ITALIAN, SportType.CROSSFIT);
        assertThat(rows).hasSize(4).hasSize(WorkoutCatalog.blocksOf(amrap));
        assertThat(rows.get(0).byTime()).isTrue();
        assertThat(rows.get(0).getExercise()).as("il blocco del tempo non nomina niente").isNull();
        assertThat(rows.get(0).getTiming()).as("ed è la finestra dell'AMRAP (V273)").isEqualTo("AMRAP");
        assertThat(rows.subList(1, 4)).as("il giro non ha un segno suo").allSatisfy(row -> assertThat(row.getTiming()).isNull());
        assertThat(rows.get(0).getSets()).singleElement().satisfies(set -> {
            assertThat(set.getAmount()).isEqualTo("12:00");
            assertThat(set.getTarget()).isEqualTo("più giri possibile");
        });
        assertThat(rows.subList(1, 4)).extracting(BlockRow::getExercise)
                .containsExactly("Thruster con bilanciere", "Trazioni alla sbarra", "Vogatore");
        assertThat(rows.subList(1, 4)).extracting(row -> said(row, row.getSets().get(0)))
                .containsExactly("10 × 43 kg", "5 rip.", "forte");
        assertThat(rows.get(3).getSets().get(0).getAmount()).as("i metri del vogatore sono la misura").isEqualTo("250");
        assertThat(rows).as("la stazione è solo dell'Hyrox, anche per il vogatore").allSatisfy(
                row -> assertThat(row.getStation()).isNull());

        assertThat(BLOCKS.rows(amrap, PACES, Sex.FEMALE, Locale.ENGLISH, SportType.CROSSFIT).get(1))
                .satisfies(row -> {
                    assertThat(row.getExercise()).isEqualTo(EXERCISES.find("own_thruster").orElseThrow().nameEn());
                    assertThat(said(row, row.getSets().get(0))).isEqualTo("10 × 29 kg");
                });
        BlockRow unsaid = BLOCKS.rows(amrap, PACES, null, Locale.ITALIAN, SportType.CROSSFIT).get(1);
        assertThat(said(unsaid, unsaid.getSets().get(0))).as("chi il sesso non l'ha detto li legge tutti e due")
                .isEqualTo("10 rip. · 29/43 kg");
        assertThat(WorkoutBlocks.kilos(kg("15", "22.5"), Sex.MALE, Locale.ITALIAN)).isEqualTo("22,5 kg");
        assertThat(WorkoutBlocks.kilos(kg("15", "22.5"), Sex.MALE, Locale.ENGLISH)).isEqualTo("22.5 kg");
        assertThat(WorkoutBlocks.kilos(kg("20", "20"), null, Locale.ITALIAN)).isEqualTo("20 kg");

        // Un EMOM alternato: due passi, tre giri, sei finestre da un minuto. Uno solo: un blocco con una serie per minuto.
        Version emom = new Version(30, List.of(
                new Part(Kind.WORK, 3, null, null, 60, List.of(move("One-Arm_Kettlebell_Swings", 15, null, kg("12", "16")),
                        new Step(null, null, "Rowing_Stationary", 150, null, null, Effort.EASY))),
                new Part(Kind.WORK, 10, null, null, 90, List.of(move("own_burpee", 8, null, null)))));
        List<BlockRow> minutes = BLOCKS.rows(emom, PACES, Sex.MALE, Locale.ITALIAN, SportType.CROSSFIT);
        assertThat(minutes).hasSize(7).hasSize(WorkoutCatalog.blocksOf(emom));
        assertThat(minutes.subList(0, 6)).allSatisfy(row -> {
            assertThat(row.byTime()).as("il tempo del blocco è la finestra").isTrue();
            assertThat(row.getSets()).singleElement().satisfies(set -> {
                assertThat(set.getAmount()).isEqualTo("1:00");
                assertThat(set.getRecovery()).as("il recupero è il resto del minuto").isEmpty();
            });
        });
        assertThat(minutes.subList(0, 2)).extracting(row -> said(row, row.getSets().get(0)))
                .containsExactly("15 × 16 kg", "150 m · facile");
        assertThat(minutes.get(6).getSets()).hasSize(10).allSatisfy(set -> {
            assertThat(set.getAmount()).isEqualTo("1:30");
            assertThat(set.getReps()).isEqualTo("8");
        });
        assertThat(minutes.get(6).getExercise()).isEqualTo("Burpee");
        assertThat(minutes).as("ogni finestra è un minuto di EMOM (V273)").allSatisfy(row -> assertThat(row.getTiming())
                .isEqualTo("EMOM"));
    }

    @Test
    @DisplayName("i metri di una versione: la corsa e le stazioni per ogni giro; un AMRAP un giro; i wall ball niente")
    void theMetresOfAVersion() {
        Version rounds = new Version(40, List.of(work(3, 60, run(1000), station("own_wall_ball", null, 20)),
                work(null, null, new Step(null, null, "Sled_Push", 50, null, null, Effort.RACE))));
        assertThat(rounds.metres()).as("3 × 1000 di corsa, e la slitta").isEqualTo(3050);
        Version amrap = new Version(30, List.of(new Part(Kind.WORK, null, null, 720, null, List.of(run(400),
                new Step(null, null, "Rowing_Stationary", 250, null, null, Effort.EASY)))));
        assertThat(amrap.metres()).as("un giro di un AMRAP").isEqualTo(650);
    }

    @Test
    @DisplayName("le regole del lotto 2: un lavoro a tempo sta nella sua forma e non ha recupero, e i chili sono due")
    void theTimedRulesRefuseWithTheirReason() {
        Step thruster = move("own_thruster", 10, null, kg("29", "43"));
        Step pull = move("Pullups", 5, null, null);
        Part amrap = new Part(Kind.WORK, null, null, 720, null, List.of(thruster, pull));
        Part emom = new Part(Kind.WORK, 5, null, null, 60, List.of(thruster, pull));
        assertThat(WorkoutCatalog.of(List.of(crossfit(Format.AMRAP, amrap)), EXERCISES).all()).hasSize(1);
        assertThat(WorkoutCatalog.of(List.of(crossfit(Format.EMOM, emom)), EXERCISES).all()).hasSize(1);

        refused("amrapS sta solo in un AMRAP", crossfit(Format.CONTINUOUS, amrap));
        refused("everyS sta solo in un EMOM", crossfit(Format.ROUNDS, emom));
        refused("vuole un lavoro con il suo tempo", crossfit(Format.AMRAP, work(null, null, thruster, pull)));
        refused("vuole un lavoro con la sua finestra", crossfit(Format.EMOM, work(null, null, thruster, pull)));
        refused("in un modo solo", crossfit(Format.AMRAP, new Part(Kind.WORK, null, null, 720, 60, List.of(thruster))));
        refused("solo un lavoro è a tempo",
                crossfit(Format.AMRAP, amrap, new Part(Kind.COOLDOWN, null, null, 300, null, List.of(pull))));
        refused("non ha giri contati", crossfit(Format.AMRAP, new Part(Kind.WORK, 3, null, 720, null, List.of(thruster))));
        refused("non ha un recupero", crossfit(Format.EMOM, new Part(Kind.WORK, 5, 30, null, 60, List.of(thruster, pull))));
        refused("in minuti interi", crossfit(Format.AMRAP, new Part(Kind.WORK, null, null, 750, null, List.of(thruster))));
        refused("da trenta secondi", crossfit(Format.EMOM, new Part(Kind.WORK, 5, null, null, 20, List.of(thruster))));
        refused("il tempo è la finestra", crossfit(Format.EMOM,
                new Part(Kind.WORK, 5, null, null, 60, List.of(new Step(400, Pace.FAST, null, null, null, null, null)))));
        refused("il tempo è la finestra", crossfit(Format.EMOM, new Part(Kind.WORK, 5, null, null, 60,
                List.of(new Step(null, null, "Plank", null, 30, null, Effort.EASY)))));
        refused("in un modo solo: lo sforzo a parole o i chili", crossfit(Format.AMRAP, amrap,
                work(null, null, new Step(null, null, "own_thruster", null, null, 10, Effort.HARD, kg("29", "43")))));
        refused("i chili sono due", crossfit(Format.AMRAP, amrap,
                work(null, null, move("own_thruster", 10, null, List.of(new java.math.BigDecimal("43"))))));
        refused("fuori dall'Hyrox una stazione con un peso dice i suoi chili", crossfit(Format.AMRAP, amrap,
                work(null, null, new Step(null, null, "own_wall_ball", null, null, 20, Effort.HARD))));
        refused("i chili sono due", crossfit(Format.AMRAP, amrap,
                work(null, null, move("own_thruster", 10, null, kg("43", "29")))));
        refused("i chili sono due", crossfit(Format.AMRAP, amrap,
                work(null, null, move("own_thruster", 10, null, kg("29", "430")))));
        refused("lo sforzo o i chili, o almeno le ripetizioni", crossfit(Format.AMRAP, amrap,
                work(null, null, move("Rowing_Stationary", null, 500, null))));
        refused("il passo di gara è solo di un allenamento di Hyrox",
                crossfit(Format.AMRAP, amrap, work(null, null, run(400))));
        refused("lo sforzo di gara è solo di un allenamento di Hyrox", crossfit(Format.AMRAP, amrap,
                work(null, null, new Step(null, null, "Rowing_Stationary", 500, null, null, Effort.RACE))));
        // Nell'Hyrox i chili di gara li mette la tabella: il file non li scrive.
        refused("i chili di gara li mette la tabella", workout(Format.ROUNDS, UnaryOperator.identity(),
                work(3, 60, run(1000), move("own_wall_ball", 20, null, kg("4", "6")))));
    }

    /**
     * Gli allenamenti di Hyrox al posto delle stazioni che mancano (25/11): solo di Hyrox, e senza un esercizio che chiede
     * la palestra completa - è il loro scopo. Il luogo di un allenamento è quello del suo esercizio più esigente.
     */
    @Test
    @DisplayName("un allenamento «al posto delle stazioni» è solo di Hyrox e non chiede la palestra completa")
    void aStandInAsksNoFullGym() {
        Map<SkillLevel, Version> versions = new EnumMap<>(SkillLevel.class);
        Part home = work(3, 60, run(800), new Step(null, null, "Dumbbell_Lunges", null, null, 20, null, kg("8", "12")));
        Part sled = work(3, 60, run(800), new Step(null, null, "Sled_Push", 25, null, null, Effort.RACE));
        java.util.function.BiFunction<List<SportType>, Part, CatalogWorkout> standIn = (sports, part) -> {
            for (SkillLevel level : SkillLevel.values()) {
                versions.put(level, new Version(40, List.of(part)));
            }
            return new CatalogWorkout("prova_casa", "Prova", "Trial", sports, Format.ROUNDS, Stimulus.RACE_PACE,
                    "Perché sì.", "Because.", versions, true);
        };
        WorkoutCatalog fine = WorkoutCatalog.of(List.of(standIn.apply(List.of(SportType.HYROX), home)), EXERCISES);
        assertThat(fine.placeOf(fine.all().get(0))).isEqualTo(app.myono.model.GymPlace.HOME_DUMBBELLS);
        refused("non può chiederne una", standIn.apply(List.of(SportType.HYROX), sled));
        refused("solo di Hyrox", standIn.apply(List.of(SportType.CROSSFIT), home));

        assertThat(CATALOG.all()).as("nel file ce ne sono, e tutti si fanno senza la palestra completa")
                .filteredOn(CatalogWorkout::standIn).isNotEmpty()
                .allSatisfy(one -> assertThat(CATALOG.placeOf(one)).isNotEqualTo(app.myono.model.GymPlace.FULL_GYM));
        assertThat(CATALOG.placeOf(CATALOG.find("hyrox_full_simulation").orElseThrow()))
                .isEqualTo(app.myono.model.GymPlace.FULL_GYM);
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
        // Dal 25/11 un allenamento di Hyrox nomina anche esercizi che non sono stazioni, ma «di gara» resta delle stazioni.
        refused("lo sforzo di gara è solo di una stazione", workout(Format.ROUNDS, UnaryOperator.identity(),
                work(3, 60, run(1000), station("Barbell_Squat", null, 20))));
        assertThat(WorkoutCatalog.of(List.of(workout(Format.ROUNDS, UnaryOperator.identity(), work(3, 60, run(1000),
                new Step(null, null, "Dumbbell_Lunges", null, null, 20, null, kg("8", "12"))))), EXERCISES).all())
                .as("un affondo con i manubri, con i suoi chili").hasSize(1);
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
