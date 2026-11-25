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
 * degli esercizi. Ne vengono i modelli di Hyrox e di CrossFit di «Nuovo circuito» ({@link ScheduleTemplates}) e, dal lotto
 * 4, le sedute di un piano al posto della riga generica ({@link CatalogSessions}, {@link CatalogCards}).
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

    /** Un «più giri possibile» dura da un minuto a un'ora; la finestra di un EMOM va da trenta secondi a dieci minuti. */
    static final int LEAST_TIMED = 60;
    static final int MOST_TIMED = 3600;
    static final int LEAST_WINDOW = 30;
    static final int MOST_WINDOW = 600;

    /** Il carico più pesante che un passo può dire, in chili: oltre è un errore di battitura. */
    static final java.math.BigDecimal MOST_KG = java.math.BigDecimal.valueOf(300);

    /**
     * Le stazioni di Hyrox come esercizi del catalogo. Una scheda di Hyrox nomina una stazione (V149) o, dal 25/11, un altro
     * esercizio (V251): questi otto diventano la stazione, gli altri restano l'esercizio - il sostituto della slitta di chi
     * non ce l'ha.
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
    /** Il luogo che ogni allenamento chiede ({@link #placeOf}), calcolato all'avvio dal catalogo degli esercizi. */
    private final Map<String, app.myono.model.GymPlace> places;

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
        Map<String, app.myono.model.GymPlace> needs = new LinkedHashMap<>();
        for (CatalogWorkout workout : all) {
            app.myono.model.GymPlace place = app.myono.model.GymPlace.BODYWEIGHT;
            for (Version version : workout.versions().values()) {
                for (Part part : version.parts()) {
                    for (Step step : part.steps()) {
                        if (!step.isRun()) {
                            app.myono.model.GymPlace asks = exercises.find(step.exercise()).orElseThrow().minPlace();
                            place = asks.ordinal() < place.ordinal() ? asks : place;
                        }
                    }
                }
            }
            needs.put(workout.id(), place);
        }
        this.places = Map.copyOf(needs);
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
     * sono un blocco per passo e per giro, e un «più giri possibile» è il blocco che dice il tempo più uno per passo. È il
     * conto di {@link WorkoutBlocks}, che la scrive.
     */
    static int blocksOf(Version version) {
        int blocks = 0;
        for (Part part : version.parts()) {
            blocks += part.amrapS() != null ? part.steps().size() + 1
                    : part.steps().size() == 1 ? 1 : part.steps().size() * part.rounds();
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
        require(!workout.standIn() || workout.sports().equals(List.of(SportType.HYROX)), id,
                "un allenamento al posto delle stazioni che mancano è solo di Hyrox");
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
            timed(workout.format(), where, part, work);
            for (Step step : part.steps()) {
                check(workout, where, step, exercises);
            }
            if (work) {
                last = shaped(workout.format(), where, part, last);
            }
        }
        require(works, where, "nessun lavoro");
        require(workout.format() != Format.AMRAP
                || version.parts().stream().anyMatch(part -> part.amrapS() != null), where,
                "un AMRAP vuole un lavoro con il suo tempo (amrapS)");
        require(workout.format() != Format.EMOM
                || version.parts().stream().anyMatch(part -> part.everyS() != null), where,
                "un EMOM vuole un lavoro con la sua finestra (everyS)");
        require(workout.format() != Format.ROUNDS || version.parts().stream().anyMatch(
                part -> part.kind() == TrainingPlanBlock.Kind.WORK && part.rounds() > 1 && part.steps().size() > 1),
                where, "a giri vuole un lavoro di più passi ripetuto");
        require(blocksOf(version) <= TrainingPlan.MOST_BLOCKS, where,
                "più blocchi di quanti una scheda ne tiene: " + blocksOf(version));
    }

    /**
     * Un lavoro a tempo (lotto 2): «più giri possibile in dodici minuti» ({@code amrapS}) non ha giri contati né recupero,
     * e sta solo in un AMRAP; «ogni minuto» ({@code everyS}) non ha recupero - è il resto della finestra - né corsa né
     * passi a secondi, perché il tempo del blocco è la finestra, e sta solo in un EMOM. Mai tutti e due.
     */
    private static void timed(Format format, String where, Part part, boolean work) {
        if (part.amrapS() == null && part.everyS() == null) {
            return;
        }
        require(work && (part.amrapS() == null || part.everyS() == null), where,
                "solo un lavoro è a tempo, e in un modo solo: amrapS o everyS");
        require(part.restS() == null, where, "un lavoro a tempo non ha un recupero fra i giri");
        if (part.amrapS() != null) {
            require(format == Format.AMRAP, where, "amrapS sta solo in un AMRAP");
            require(part.rounds() == 1, where, "un AMRAP non ha giri contati");
            require(part.amrapS() >= LEAST_TIMED && part.amrapS() <= MOST_TIMED
                    && part.amrapS() % 60 == 0, where, "il tempo di un AMRAP è in minuti interi, da uno a sessanta");
            return;
        }
        require(format == Format.EMOM, where, "everyS sta solo in un EMOM");
        require(part.everyS() >= LEAST_WINDOW && part.everyS() <= MOST_WINDOW, where,
                "la finestra di un EMOM va da trenta secondi a dieci minuti");
        for (Step step : part.steps()) {
            require(!step.isRun() && step.seconds() == null, where,
                    "in un EMOM un passo è un esercizio a ripetizioni o a metri: il tempo è la finestra");
        }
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
            case ROUNDS, AMRAP, EMOM -> {
                // La regola dei giri vale per la versione intera, non per ogni lavoro: la controlla chi chiama. E così
                // quelle di un AMRAP e di un EMOM, che accanto al lavoro a tempo possono averne uno che non lo è.
            }
        }
        return last;
    }

    private static void check(CatalogWorkout workout, String where, Step step, ExerciseCatalog exercises) {
        if (step.isRun()) {
            require(step.exercise() == null && step.metres() == null && step.seconds() == null && step.reps() == null
                    && step.effort() == null && step.kg() == null, where, "un tratto di corsa ha solo i metri e il passo");
            // Il passo di gara è la corsa dentro l'Hyrox: fuori di lì non c'è una gara da cui prenderlo.
            require(step.pace() != CatalogWorkout.Pace.RACE || workout.sports().contains(SportType.HYROX), where,
                    "il passo di gara è solo di un allenamento di Hyrox");
            require(step.run() >= 1 && step.run() <= BlockFields.MOST_METRES && step.pace() != null, where,
                    "un tratto di corsa vuole i metri e il passo");
            return;
        }
        boolean hyrox = workout.sports().contains(SportType.HYROX);
        require(step.pace() == null, where, "un esercizio ha lo sforzo, non il passo");
        require(step.effort() == null || step.kg() == null, where,
                "quanto forte si dice in un modo solo: lo sforzo a parole o i chili");
        // «Ritmo gara» e «peso gara» sono parole dell'Hyrox, come il passo di gara della corsa: un WOD non ha una gara.
        require(hyrox || step.effort() != CatalogWorkout.Effort.RACE, where,
                "lo sforzo di gara è solo di un allenamento di Hyrox");
        boolean station = stationOf(step.exercise()) != null;
        // Fuori dall'Hyrox una stazione con un peso - il sacco, la palla, i manubri del trasporto - dice i suoi chili: lo
        // sforzo a parole prenderebbe i chili Open della gara di Hyrox (WorkoutBlocks.raceKg), che lì non c'entrano.
        require(hyrox || !station || step.kg() != null
                || WorkoutBlocks.raceKg(stationOf(step.exercise()), app.myono.model.Sex.MALE) == null, where,
                "fuori dall'Hyrox una stazione con un peso dice i suoi chili");
        require(!hyrox || !station || (step.effort() != null && step.kg() == null), where,
                "una stazione di Hyrox ha lo sforzo: i chili di gara li mette la tabella");
        require(step.kg() == null || (step.kg().size() == 2 && step.kg().stream().allMatch(
                kilos -> kilos != null && kilos.signum() > 0 && kilos.compareTo(MOST_KG) <= 0 && kilos.scale() <= 1)
                && step.kg().get(0).compareTo(step.kg().get(1)) <= 0), where,
                "i chili sono due, donne e uomini in quest'ordine, fino a " + MOST_KG + " e con un decimale al più");
        // Il campo «Passo» di un blocco non resta vuoto: un passo dice quanto forte, o almeno quante volte.
        require(step.effort() != null || step.kg() != null || step.reps() != null, where,
                "un esercizio dice lo sforzo o i chili, o almeno le ripetizioni");
        CatalogExercise exercise = exercises.find(step.exercise()).orElse(null);
        require(exercise != null && !exercise.retired(), where, "l'esercizio non è nel catalogo: " + step.exercise());
        // «Di gara» c'è solo per una stazione: un affondo con i manubri non ha un peso di gara da cui prenderlo.
        require(!hyrox || station || step.effort() != CatalogWorkout.Effort.RACE, where,
                "lo sforzo di gara è solo di una stazione: un altro esercizio dice i chili o lo sforzo a parole");
        int measures = (step.metres() != null ? 1 : 0) + (step.seconds() != null ? 1 : 0) + (step.reps() != null ? 1 : 0);
        require(measures == 1, where, "un esercizio ha una misura sola: metri, secondi o ripetizioni");
        require(step.metres() == null || (step.metres() >= 1 && step.metres() <= BlockFields.MOST_METRES), where,
                "i metri sono fuori misura");
        require(step.seconds() == null || (step.seconds() >= 1 && step.seconds() <= BlockFields.MOST_SECONDS), where,
                "i secondi sono fuori misura");
        require(step.reps() == null || (step.reps() >= 1 && step.reps() <= 999), where,
                "le ripetizioni sono fuori misura");
        // Un allenamento al posto delle stazioni che mancano (standIn, 25/11) non ne chiede una che manca: è il suo scopo.
        require(!workout.standIn() || stationsMissing(exercise), where,
                "un allenamento senza le stazioni che mancano non può chiederne una: " + step.exercise());
    }

    /** Se un esercizio si fa anche dove manca la palestra completa: quello che chiede un allenamento «al posto di». */
    private static boolean stationsMissing(CatalogExercise exercise) {
        return exercise.minPlace() != app.myono.model.GymPlace.FULL_GYM;
    }

    /**
     * Il luogo più ricco che un allenamento chiede: quello del suo esercizio più esigente, in una versione qualunque. La
     * sola corsa si fa ovunque.
     */
    public app.myono.model.GymPlace placeOf(CatalogWorkout workout) {
        return places.getOrDefault(workout.id(), app.myono.model.GymPlace.BODYWEIGHT);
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
