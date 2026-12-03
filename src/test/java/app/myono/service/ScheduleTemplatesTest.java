package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.CatalogWorkout;
import app.myono.dto.PlanBlocksForm;
import app.myono.model.SportType;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Le schede che propone Myono le scrive Java, con i passi dell'atleta</b> (DA-FARE §37 L6): le ripetute al passo
 * del chilometro secco piu' lo scarto dei piani ({@link PlanWriter#INTERVALS_OFFSET}), e ogni modello si salva come
 * se l'avesse scritto l'atleta - un modello che il salvataggio rifiuta sarebbe una pagina che non si salva.
 */
class ScheduleTemplatesTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static ScheduleTemplates templates(Integer paceOneKm) {
        UserDisciplineRepository disciplines = mock(UserDisciplineRepository.class);
        when(disciplines.findFor(ATHLETE)).thenReturn(paceOneKm == null ? List.of()
                : List.of(new AthleteDiscipline(SportType.RUNNING, null, 3,
                        new AthleteDiscipline.Level(null, paceOneKm, null, null, null))));
        return withCatalogues(disciplines, null);
    }

    /**
     * Con i due cataloghi veri: i modelli di Hyrox vengono da quello degli allenamenti (24/11, DA-FARE §108). {@code sex} è
     * quello del profilo dell'atleta, o null per chi non l'ha detto.
     */
    private static ScheduleTemplates withCatalogues(UserDisciplineRepository disciplines, app.myono.model.Sex sex) {
        app.myono.model.UserAccount account = mock(app.myono.model.UserAccount.class);
        when(account.getSex()).thenReturn(sex);
        app.myono.repository.UserAccountRepository accounts = mock(app.myono.repository.UserAccountRepository.class);
        when(accounts.findById(ATHLETE)).thenReturn(java.util.Optional.of(account));
        ExerciseCatalog exercises = new ExerciseCatalog(app.myono.TestJson.mapper());
        org.springframework.context.support.ReloadableResourceBundleMessageSource messages =
                new org.springframework.context.support.ReloadableResourceBundleMessageSource();
        messages.setBasename("file:" + java.nio.file.Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return new ScheduleTemplates(disciplines, messages,
                new WorkoutCatalog(app.myono.TestJson.mapper(), exercises), new WorkoutBlocks(exercises, messages),
                accounts);
    }

    private static ScheduleTemplates hyrox(AthleteDiscipline.Level running, AthleteDiscipline.Level hyrox) {
        return hyrox(running, hyrox, null);
    }

    private static ScheduleTemplates hyrox(AthleteDiscipline.Level running, AthleteDiscipline.Level hyrox,
            app.myono.model.Sex sex) {
        UserDisciplineRepository disciplines = mock(UserDisciplineRepository.class);
        when(disciplines.findFor(ATHLETE)).thenReturn(List.of(
                new AthleteDiscipline(SportType.RUNNING, null, 3, running),
                new AthleteDiscipline(SportType.HYROX, null, 3, hyrox)));
        return withCatalogues(disciplines, sex);
    }

    /** Un blocco come si confronta: il tipo, la stazione, la misura e le sue serie. */
    private static List<String> written(List<PlanBlocksForm.BlockRow> rows) {
        return rows.stream().map(row -> row.getKind() + " " + row.getStation() + " " + row.getMeasure() + " "
                + row.getSets().stream().map(set -> set.getAmount() + "|" + set.getTarget() + "|" + set.getRecovery() + "|"
                        + set.getReps() + "|" + set.getKg())
                        .toList()).toList();
    }

    /** La versione di un allenamento del catalogo come la scriverebbe {@link WorkoutBlocks}, con questo passo di gara. */
    private static List<String> fromTheFile(String workout, app.myono.model.SkillLevel level, int racePace) {
        return fromTheFile(workout, level, racePace, null);
    }

    private static List<String> fromTheFile(String workout, app.myono.model.SkillLevel level, int racePace,
            app.myono.model.Sex sex) {
        ExerciseCatalog exercises = new ExerciseCatalog(app.myono.TestJson.mapper());
        org.springframework.context.support.ReloadableResourceBundleMessageSource messages =
                new org.springframework.context.support.ReloadableResourceBundleMessageSource();
        messages.setBasename("file:" + java.nio.file.Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return written(new WorkoutBlocks(exercises, messages).rows(
                new WorkoutCatalog(app.myono.TestJson.mapper(), exercises).find(workout).orElseThrow().versions().get(level),
                new WorkoutBlocks.Paces(270 + PlanWriter.EASY_OFFSET, racePace, 270 + PlanWriter.THRESHOLD_OFFSET,
                        270 + PlanWriter.INTERVALS_OFFSET), sex, Locale.ITALIAN, SportType.HYROX));
    }

    /**
     * I due modelli di Hyrox vengono dal catalogo degli allenamenti (24/11, DA-FARE §108): prima erano scritti qui, la
     * simulazione con le stazioni senza metri e la corsa alla soglia per tutti. Ora la versione è quella del livello
     * dell'atleta, e la corsa va al passo di gara del suo tempo dichiarato. La prova confronta con la versione del file, e
     * non con i suoi numeri: quelli li corregge Davide.
     */
    @Test
    @DisplayName("i modelli di Hyrox dal catalogo: la versione del livello dell'atleta, la corsa al passo di gara del suo tempo")
    void theHyroxTemplatesComeFromTheCatalogue() {
        AthleteDiscipline.Level runs = new AthleteDiscipline.Level(null, 270, null, null, null);
        PlanBlocksForm race = hyrox(runs, new AthleteDiscipline.Level(2, null, null, null, null, null, 5100, null, null))
                .fill(ATHLETE, ScheduleTemplates.Template.HYROX_SIMULATION, Locale.ITALIAN);
        assertThat(race.getSport()).isEqualTo("HYROX");
        assertThat(race.getName()).isEqualTo("Simulazione Hyrox");
        assertThat(written(race.getBlocks())).as("1:25:00 è intermedio, e metà corsa su 8 km fa 5:19")
                .isEqualTo(fromTheFile("hyrox_full_simulation", app.myono.model.SkillLevel.INTERMEDIATE, 319));
        assertThat(race.getBlocks()).extracting(PlanBlocksForm.BlockRow::getStation).filteredOn(java.util.Objects::nonNull)
                .as("le otto stazioni, nell'ordine di gara").containsExactly("SKI_ERG", "SLED_PUSH", "SLED_PULL",
                        "BURPEE_BROAD_JUMP", "ROWING", "FARMERS_CARRY", "SANDBAG_LUNGES", "WALL_BALLS");
        assertThat(race.getBlocks()).flatExtracting(PlanBlocksForm.BlockRow::getSets)
                .extracting(PlanBlocksForm.SetRow::getTarget).as("la corsa al suo passo di gara").contains("5:19/km");

        PlanBlocksForm first = hyrox(runs, AthleteDiscipline.Level.NOTHING_DECLARED)
                .fill(ATHLETE, ScheduleTemplates.Template.HYROX_SIMULATION, Locale.ITALIAN);
        assertThat(written(first.getBlocks())).as("chi non ha detto niente: principiante, e 4:30 più 40 secondi")
                .isEqualTo(fromTheFile("hyrox_full_simulation", app.myono.model.SkillLevel.BEGINNER, 310))
                .isNotEqualTo(written(race.getBlocks()));

        PlanBlocksForm wallBalls = hyrox(runs, new AthleteDiscipline.Level(null, null, null, null, null, null, 4200, null,
                null)).fill(ATHLETE, ScheduleTemplates.Template.HYROX_STATIONS, Locale.ITALIAN);
        assertThat(written(wallBalls.getBlocks())).as("1:10:00 è avanzato, e fa 4:23 di corsa in gara")
                .isEqualTo(fromTheFile("hyrox_run_wall_balls", app.myono.model.SkillLevel.ADVANCED, 263));
        assertThat(wallBalls.getBlocks()).extracting(PlanBlocksForm.BlockRow::getStation).contains("WALL_BALLS");
    }

    /**
     * Davide, 24/11: <i>«wall balls e sotto 25 per 6 kg»</i>. Il peso di gara in chili è quello del sesso dell'atleta, letto
     * dal suo profilo; chi non l'ha detto legge «peso gara» (la prova qui sopra).
     */
    @Test
    @DisplayName("il peso di gara dei modelli di Hyrox è in chili, quelli del sesso dell'atleta")
    void theRaceWeightIsTheAthletes() {
        AthleteDiscipline.Level runs = new AthleteDiscipline.Level(null, 270, null, null, null);
        AthleteDiscipline.Level fast = new AthleteDiscipline.Level(null, null, null, null, null, null, 4200, null, null);
        PlanBlocksForm hers = hyrox(runs, fast, app.myono.model.Sex.FEMALE).fill(ATHLETE,
                ScheduleTemplates.Template.HYROX_STATIONS, Locale.ITALIAN);
        assertThat(written(hers.getBlocks()))
                .isEqualTo(fromTheFile("hyrox_run_wall_balls", app.myono.model.SkillLevel.ADVANCED, 263,
                        app.myono.model.Sex.FEMALE))
                .isNotEqualTo(fromTheFile("hyrox_run_wall_balls", app.myono.model.SkillLevel.ADVANCED, 263));
        // Dal 03/12 (V272) i chili sono nel loro campo, e il passo non dice più il peso di gara a parole.
        assertThat(hers.getBlocks()).filteredOn(row -> "WALL_BALLS".equals(row.getStation()))
                .flatExtracting(PlanBlocksForm.BlockRow::getSets).extracting(PlanBlocksForm.SetRow::getKg)
                .as("la palla da 4").isNotEmpty().containsOnly("4");
        assertThat(hers.getBlocks()).flatExtracting(PlanBlocksForm.BlockRow::getSets)
                .extracting(PlanBlocksForm.SetRow::getTarget).filteredOn(java.util.Objects::nonNull)
                .noneMatch(target -> target.contains("peso gara"));
    }

    @Test
    @DisplayName("il livello di Hyrox dal tempo: sotto 1:15:00 avanzato, sotto 1:40:00 intermedio; senza tempo, dagli anni")
    void theHyroxLevelComesFromTheTime() {
        assertThat(PlanWriter.hyroxLevel(4499, null, null)).isEqualTo(app.myono.model.SkillLevel.ADVANCED);
        assertThat(PlanWriter.hyroxLevel(4500, null, null)).isEqualTo(app.myono.model.SkillLevel.INTERMEDIATE);
        assertThat(PlanWriter.hyroxLevel(6000, null, 5)).isEqualTo(app.myono.model.SkillLevel.BEGINNER);
        assertThat(PlanWriter.hyroxLevel(5100, 1800, null)).as("l'intero prima del mezzo")
                .isEqualTo(app.myono.model.SkillLevel.INTERMEDIATE);
        assertThat(PlanWriter.hyroxLevel(null, 2100, null)).isEqualTo(app.myono.model.SkillLevel.ADVANCED);
        assertThat(PlanWriter.hyroxLevel(null, 2700, null)).isEqualTo(app.myono.model.SkillLevel.INTERMEDIATE);
        assertThat(PlanWriter.hyroxLevel(null, 3000, null)).isEqualTo(app.myono.model.SkillLevel.BEGINNER);
        assertThat(PlanWriter.hyroxLevel(null, null, 2)).as("senza un tempo, mai avanzato")
                .isEqualTo(app.myono.model.SkillLevel.INTERMEDIATE);
        assertThat(PlanWriter.hyroxLevel(null, null, 0)).isEqualTo(app.myono.model.SkillLevel.BEGINNER);
        assertThat(PlanWriter.hyroxLevel(null, null, null)).isEqualTo(app.myono.model.SkillLevel.BEGINNER);
    }

    @Test
    @DisplayName("le ripetute al passo dell'atleta: chilometro secco 4:30, ripetute a 4:40, lento a 6:05")
    void theIntervalsTakeTheAthletesPace() {
        PlanBlocksForm intervals = templates(270).fill(ATHLETE, ScheduleTemplates.Template.RUN_INTERVALS,
                Locale.ITALIAN);
        assertThat(intervals.getSport()).isEqualTo("RUNNING");
        assertThat(intervals.getBlocks()).extracting(block -> block.getSets().get(0).getTarget())
                .containsExactly("6:05/km", "4:40/km", "6:05/km");
        assertThat(intervals.getBlocks().get(1).getSets()).as("sei serie da mille").hasSize(6)
                .allSatisfy(set -> assertThat(set.getAmount()).isEqualTo("1000"));

        assertThat(templates(null).fill(ATHLETE, ScheduleTemplates.Template.RUN_INTERVALS, Locale.ITALIAN)
                .getBlocks().get(1).getSets().get(0).getTarget()).as("chi non l'ha detto: 5:00 al chilometro")
                .isEqualTo("5:10/km");
    }

    /**
     * Il passo del nuoto si dichiara sui 100 m dal 31/10 (V190, «Cosa alleni»), e il passo sul km del nuoto non c'e' piu':
     * i modelli lo leggevano da li', diviso dieci, e davano a tutti il ripiego di 2:00 (trovato rileggendo, 03/11).
     */
    @Test
    @DisplayName("il nuoto al passo dichiarato sui 100 m: 1:45, le serie a 1:40, il lento a 1:55")
    void theSwimTakesThePaceOverAHundred() {
        UserDisciplineRepository disciplines = mock(UserDisciplineRepository.class);
        when(disciplines.findFor(ATHLETE)).thenReturn(List.of(new AthleteDiscipline(SportType.SWIMMING, null, 3,
                new AthleteDiscipline.Level(null, null, null, null, null, 105, null, null, null))));
        ScheduleTemplates templates = withCatalogues(disciplines, null);

        assertThat(templates.fill(ATHLETE, ScheduleTemplates.Template.SWIM_PACE, Locale.ITALIAN).getBlocks().get(1)
                .getSets().get(0).getTarget()).isEqualTo("1:40/100m");
        assertThat(templates.fill(ATHLETE, ScheduleTemplates.Template.SWIM_EASY, Locale.ITALIAN).getBlocks().get(1)
                .getSets().get(0).getTarget()).isEqualTo("1:55/100m");
        assertThat(templates(null).fill(ATHLETE, ScheduleTemplates.Template.SWIM_PACE, Locale.ITALIAN).getBlocks()
                .get(1).getSets().get(0).getTarget()).as("chi non l'ha detto: 2:00 sui 100 m").isEqualTo("1:55/100m");
    }

    @Test
    @DisplayName("il fartlek (Luca, 09/10): a tempo, otto tratti svelti da due minuti al passo della soglia, due di corsa lenta fra uno e l'altro")
    void theFartlekRunsByTheClock() {
        PlanBlocksForm fartlek = templates(270).fill(ATHLETE, ScheduleTemplates.Template.RUN_FARTLEK, Locale.ITALIAN);
        assertThat(ScheduleTemplates.Template.of(SportType.RUNNING)).contains(ScheduleTemplates.Template.RUN_FARTLEK);
        assertThat(fartlek.getBlocks()).extracting(PlanBlocksForm.BlockRow::getKind)
                .containsExactly("WARMUP", "WORK", "COOLDOWN");
        PlanBlocksForm.BlockRow fast = fartlek.getBlocks().get(1);
        assertThat(fast.getSets()).hasSize(8);
        assertThat(fast.byTime()).as("a tempo, non a distanza").isTrue();
        assertThat(fast.getSets().get(0).getAmount()).isEqualTo("2:00");
        assertThat(fast.getSets().get(0).getRecovery()).isEqualTo("2:00");
        assertThat(fast.getSets().get(7).getRecovery()).as("dopo l'ultimo tratto, il defaticamento").isEmpty();
        assertThat(fast.getSets().get(0).getTarget()).as("4:30 secco, soglia a 4:55").isEqualTo("4:55/km");
    }

    /**
     * Chi ha detto il tempo di Hyrox ma non il passo di corsa (lotto 4, 24/11): il suo chilometro secco viene dal tempo -
     * la corsa di gara meno lo scarto dei piani - e da lì il lento, la soglia e le ripetute. Prima era il ripiego di 5:00
     * per tutti: a chi corre l'Hyrox a 4:30 la soglia usciva a 5:25, più lenta del passo di gara.
     */
    @Test
    @DisplayName("senza il passo di corsa, il chilometro secco viene dal tempo di Hyrox; senza niente, dal ripiego")
    void theFlatPaceComesFromTheHyroxTime() {
        AthleteDiscipline.Level unsaid = AthleteDiscipline.Level.NOTHING_DECLARED;
        AthleteDiscipline.Level fast = new AthleteDiscipline.Level(2, null, null, null, null, null, 4320, null, null);
        int race = PlanWriter.hyroxRunPace(4320, null);
        assertThat(race).as("1:12:00: metà del tempo sugli otto chilometri").isEqualTo(270);
        CatalogWorkout workout = new WorkoutCatalog(app.myono.TestJson.mapper(),
                new ExerciseCatalog(app.myono.TestJson.mapper())).find("hyrox_run_wall_balls").orElseThrow();
        java.util.function.Function<AthleteDiscipline.Level, PlanBlocksForm> card = hyrox -> hyrox(unsaid, hyrox).written(
                List.of(new AthleteDiscipline(SportType.RUNNING, null, 3, unsaid),
                        new AthleteDiscipline(SportType.HYROX, null, 3, hyrox)),
                null, SportType.HYROX, workout, Locale.ITALIAN);

        PlanBlocksForm known = card.apply(fast);
        assertThat(known.getName()).as("la scheda prende il nome dell'allenamento").isEqualTo(workout.nameIt());
        assertThat(known.getSport()).isEqualTo(SportType.HYROX.id());
        assertThat(known.getBlocks().get(0).getSets().get(0).getTarget()).as("il lento dal secco ricavato: 270 - 40")
                .isEqualTo(ScheduleTemplates.km(race - PlanWriter.HYROX_RUN_OVER_FLAT + PlanWriter.EASY_OFFSET));
        assertThat(card.apply(unsaid).getBlocks().get(0).getSets().get(0).getTarget()).as("senza niente, il ripiego")
                .isEqualTo(ScheduleTemplates.km(ScheduleTemplates.PACE_IF_UNSAID + PlanWriter.EASY_OFFSET));
        assertThat(ScheduleTemplates.flatPaceOf(List.of())).as("niente di detto: non si sa").isNull();
        assertThat(ScheduleTemplates.levelOf(List.of(new AthleteDiscipline(SportType.HYROX, null, 3, fast)),
                SportType.HYROX)).isEqualTo(app.myono.model.SkillLevel.ADVANCED);
        assertThat(ScheduleTemplates.levelOf(List.of(), SportType.CROSSFIT)).as("chi non l'ha detto comincia")
                .isEqualTo(app.myono.model.SkillLevel.BEGINNER);
    }

    @Test
    @DisplayName("ogni modello si salva com'e', in ogni sport che ne ha")
    void everyTemplateSaves() {
        TrainingPlanRepository repository = mock(TrainingPlanRepository.class);
        TrainingPlanService service = new TrainingPlanService(repository, new IdGenerator(), new RestPeriod(),
                mock(org.springframework.context.ApplicationEventPublisher.class),
                CatalogLinks.on(new ExerciseCatalog(app.myono.TestJson.mapper())), CatalogLinks.NO_SWAPS,
                CatalogLinks.NO_HISTORY,
                org.mockito.Mockito.mock(app.myono.repository.MacroCycleDayRepository.class));
        ScheduleTemplates templates = templates(300);
        for (ScheduleTemplates.Template template : ScheduleTemplates.Template.values()) {
            PlanBlocksForm form = templates.fill(ATHLETE, template, Locale.ITALIAN);
            TrainingPlanService.BlocksCreated created = service.createBlocks(ATHLETE, form, null);
            assertThat(created.refusal()).as(template.name()).isNull();
            assertThat(form.getBlocks()).as(template.name()).isNotEmpty().hasSizeLessThanOrEqualTo(
                    app.myono.model.TrainingPlan.MOST_BLOCKS);
        }
        assertThat(ScheduleTemplates.find(SportType.RUNNING, "run_long")).isEqualTo(
                ScheduleTemplates.Template.RUN_LONG);
        assertThat(ScheduleTemplates.find(SportType.SWIMMING, "run_long")).as("un modello di un altro sport").isNull();
        assertThat(ScheduleTemplates.find(SportType.RUNNING, null)).isNull();
    }
}
