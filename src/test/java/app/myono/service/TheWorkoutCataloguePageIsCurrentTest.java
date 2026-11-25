package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import app.myono.dto.BlockFields;
import app.myono.dto.CatalogWorkout;
import app.myono.dto.CatalogWorkout.Part;
import app.myono.dto.CatalogWorkout.Step;
import app.myono.dto.CatalogWorkout.Version;
import app.myono.model.GymPlace;
import app.myono.model.HyroxStation;
import app.myono.model.Sex;
import app.myono.model.SkillLevel;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;

/**
 * {@code docs/prodotto/CATALOGO-ALLENAMENTI.md} è il catalogo degli allenamenti, scritto da qui (24/11, DA-FARE §108).
 *
 * <p><b>Perché.</b> Gli allenamenti li rivede Davide, che decide le regole di allenamento, e li rivede leggendo: una
 * pagina scritta a mano accanto a un file JSON invecchia al primo numero corretto in uno solo dei due. Questa prova scrive
 * la pagina dal file, la confronta con quella del repository, e quando non è uguale lascia quella giusta in
 * {@code target/catalogo-allenamenti.txt}: si copia, e il commit porta il file e la sua pagina insieme.
 */
class TheWorkoutCataloguePageIsCurrentTest {

    private static final Path PAGE = Path.of("docs/prodotto/CATALOGO-ALLENAMENTI.md");
    private static final Path FRESH = Path.of("target/catalogo-allenamenti.txt");

    private static final ExerciseCatalog EXERCISES = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final WorkoutCatalog CATALOG = new WorkoutCatalog(app.myono.TestJson.mapper(), EXERCISES);
    private static final ReloadableResourceBundleMessageSource STATIONS = messages();
    private static final WorkoutBlocks BLOCKS = new WorkoutBlocks(EXERCISES, STATIONS);

    private static final Map<SkillLevel, String> LEVELS = Map.of(SkillLevel.BEGINNER, "Principiante",
            SkillLevel.INTERMEDIATE, "Intermedio", SkillLevel.ADVANCED, "Avanzato");
    private static final Map<CatalogWorkout.Format, String> FORMATS = Map.of(
            CatalogWorkout.Format.SIMULATION, "simulazione", CatalogWorkout.Format.ROUNDS, "a giri",
            CatalogWorkout.Format.INTERVALS, "ripetute", CatalogWorkout.Format.CONTINUOUS, "continuo",
            CatalogWorkout.Format.AMRAP, "AMRAP", CatalogWorkout.Format.EMOM, "EMOM");
    private static final Map<CatalogWorkout.Stimulus, String> STIMULI = Map.of(
            CatalogWorkout.Stimulus.RACE_PACE, "ritmo gara", CatalogWorkout.Stimulus.THRESHOLD, "soglia",
            CatalogWorkout.Stimulus.AEROBIC, "aerobico", CatalogWorkout.Stimulus.STRENGTH_ENDURANCE, "forza resistente");
    private static final Map<CatalogWorkout.Pace, String> PACES = Map.of(
            CatalogWorkout.Pace.EASY, "lenta", CatalogWorkout.Pace.RACE, "al passo di gara",
            CatalogWorkout.Pace.THRESHOLD, "alla soglia", CatalogWorkout.Pace.FAST, "al passo delle ripetute");
    private static final Map<Kind, String> KINDS = Map.of(Kind.WARMUP, "Riscaldamento", Kind.WORK, "Lavoro",
            Kind.COOLDOWN, "Defaticamento");
    private static final Map<GymPlace, String> PLACES = Map.of(GymPlace.FULL_GYM, "palestra completa",
            GymPlace.BASIC_GYM, "palestra piccola", GymPlace.HOME_DUMBBELLS, "casa con i manubri",
            GymPlace.BODYWEIGHT, "ovunque");
    private static final Map<SportType, String> SPORTS = Map.of(SportType.HYROX, "Hyrox", SportType.CROSSFIT, "CrossFit",
            SportType.OCR, "OCR");

    private static ReloadableResourceBundleMessageSource messages() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("file:" + Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    @Test
    @DisplayName("la pagina del catalogo degli allenamenti è quella che il file scrive")
    void thePageIsTheFile() throws IOException {
        String fresh = page();
        String written = Files.exists(PAGE) ? Files.readString(PAGE, StandardCharsets.UTF_8).replace("\r\n", "\n") : "";
        if (!fresh.equals(written)) {
            Files.createDirectories(FRESH.getParent());
            Files.writeString(FRESH, fresh, StandardCharsets.UTF_8);
        }
        assertThat(written).as(PAGE + " non è più il catalogo: la pagina giusta è in " + FRESH + ", da copiare")
                .isEqualTo(fresh);
    }

    private static String page() {
        StringBuilder page = new StringBuilder();
        page.append("# Il catalogo degli allenamenti\n\n");
        page.append("Gli allenamenti di Hyrox e di CrossFit (poi OCR), ognuno in tre versioni, una per livello. Ne vengono i\n");
        page.append("modelli di «Nuovo circuito» e le sedute di Hyrox e di CrossFit di un piano, che Java sceglie per lo stimolo\n");
        page.append("del giorno e a giro (`docs/lavoro/DA-FARE.md` §108). **Questa pagina è scritta dal file**\n");
        page.append("`src/main/resources/catalogo/allenamenti.json` (`TheWorkoutCataloguePageIsCurrentTest`): non si corregge\n");
        page.append("qui. Si corregge il file, la prova lascia la pagina giusta in `target/catalogo-allenamenti.txt`, e si copia.\n\n");
        page.append("**Le regole di allenamento le decide Davide.** Gli allenamenti sono stati scritti su delega, dai\n");
        page.append("formati della gara, dagli allenamenti di riferimento del CrossFit e dalla letteratura. Quelli di Hyrox del\n");
        page.append("lotto 1 Davide li ha approvati il 24/11 («Il catalogo di allenamenti va bene»); **quelli di CrossFit e i tre\n");
        page.append("di Hyrox a tempo (AMRAP, EMOM) sono del lotto 2 e aspettano la sua rilettura**, carichi compresi. Per\n");
        page.append("ognuno si può sempre dire «cambia questi numeri», «toglilo», o darne uno nuovo.\n\n");
        page.append("**Come si legge.** La corsa ha il passo dell'atleta: *lenta*, *al passo di gara* (dal tempo di Hyrox\n");
        page.append("dichiarato, o dal chilometro secco), *alla soglia*, *al passo delle ripetute*. Una stazione ha lo sforzo: per\n");
        page.append("quelle con un peso *leggero*, *peso gara*, *pesante*; per gli ergometri e i burpee *facile*,\n");
        page.append("*ritmo gara*, *forte*. **Il peso di gara l'atleta lo legge in chili**, quelli della categoria Open\n");
        page.append("per il suo sesso (la tabella qui sotto; «25 × 6 kg» sono 25 wall ball con la palla da 6); chi il sesso\n");
        page.append("non l'ha detto legge «peso gara». **Leggero è due terzi del peso di gara, pesante il 110%**, arrotondati al\n");
        page.append("chilo (Luca, 25/11), e anche loro l'atleta li legge in chili; senza il sesso restano parole.\n");
        page.append("**Nel CrossFit i chili li dice il file**, per le donne e per gli uomini («29/43 kg»): l'atleta legge i\n");
        page.append("suoi. Un movimento a corpo libero si conta e basta («10 rip.»). Chi non ha ancora un movimento trova nella sua\n");
        page.append("versione quello più facile (il rematore inverso al posto delle trazioni). Il livello di CrossFit è quello\n");
        page.append("detto in «Cosa alleni»; chi non l'ha detto prende la versione del principiante.\n");
        page.append("**Al posto delle stazioni che mancano** (25/11): gli allenamenti di Hyrox per chi non si allena in una\n");
        page.append("palestra completa - senza slitta, SkiErg e vogatore - con esercizi che non sono stazioni (gli affondi con i\n");
        page.append("manubri al posto della spinta). Il piano li dà solo a chi ha detto dove si allena, e a lui al posto di quelli\n");
        page.append("che non può fare.\n");
        page.append("**AMRAP** è «più giri possibile» nel tempo dato; **EMOM** è un compito all'inizio di ogni finestra di tempo\n");
        page.append("(«ogni 1:00»), e il recupero è quello che resta della finestra.\n");
        page.append("La durata è una stima. Il livello di Hyrox viene dal miglior tempo dichiarato: sotto ")
                .append(BlockFields.clock(PlanWriter.HYROX_ADVANCED_UNDER_S)).append(" avanzato, sotto ")
                .append(BlockFields.clock(PlanWriter.HYROX_INTERMEDIATE_UNDER_S)).append("\nintermedio (")
                .append(BlockFields.clock(PlanWriter.HYROX_HALF_ADVANCED_UNDER_S)).append(" e ")
                .append(BlockFields.clock(PlanWriter.HYROX_HALF_INTERMEDIATE_UNDER_S))
                .append(" sul mezzo); senza un tempo, intermedio da un anno di allenamento in su.\n\n");
        page.append("| Stazione (Open) | Donne: leggero · gara · pesante | Uomini: leggero · gara · pesante |\n|---|---|---|\n");
        for (HyroxStation station : HyroxStation.values()) {
            if (WorkoutBlocks.raceKg(station, Sex.MALE) != null) {
                page.append("| ").append(STATIONS.getMessage("programme.station." + station.messageSuffix(), null,
                        Locale.ITALIAN)).append(" | ").append(threeOf(station, Sex.FEMALE)).append(" | ")
                        .append(threeOf(station, Sex.MALE)).append(" |\n");
            }
        }
        page.append('\n');

        for (SportType sport : List.of(SportType.HYROX, SportType.CROSSFIT, SportType.OCR)) {
            List<CatalogWorkout> ofSport = CATALOG.all().stream().filter(one -> one.sports().contains(sport)).toList();
            if (ofSport.isEmpty()) {
                continue;
            }
            page.append("## ").append(SPORTS.get(sport)).append(" — ").append(ofSport.size()).append(" allenamenti\n\n");
            page.append("| Allenamento | Forma | Stimolo | Durata (P · I · A) | Dove |\n|---|---|---|---|---|\n");
            for (CatalogWorkout workout : ofSport) {
                page.append("| ").append(workout.nameIt()).append(" | ").append(FORMATS.get(workout.format())).append(" | ")
                        .append(STIMULI.get(workout.stimulus())).append(" | ")
                        .append(List.of(SkillLevel.values()).stream()
                                .map(level -> workout.versions().get(level).minutes() + "′")
                                .collect(Collectors.joining(" · ")))
                        .append(" | ").append(PLACES.get(placeOf(workout))).append(" |\n");
            }
            page.append('\n');
            for (CatalogWorkout workout : ofSport) {
                page.append("### ").append(workout.nameIt()).append("\n\n");
                page.append('`').append(workout.id()).append("` · ").append(FORMATS.get(workout.format())).append(" · ")
                        .append(STIMULI.get(workout.stimulus())).append(" · in inglese «").append(workout.nameEn())
                        .append("»").append(workout.standIn() ? " · **al posto delle stazioni che mancano**" : "")
                        .append("\n\n");
                page.append("> ").append(workout.whyIt()).append("\n\n");
                for (SkillLevel level : SkillLevel.values()) {
                    Version version = workout.versions().get(level);
                    page.append("**").append(LEVELS.get(level)).append("** · circa ").append(version.minutes())
                            .append("′\n\n");
                    for (Part part : version.parts()) {
                        page.append("- ").append(line(part)).append('\n');
                    }
                    page.append('\n');
                }
            }
        }
        return page.toString();
    }

    /**
     * «Lavoro, 4 giri con 1:00 di recupero: 1000 m di corsa al passo di gara → Wall ball (25 × peso gara)»; un lavoro a
     * tempo dice il suo: «più giri possibile in 12:00», «ogni 1:00 per 10:00».
     */
    private static String line(Part part) {
        String steps = part.steps().stream().map(TheWorkoutCataloguePageIsCurrentTest::step)
                .collect(Collectors.joining(" → "));
        if (part.amrapS() != null) {
            return KINDS.get(part.kind()) + ", più giri possibile in " + BlockFields.clock(part.amrapS()) + ": " + steps;
        }
        if (part.everyS() != null) {
            return KINDS.get(part.kind()) + ", ogni " + BlockFields.clock(part.everyS()) + " per "
                    + BlockFields.clock(part.everyS() * part.rounds() * part.steps().size()) + ": " + steps;
        }
        if (part.rounds() == 1) {
            return KINDS.get(part.kind()) + ": " + steps;
        }
        String rest = part.restS() == null ? "senza recupero" : "con " + BlockFields.clock(part.restS()) + " di recupero";
        return part.steps().size() == 1
                ? KINDS.get(part.kind()) + ": " + part.rounds() + " × " + steps + ", " + rest
                : KINDS.get(part.kind()) + ", " + part.rounds() + " giri " + rest + ": " + steps;
    }

    private static String step(Step step) {
        if (step.isRun()) {
            return step.run() + " m di corsa " + PACES.get(step.pace());
        }
        String name = EXERCISES.find(step.exercise()).orElseThrow().nameIt();
        String measure = step.metres() != null ? " " + step.metres() + " m"
                : step.seconds() != null ? " " + BlockFields.clock(step.seconds()) : "";
        return name + measure + " (" + BLOCKS.target(step, null, Locale.ITALIAN) + ")";
    }

    /** «68 · 102 · 112 kg»: leggero, di gara e pesante di una stazione. */
    private static String threeOf(HyroxStation station, Sex sex) {
        return java.util.stream.Stream.of(CatalogWorkout.Effort.EASY, CatalogWorkout.Effort.RACE, CatalogWorkout.Effort.HARD)
                .map(effort -> WorkoutBlocks.raceKg(station, sex, effort)).collect(Collectors.joining(" · "));
    }

    /** Il luogo più ricco che un suo esercizio chiede: una slitta vuole la palestra completa, la sola corsa niente. */
    private static GymPlace placeOf(CatalogWorkout workout) {
        GymPlace place = GymPlace.BODYWEIGHT;
        for (Version version : workout.versions().values()) {
            for (Part part : version.parts()) {
                for (Step step : part.steps()) {
                    if (!step.isRun()) {
                        GymPlace needs = EXERCISES.find(step.exercise()).orElseThrow().minPlace();
                        place = needs.ordinal() < place.ordinal() ? needs : place;
                    }
                }
            }
        }
        return place;
    }
}
