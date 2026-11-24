package app.myono.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;

import app.myono.dto.BlockFields;
import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogWorkout;
import app.myono.dto.CatalogWorkout.Format;
import app.myono.dto.CatalogWorkout.Part;
import app.myono.dto.CatalogWorkout.Step;
import app.myono.dto.CatalogWorkout.Version;
import app.myono.dto.TextLimits;
import app.myono.model.HyroxStation;
import app.myono.model.SkillLevel;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock;

/**
 * Il catalogo degli allenamenti di Hyrox, CrossFit e OCR, in memoria (24/11, DA-FARE §104, lotto 1): il gemello di
 * {@link ExerciseCatalog}, per le sedute che non si compongono un esercizio alla volta.
 *
 * <p><b>Perché esiste.</b> Davide, 24/11: <i>«un database di schede sensate da cui attingere»</i>. Per questi sport il
 * piano scrive una riga generica («Circuito · 25' a ritmo costante») e «Nuovo circuito» aveva due modelli scritti nel
 * codice. Qui c'è l'elenco degli allenamenti, ognuno in tre versioni per livello, con i movimenti presi dal catalogo
 * degli esercizi. Oggi ne vengono i due modelli di Hyrox di «Nuovo circuito» ({@link ScheduleTemplates}); il piano che
 * sceglie da qui al posto della riga generica è il lotto 4, ancora da fare.
 *
 * <p><b>Da dove.</b> {@code src/main/resources/catalogo/allenamenti.json}, l'unica sorgente, letta all'avvio; niente nel
 * database. La pagina che Davide rilegge, {@code docs/prodotto/CATALOGO-ALLENAMENTI.md}, è scritta da questo file, e una prova
 * la tiene uguale.
 *
 * <p><b>Il file si controlla qui</b>, e se è sbagliato l'applicazione non parte, come con una migrazione sbagliata e come
 * il catalogo degli esercizi: per questo {@code TheWorkoutCatalogTest} lo legge prima di ogni push. Le regole sono quelle
 * che fanno di ogni versione una scheda che si salva: un esercizio che c'è nel catalogo, una misura sola per passo, e al
 * più i blocchi che una scheda tiene.
 */
@Component
public final class WorkoutCatalog {

    /** Dove sta il catalogo, nel jar. */
    static final String RESOURCE = "/catalogo/allenamenti.json";

    /** La forma di un id: minuscole, cifre e trattino basso. È la chiave stabile con cui il codice nomina un allenamento. */
    static final Pattern ID = Pattern.compile("[a-z0-9_]{1,60}");

    /** Quanto è lunga al più la frase che dice a cosa serve. */
    static final int WHY_LENGTH = 300;

    /** Quanto dura una seduta, al meno e al più: fuori di qui la stima è un errore di battitura. */
    static final int LEAST_MINUTES = 15;
    static final int MOST_MINUTES = 150;

    /**
     * Le stazioni di Hyrox come esercizi del catalogo. Una scheda a blocchi nomina una stazione, non un esercizio (V149):
     * finché è così, un allenamento di Hyrox usa la corsa e questi otto, e nient'altro.
     */
    static final Map<String, HyroxStation> STATIONS = Map.of(
            "own_skierg", HyroxStation.SKI_ERG,
            "Sled_Push", HyroxStation.SLED_PUSH,
            "own_sled_pull", HyroxStation.SLED_PULL,
            "own_burpee_broad_jump", HyroxStation.BURPEE_BROAD_JUMP,
            "Rowing_Stationary", HyroxStation.ROWING,
            "Farmers_Walk", HyroxStation.FARMERS_CARRY,
            "own_sandbag_lunge", HyroxStation.SANDBAG_LUNGES,
            "own_wall_ball", HyroxStation.WALL_BALLS);

    /** Il file: da dove vengono gli allenamenti, e gli allenamenti. */
    private record Source(Map<String, String> source, List<CatalogWorkout> workouts) {
    }

    private final List<CatalogWorkout> all;
    private final Map<String, CatalogWorkout> byId;

    /** Il catalogo dell'applicazione, dal file nel jar. */
    @Autowired
    public WorkoutCatalog(ObjectMapper json, ExerciseCatalog exercises) {
        this(read(json), exercises);
    }

    private WorkoutCatalog(List<CatalogWorkout> workouts, ExerciseCatalog exercises) {
        this.all = List.copyOf(workouts);
        Map<String, CatalogWorkout> ids = new LinkedHashMap<>();
        for (CatalogWorkout workout : all) {
            check(workout, exercises);
            if (ids.put(workout.id(), workout) != null) {
                throw new IllegalStateException("allenamenti: id doppio " + workout.id());
            }
        }
        this.byId = Map.copyOf(ids);
    }

    /** Un catalogo da queste righe: per le prove, senza file. */
    static WorkoutCatalog of(List<CatalogWorkout> workouts, ExerciseCatalog exercises) {
        return new WorkoutCatalog(workouts, exercises);
    }

    private static List<CatalogWorkout> read(ObjectMapper json) {
        try (InputStream in = WorkoutCatalog.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("allenamenti: manca " + RESOURCE);
            }
            // Un campo che il record non conosce è un errore, come nel catalogo degli esercizi: «rest» al posto di «restS»
            // non deve diventare un recupero che manca senza che niente lo dica.
            Source file = json.readerFor(Source.class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValue(in);
            return file.workouts() == null ? List.of() : file.workouts();
        } catch (IOException unreadable) {
            throw new IllegalStateException("allenamenti: " + RESOURCE + " non si legge", unreadable);
        }
    }

    /** Tutti gli allenamenti, nell'ordine del file. */
    public List<CatalogWorkout> all() {
        return all;
    }

    /** L'allenamento con questo id. */
    public Optional<CatalogWorkout> find(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(byId.get(id));
    }

    /** La stazione di Hyrox di un esercizio del catalogo, o null se non è una stazione. */
    public static HyroxStation stationOf(String exerciseId) {
        return exerciseId == null ? null : STATIONS.get(exerciseId);
    }

    /**
     * Quanti blocchi fa una versione in una scheda: un passo solo ripetuto è un blocco con le sue serie, più passi a giri
     * sono un blocco per passo e per giro. È il conto di {@link WorkoutBlocks}, che la scrive.
     */
    static int blocksOf(Version version) {
        int blocks = 0;
        for (Part part : version.parts()) {
            blocks += part.steps().size() == 1 ? 1 : part.steps().size() * part.rounds();
        }
        return blocks;
    }

    // ---------------------------------------------------------------- le regole del file

    private static void check(CatalogWorkout workout, ExerciseCatalog exercises) {
        String id = workout.id();
        require(id != null && ID.matcher(id).matches(), id, "l'id non ha la forma giusta");
        require(named(workout.nameIt()) && named(workout.nameEn()), id, "manca un nome, o è troppo lungo");
        require(said(workout.whyIt()) && said(workout.whyEn()), id, "manca il perché, o è troppo lungo");
        require(!workout.sports().isEmpty(), id, "nessuna disciplina");
        require(workout.format() != null && workout.stimulus() != null, id, "manca la forma o lo stimolo");
        require(workout.versions().keySet().equals(EnumSet.allOf(SkillLevel.class)), id,
                "le versioni sono tre, una per livello");
        workout.versions().forEach((level, version) -> check(workout, level, version, exercises));
    }

    /**
     * Una versione. Una versione, una parte o un passo nulli non arrivano qui: i record del catalogo copiano le loro
     * collezioni ({@code List.copyOf}, {@code Map.copyOf}), che un null lo rifiutano mentre il file si legge.
     */
    private static void check(CatalogWorkout workout, SkillLevel level, Version version, ExerciseCatalog exercises) {
        String where = workout.id() + " " + level;
        require(version.minutes() >= LEAST_MINUTES && version.minutes() <= MOST_MINUTES, where,
                "la durata è fuori misura");
        require(!version.parts().isEmpty(), where, "nessuna parte");
        boolean works = false;
        HyroxStation last = null;
        for (Part part : version.parts()) {
            require(part.kind() != null && TrainingPlanBlock.Kind.CHOSEN.contains(part.kind()), where,
                    "una parte è riscaldamento, lavoro o defaticamento");
            require(part.rounds() >= 1 && part.rounds() <= TrainingPlanBlock.MOST_SETS, where, "i giri sono fuori misura");
            require(part.restS() == null
                    || (part.rounds() > 1 && part.restS() >= 1 && part.restS() <= BlockFields.MOST_RECOVERY), where,
                    "il recupero è fra i giri: vuole più di un giro, e sta nella misura");
            require(!part.steps().isEmpty(), where, "una parte senza passi");
            boolean work = part.kind() == TrainingPlanBlock.Kind.WORK;
            works |= work;
            require(work || part.rounds() == 1, where, "riscaldamento e defaticamento non hanno giri");
            for (Step step : part.steps()) {
                check(workout, where, step, exercises);
            }
            if (work) {
                last = shaped(workout.format(), where, part, last);
            }
        }
        require(works, where, "nessun lavoro");
        require(workout.format() != Format.ROUNDS || version.parts().stream().anyMatch(
                part -> part.kind() == TrainingPlanBlock.Kind.WORK && part.rounds() > 1 && part.steps().size() > 1),
                where, "a giri vuole un lavoro di più passi ripetuto");
        require(blocksOf(version) <= TrainingPlan.MOST_BLOCKS, where,
                "più blocchi di quanti una scheda ne tiene: " + blocksOf(version));
    }

    /**
     * La forma di un lavoro: le ripetute sono un passo solo ripetuto, un lavoro continuo e una simulazione non hanno giri,
     * e una simulazione incontra le stazioni nell'ordine di gara ({@link HyroxStation}: l'ordine è il dato).
     *
     * @param last l'ultima stazione incontrata nei lavori di prima, o null
     * @return l'ultima stazione dopo questo lavoro
     */
    private static HyroxStation shaped(Format format, String where, Part part, HyroxStation last) {
        switch (format) {
            case INTERVALS -> require(part.steps().size() == 1 && part.rounds() > 1, where,
                    "le ripetute sono un passo solo, ripetuto");
            case CONTINUOUS -> require(part.rounds() == 1, where, "un lavoro continuo non ha giri");
            case SIMULATION -> {
                require(part.rounds() == 1, where, "una simulazione non ha giri");
                for (Step step : part.steps()) {
                    HyroxStation station = step.isRun() ? null : stationOf(step.exercise());
                    if (station != null) {
                        require(last == null || station.ordinal() > last.ordinal(), where,
                                "una simulazione incontra le stazioni nell'ordine di gara");
                        last = station;
                    }
                }
            }
            case ROUNDS -> {
                // La regola dei giri vale per la versione intera, non per ogni lavoro: la controlla chi chiama.
            }
        }
        return last;
    }

    private static void check(CatalogWorkout workout, String where, Step step, ExerciseCatalog exercises) {
        if (step.isRun()) {
            require(step.exercise() == null && step.metres() == null && step.seconds() == null && step.reps() == null
                    && step.effort() == null, where, "un tratto di corsa ha solo i metri e il passo");
            require(step.run() >= 1 && step.run() <= BlockFields.MOST_METRES && step.pace() != null, where,
                    "un tratto di corsa vuole i metri e il passo");
            return;
        }
        require(step.pace() == null && step.effort() != null, where, "un esercizio ha lo sforzo, non il passo");
        CatalogExercise exercise = exercises.find(step.exercise()).orElse(null);
        require(exercise != null && !exercise.retired(), where, "l'esercizio non è nel catalogo: " + step.exercise());
        int measures = (step.metres() != null ? 1 : 0) + (step.seconds() != null ? 1 : 0) + (step.reps() != null ? 1 : 0);
        require(measures == 1, where, "un esercizio ha una misura sola: metri, secondi o ripetizioni");
        require(step.metres() == null || (step.metres() >= 1 && step.metres() <= BlockFields.MOST_METRES), where,
                "i metri sono fuori misura");
        require(step.seconds() == null || (step.seconds() >= 1 && step.seconds() <= BlockFields.MOST_SECONDS), where,
                "i secondi sono fuori misura");
        require(step.reps() == null || (step.reps() >= 1 && step.reps() <= 999), where,
                "le ripetizioni sono fuori misura");
        // Finché un blocco nomina solo una stazione (vedi STATIONS), un allenamento che è anche di Hyrox usa quelle.
        require(!workout.sports().contains(SportType.HYROX) || stationOf(step.exercise()) != null, where,
                "in un allenamento di Hyrox un esercizio è una delle otto stazioni: " + step.exercise());
    }

    private static boolean named(String name) {
        return name != null && !name.isBlank() && name.length() <= TextLimits.PLAN_NAME;
    }

    private static boolean said(String why) {
        return why != null && !why.isBlank() && why.length() <= WHY_LENGTH;
    }

    /** Il rifiuto di una riga: dove, e cosa non va. È la frase che il registro mostra se l'applicazione non parte. */
    private static void require(boolean holds, String where, String what) {
        if (!holds) {
            throw new IllegalStateException("allenamenti: " + where + ": " + what);
        }
    }
}
