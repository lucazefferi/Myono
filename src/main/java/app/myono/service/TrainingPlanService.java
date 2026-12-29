package app.myono.service;

import app.myono.dto.TextLimits;

import app.myono.dto.BlockFields;
import app.myono.dto.PlanBlockView;
import app.myono.dto.PlanBlocksForm;
import app.myono.dto.PlanDraftView;
import app.myono.dto.PlanSaveForm;
import app.myono.dto.SetFields;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.PlanSetView;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.dto.TrainingPlanView;
import app.myono.event.PlanExercisesWritten;
import app.myono.model.HyroxStation;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanSet;
import app.myono.model.TrainingPlanBlock;
import app.myono.model.TrainingPlanExercise;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * An athlete's gym schedules: read them, and change one piece at a time.
 *
 * <p>Every method starts from a plan belonging to the caller, found by {@code (id, userId)}.
 * Exercises and sets are then reached inside that object, so an id from somebody else's schedule
 * simply is not there and the operation does nothing — no separate ownership check to write, and
 * none to forget.
 *
 * <p>Nothing here throws when an id is unknown. A page left open whose Delete button refers to a set
 * already gone should do nothing and say so, not show the athlete a stack trace.
 */
@Service
public class TrainingPlanService {

    private static final Logger log = LoggerFactory.getLogger(TrainingPlanService.class);

    /** How many schedules the dashboard shows before sending the athlete to the full list. */
    public static final int RECENT_ON_DASHBOARD = 3;

    /**
     * A ceiling on schedules per athlete.
     *
     * <p>Not a product opinion — nobody follows fifty routines — but the only thing standing between
     * a stuck form-resubmit and an unbounded table.
     */
    private static final int MAX_PLANS_PER_USER = 50;

    /** Enough context for the coach without sending all fifty possible schedules to the model. */
    private static final int MAX_PLANS_FOR_COACH = 10;

    /**
     * Hard bounds for a schedule written in one go - by the model, by the creation wizard, from a photograph - rechecked when it
     * is stored. The exercises have no number of their own (29/12): a schedule holds what a session holds
     * ({@link WorkoutSessionService#MAX_EXERCISES_PER_SESSION}). They stopped at 12, so a photographed card of 12 came with
     * «Aggiungi esercizio» already off, and a longer one lost its last exercises in silence.
     */
    private static final int MAX_COACH_PLANS_PER_DRAFT = 6;
    private static final int MAX_SETS_PER_EXERCISE = 12;

    private final TrainingPlanRepository plans;
    private final IdGenerator ids;
    private final RestPeriod rest;
    private final ApplicationEventPublisher events;
    /** Il collegamento al catalogo di ogni esercizio scritto qui: una regola sola (§7.3 del piano del catalogo). */
    private final CatalogLink links;
    /** I simili di un esercizio per «Sostituisci»: il catalogo in memoria, nessuna query. */
    private final GymCandidates candidates;
    /** I chili dell'ultima volta di un esercizio, per una riga che lo diventa. */
    private final ExerciseHistory history;
    private final app.myono.repository.MacroCycleDayRepository weekDays;

    public TrainingPlanService(TrainingPlanRepository plans, IdGenerator ids, RestPeriod rest,
            ApplicationEventPublisher events, CatalogLink links, GymCandidates candidates, ExerciseHistory history,
            app.myono.repository.MacroCycleDayRepository weekDays) {
        this.weekDays = weekDays;
        this.plans = plans;
        this.ids = ids;
        this.rest = rest;
        this.events = events;
        this.links = links;
        this.candidates = candidates;
        this.history = history;
    }

    private static void link(TrainingPlanExercise exercise, CatalogLink.Link link) {
        exercise.linkToCatalog(link.catalogId(), link.by());
    }

    /**
     * Un esercizio nuovo nella scheda, con il collegamento del suo nome e il nome che il catalogo gli dà, se lo
     * riconosce (Luca, 05/10: <i>«se metto panca piana ma abbiamo Panca Piana deve diventare nome standard»</i>); un
     * nome libero resta com'è scritto. Tutte le strade che scrivono un esercizio nuovo passano da qui: la scheda
     * nuova, Myono, la chat, la foto.
     *
     * <p>What it loads is written with it when Java knows it (28/12, {@link CatalogLink#readingOf}): read only after the save, on
     * another thread, the proposal of a plan arranged its week without knowing which card was legs, and the yes could put it on
     * another day.
     *
     * @param sentId l'id scelto dalla lista o dal catalogo, o null
     */
    private TrainingPlanExercise addNamed(TrainingPlan plan, UUID userId, String written, String notes, String sentId) {
        String name = exerciseName(written);
        CatalogLink.Link link = links.of(name, sentId);
        TrainingPlanExercise added = plan.addExercise(ids.newId(), links.standardName(name, link, userId), notes);
        link(added, link);
        links.readingOf(added.getName(), link)
                .ifPresent(reading -> added.read(added.getName(), reading.load(), reading.lighterAlternative()));
        return added;
    }

    /**
     * Dice che un esercizio può essere nuovo o rinominato, e va letto ({@link ExerciseReader}).
     *
     * <p>Da ogni scrittura che aggiunge o rinomina un esercizio: <i>«ogni nuovo inserimento viene
     * letto, interpretato e salvato per il futuro»</i>. Quali rileggere non lo dice l'evento - lo
     * dice la colonna {@code read_name} - quindi mandarlo una volta di troppo costa una query e
     * nessuna chiamata. {@code EveryExerciseWriteIsReadTest} tiene l'elenco.
     */
    private void exercisesWritten(UUID userId) {
        events.publishEvent(new PlanExercisesWritten(userId));
    }

    /**
     * The muscle group of a hand-written exercise, from the list of its card (10/12, Davide: «si deve sempre chiedere quale
     * gruppo muscolare colpisce [...] sia che lo inserisca durante l'esecuzione, sia che lo inserisca durante la creazione
     * delle schede»). A row the form did not send a group for keeps its own; one linked to the catalogue has none. The
     * same row carries one side or two and how hard it is pushed, which change nothing to read.
     *
     * @return true when the group changed, and the exercise is to be read again
     */
    private static boolean chooseMuscle(TrainingPlanExercise item, PlanSaveForm.ExerciseRow row) {
        // «Braccio singolo» / «Gamba singola» from the same card (11/12); a form that did not ask leaves it as it was.
        if (row.getSingleLimb() != null) {
            item.singleLimb(row.getSingleLimb());
        }
        // «Quanto spingere» (21/12), the same way: «» is no target, a form without the field leaves it.
        if (row.getEffort() != null) {
            item.effort(app.myono.model.Effort.ofForm(row.getEffort()));
        }
        String before = item.getMuscle();
        if (item.getCatalogId() != null) {
            item.muscle(null);
        } else if (row.getMuscle() != null) {
            item.muscle(MuscleWork.groupNamed(row.getMuscle()).map(Enum::name).orElse(null));
        }
        return !java.util.Objects.equals(before, item.getMuscle());
    }

    /**
     * The first few schedules of the athlete's library, for the dashboard card.
     *
     * <p>Returns records rather than entities: {@code open-in-view} is off, so an entity reaching a
     * template would fail the moment it touched a lazy field, and a view that can only read a DTO
     * cannot accidentally write anything either (spec §4.4).
     */
    @Transactional(readOnly = true)
    public List<TrainingPlanView> recent(UUID userId) {
        return plans.findByUserIdAndFromWorkoutIsNullOrderByPositionAscUpdatedAtDesc(
                        userId, PageRequest.of(0, RECENT_ON_DASHBOARD))
                .stream().map(TrainingPlanService::toView).toList();
    }

    /**
     * Un esercizio della scheda e quelli che possono prenderne il posto («Sostituisci», 05/10, lotto 4 del catalogo).
     * Vuoto quando la scheda non è dell'atleta, l'esercizio non è suo, o non è collegato al catalogo: un nome libero
     * non ha un movimento da cui cercare i simili. Collegato e senza simili (un trasporto) il foglio c'è, e lo dice: il
     * comando sotto l'esercizio non portava a niente.
     */
    @Transactional(readOnly = true)
    public Optional<Swap> swapsFor(UUID userId, UUID planId, UUID exerciseId) {
        return plans.findByIdAndUserId(planId, userId)
                .flatMap(plan -> plan.exercise(exerciseId))
                .filter(exercise -> exercise.getCatalogId() != null)
                .map(exercise -> new Swap(exercise.getName(), candidates.similarTo(exercise.getCatalogId()),
                        exercise.getCatalogId()));
    }

    /**
     * Sostituisce un esercizio della scheda con uno dei suoi simili, o dal 25/11 con uno qualunque contato allo stesso modo
     * («O cerca fra tutti»): il nome e come si esegue nella lingua dell'atleta,
     * collegato per scelta. Restano le serie, le ripetizioni e i recuperi; i carichi no - erano dell'esercizio di
     * prima, e un numero sulla scheda è uno che l'atleta prova - e nemmeno il consiglio di salire, che era suo. I
     * carichi diventano quelli dell'ultima volta che l'esercizio nuovo è stato fatto, serie per serie, e restano vuoti
     * se non lo è mai stato (Luca, 05/10: «se dovessi inserire nuovamente panca avrei già dei dati»).
     *
     * <p>Il server non crede all'id del modulo: deve essere uno che può prenderne il posto ({@link GymCandidates#countedAlike}:
     * i simili e tutti quelli contati allo stesso modo, così le serie restano giuste), e la scheda
     * dell'atleta (la proprietà dentro la query, come ovunque).
     *
     * @param language «it» o «en», la lingua della pagina
     * @return false quando non c'era niente da sostituire con quell'id, e non si è scritto niente
     */
    @Transactional
    public boolean replace(UUID userId, UUID planId, UUID exerciseId, String catalogId, String language) {
        TrainingPlanExercise exercise = plans.findByIdAndUserId(planId, userId)
                .flatMap(plan -> plan.exercise(exerciseId)).orElse(null);
        if (exercise == null || catalogId == null) {
            return false;
        }
        // Uno dei simili, o dal 25/11 uno qualunque contato allo stesso modo («O cerca fra tutti»): le serie restano giuste.
        app.myono.dto.CatalogExercise chosen = candidates.countedAlike(exercise.getCatalogId()).stream()
                .filter(option -> option.id().equals(catalogId))
                .findFirst().orElse(null);
        if (chosen == null) {
            return false;
        }
        exercise.update(exerciseName(chosen.name(language)),
                clean(chosen.cue(language), null, TextLimits.EXERCISE_NOTES));
        link(exercise, new CatalogLink.Link(chosen.id(), app.myono.model.CatalogLinkedBy.CHOICE));
        for (app.myono.model.TrainingPlanSet set : exercise.getSets()) {
            set.update(set.getReps(), null, set.getRestSeconds());
        }
        loadsOfLastTime(userId, exercise);
        // Il «+2,5 kg» che la riga aveva pronto era della panca piana: alla prossima «Esegui» sarebbe salito
        // sull'inclinata (critica dell'architetto, 05/10).
        exercise.setCoachRaiseStep(null);
        exercisesWritten(userId);
        return true;
    }

    /**
     * «Per sempre nella scheda» (19/10): l'esercizio fatto oggi al posto della voce la prende. Se è uno dei simili che
     * «Sostituisci» propone, è {@link #replace}; altrimenti - un esercizio scritto dall'atleta, o del catalogo ma di un altro
     * movimento - il nome com'era oggi, collegato come qualunque nome scritto ({@link CatalogLink}). In tutti e due i casi i
     * carichi della scheda diventano quelli dell'ultima volta di quell'esercizio, e il consiglio di salire se ne va.
     *
     * @return false quando la scheda o la voce non sono dell'atleta, e non si è scritto niente
     */
    @Transactional
    public boolean replaceForGood(UUID userId, UUID planId, UUID exerciseId, String name, String catalogId,
            String language) {
        TrainingPlanExercise exercise = plans.findByIdAndUserId(planId, userId)
                .flatMap(plan -> plan.exercise(exerciseId)).orElse(null);
        if (exercise == null || name == null || name.isBlank()) {
            return false;
        }
        if (catalogId != null && exercise.getCatalogId() != null
                && candidates.canReplace(exercise.getCatalogId(), catalogId)) {
            return replace(userId, planId, exerciseId, catalogId, language);
        }
        exercise.update(exerciseName(name), null);
        link(exercise, links.of(name, catalogId));
        for (app.myono.model.TrainingPlanSet set : exercise.getSets()) {
            set.update(set.getReps(), null, set.getRestSeconds());
        }
        loadsOfLastTime(userId, exercise);
        exercise.setCoachRaiseStep(null);
        exercisesWritten(userId);
        return true;
    }

    /**
     * Quello che il foglio «Sostituisci» mostra.
     *
     * @param exerciseName il nome com'è sulla scheda
     * @param options      i simili, il più adatto prima
     * @param catalogId    l'esercizio del catalogo che si sostituisce: da lui il foglio cerca fra tutti (25/11)
     */
    public record Swap(String exerciseName, List<app.myono.dto.CatalogExercise> options, String catalogId) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Swap {
            options = options == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(options));
        }

        /** Senza l'esercizio del catalogo: il foglio ha solo i simili. */
        public Swap(String exerciseName, List<app.myono.dto.CatalogExercise> options) {
            this(exerciseName, options, null);
        }
    }

    /**
     * All of them, in the order the athlete put them in: for whoever reads a schedule by its name or its exercises - the
     * home, the session sheets, the coach. Without the blocks (V149): they are a read more, and the home is one query
     * from its cap.
     */
    @Transactional(readOnly = true)
    public List<TrainingPlanView> all(UUID userId) {
        return plans.findByUserIdOrderByPositionAscUpdatedAtDesc(userId).stream()
                .map(TrainingPlanService::toView).toList();
    }

    /**
     * La libreria ({@code /plans}): tutte le schede, e i blocchi di quelle a blocchi, per la riga piccola che ne dice i
     * conti. Una lettura in piu' per tutti i blocchi insieme ({@code @BatchSize}), e solo qui.
     */
    @Transactional(readOnly = true)
    public List<TrainingPlanView> library(UUID userId) {
        return plans.findByUserIdOrderByPositionAscUpdatedAtDesc(userId).stream()
                .map(this::toViewWithBlocks).toList();
    }

    /**
     * Le schede dell'atleta con questi id, con i loro blocchi: quelle che non sono sue non tornano. Per chi ne mostra
     * poche - le righe di una settimana di un piano - e non deve leggere la libreria intera a ogni settimana.
     */
    @Transactional(readOnly = true)
    public List<TrainingPlanView> withIds(UUID userId, java.util.Collection<UUID> ids) {
        return ids == null || ids.isEmpty() ? List.of()
                : plans.findByUserIdAndIdIn(userId, ids).stream().map(this::toViewWithBlocks).toList();
    }

    /**
     * Le schede di palestra soltanto: per chi legge esercizi e carichi - il ritratto dell'atleta, la storia di un
     * esercizio. Una scheda di corsa li' sarebbe «una scheda senza esercizi», che non e'. Le schede a blocchi nel
     * prompt sono il lotto L5 (DA-FARE §37).
     */
    @Transactional(readOnly = true)
    public List<TrainingPlanView> gym(UUID userId) {
        return all(userId).stream().filter(plan -> !plan.usesBlocks()).toList();
    }

    /** The bounded, most relevant slice exposed to the conversational coach: gym schedules, as {@link #gym}. */
    @Transactional(readOnly = true)
    public List<TrainingPlanView> forCoach(UUID userId) {
        List<SportType> gymSports = java.util.Arrays.stream(SportType.values()).filter(sport -> !sport.usesBlocks())
                .toList();
        return plans.findByUserIdAndSportInOrderByPositionAscUpdatedAtDesc(userId, gymSports,
                        PageRequest.of(0, MAX_PLANS_FOR_COACH))
                .stream().map(TrainingPlanService::toView).toList();
    }

    /**
     * How many there are, so the dashboard knows whether the list holds more than it showed - without the ones a plan
     * wrote from the workout catalogue (V252), which {@link #recent} does not show either.
     */
    @Transactional(readOnly = true)
    public long count(UUID userId) {
        return plans.countByUserIdAndFromWorkoutIsNull(userId);
    }

    /**
     * Una scheda di questo atleta che si esegue con le ripetute dal vivo (lotto 2, 12/10): corsa o trail, con le serie
     * ({@link app.myono.dto.RunSteps#of}). Niente per una scheda di un altro, di un altro sport, vuota o troppo lunga: quelle
     * si eseguono con il tracker. Solo lettura: la pagina dal vivo non scrive niente finche' non si salva.
     */
    @Transactional(readOnly = true)
    public Optional<app.myono.dto.LiveIntervals> liveIntervals(UUID userId, UUID planId) {
        return plans.findByIdAndUserId(planId, userId).flatMap(plan -> app.myono.dto.RunSteps.of(plan)
                .map(steps -> new app.myono.dto.LiveIntervals(plan.getId(), plan.getName(), plan.getSport(), steps,
                        PlannedSessionCards.isRunTest(plan.getFromWorkout()))));
    }

    /**
     * Il carico di un esercizio portato da {@code fromKg} a {@code toKg} con il sì dell'atleta a una proposta del coach (31/10,
     * «la proposta di cambio carico passa da Applica»). Ogni serie con un carico cambia in proporzione, arrotondata al mezzo
     * chilo: una piramide 60-65-70 portata a 75 resta una piramide. Niente se l'esercizio non c'è più, o se il suo carico più
     * alto non è più quello della proposta: l'atleta l'ha cambiato intanto, e il suo vince.
     */
    @Transactional
    public boolean scaleLoad(UUID userId, UUID planId, UUID exerciseId, java.math.BigDecimal fromKg,
            java.math.BigDecimal toKg) {
        var exercise = plans.findByIdAndUserId(planId, userId).flatMap(plan -> plan.exercise(exerciseId));
        if (exercise.isEmpty() || fromKg == null || toKg == null || fromKg.signum() <= 0) {
            return false;
        }
        java.math.BigDecimal top = exercise.get().getSets().stream().map(TrainingPlanSet::getWeightKg)
                .filter(java.util.Objects::nonNull).max(java.math.BigDecimal::compareTo).orElse(null);
        if (top == null || top.compareTo(fromKg) != 0) {
            return false;
        }
        double ratio = toKg.doubleValue() / fromKg.doubleValue();
        for (TrainingPlanSet set : exercise.get().getSets()) {
            if (set.getWeightKg() != null && set.getWeightKg().signum() > 0) {
                double scaled = Math.round(set.getWeightKg().doubleValue() * ratio * 2) / 2.0;
                set.update(set.getReps(), java.math.BigDecimal.valueOf(scaled), set.getRestSeconds());
            }
        }
        return true;
    }

    /** Una scheda, con i blocchi quando e' fatta di blocchi. */
    @Transactional(readOnly = true)
    public Optional<TrainingPlanView> find(UUID userId, UUID planId) {
        return plans.findByIdAndUserId(planId, userId).map(this::toViewWithBlocks);
    }

    /**
     * Starts a new schedule of a sport: the gym, or blocks for every other ({@code DA-FARE §37}).
     *
     * <p>A sport a schedule cannot have - the bike, a generic workout, nothing - starts a gym schedule, which is what
     * every schedule was before V149: the form only offers {@link SportType#forSchedules()}, so it takes a request
     * written by hand, and the {@code CHECK} would turn it into a 500.
     *
     * @return its id, or empty when the athlete is already at the ceiling
     */
    @Transactional
    public Optional<UUID> create(UUID userId, String name, SportType sport) {
        if (plans.countByUserIdAndFromWorkoutIsNull(userId) >= MAX_PLANS_PER_USER) {
            log.warn("User {} is at the schedule limit; not creating another", userId);
            return Optional.empty();
        }
        SportType kept = sport != null && SportType.forSchedules().contains(sport) ? sport : SportType.STRENGTH;
        TrainingPlan plan = new TrainingPlan(ids.newId(), userId, clean(name, "Scheda", TextLimits.PLAN_NAME), kept);
        if (kept.usesBlocks()) {
            // Un blocco di lavoro gia' pronto: una scheda a blocchi vuota e' una pagina con un bottone solo.
            addBlankBlock(plan);
        }
        plans.save(plan);
        return Optional.of(plan.getId());
    }

    /**
     * «Salva come scheda» alla fine di un allenamento (14/11): una scheda di palestra nuova dell'atleta con gli esercizi e le
     * serie di oggi - le ripetizioni, i carichi e i recuperi fatti ({@link app.myono.dto.KeepOffer}). Da una «Palestra
     * libera», o da una scheda cambiata in palestra che resta com'era (Luca: <i>«salvare la scheda con un nome diverso in modo
     * che l'originale rimanga e ne crei una copia con gli esercizi che hai aggiunto»</i>).
     *
     * <p>Ogni esercizio passa da {@link #addNamed}, come ogni scrittura di un esercizio nuovo: il nome standard del catalogo e
     * il collegamento della seduta, ricontrollato. I tetti sono quelli di una seduta, non quelli di una scheda scritta dal
     * modello: la scheda è quello che l'atleta ha appena fatto, e il costruttore ne tiene altrettanti.
     *
     * @param name il nome scritto nel foglio; vuoto, «Scheda» come ogni scheda senza nome
     * @return la scheda nuova e la voce di ogni riga della seduta; vuoto quando l'atleta ha già tutte le schede che può avere
     */
    @Transactional
    public Optional<FromWorkout> createFromWorkout(UUID userId, String name, List<app.myono.dto.KeepOffer.Kept> exercises) {
        if (plans.countByUserIdAndFromWorkoutIsNull(userId) >= MAX_PLANS_PER_USER) {
            log.warn("User {} is at the schedule limit; the workout is not kept as a schedule", userId);
            return Optional.empty();
        }
        TrainingPlan plan = new TrainingPlan(ids.newId(), userId, clean(name, "Scheda", TextLimits.PLAN_NAME),
                SportType.STRENGTH);
        java.util.Map<UUID, UUID> lines = new java.util.LinkedHashMap<>();
        exercises.stream().limit(WorkoutSessionService.MAX_EXERCISES_PER_SESSION).forEach(kept -> {
            TrainingPlanExercise added = addNamed(plan, userId, kept.name(), null, kept.catalogId());
            kept.sets().stream().limit(WorkoutSessionService.MAX_SETS_PER_EXERCISE).forEach(set ->
                    added.addSet(ids.newId(), clean(set.reps(), null, TextLimits.SET_REPS), set.weightKg(),
                            set.restSeconds()));
            lines.put(kept.exerciseLogId(), added.getId());
        });
        plans.save(plan);
        exercisesWritten(userId);
        log.info("Schedule {} written from a workout for user {} ({} exercises)", plan.getId(), userId, lines.size());
        return Optional.of(new FromWorkout(plan.getId(), plan.getName(), lines));
    }

    /**
     * La scheda scritta da un allenamento: il suo id, il suo nome com'è stato salvato, e per ogni riga della seduta la sua voce.
     */
    public record FromWorkout(UUID planId, String name, java.util.Map<UUID, UUID> lines) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public FromWorkout {
            lines = lines == null ? null : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(lines));
        }
    }

    /**
     * Una scheda a blocchi nuova, con i blocchi scritti sulla pagina «Nuova scheda» (mock B dell'08/10: lo sport, il nome
     * e la seduta a blocchi in una pagina sola). Le stesse regole del salvataggio ({@link #saveBlocks}): tutto o niente,
     * e un rifiuto non crea niente. Il comando premuto («+ Aggiungi un blocco») si applica dopo la nascita.
     *
     * @return l'id della scheda nata, o la frase del rifiuto; vuoto tutti e due quando l'atleta e' al tetto delle schede
     */
    @Transactional
    public BlocksCreated createBlocks(UUID userId, PlanBlocksForm form, String command) {
        return createBlocks(userId, form, command, true);
    }

    /**
     * La scheda di un allenamento del catalogo, che il piano scrive per una sua seduta ({@code CatalogCards}, 25/11): la
     * strada e le regole di {@link #createBlocks}, senza il tetto delle schede dell'atleta. Quelle del catalogo non lo
     * consumano e non lo sentono: hanno il loro limite nel catalogo, e un atleta al tetto con le sue ha lo stesso un piano
     * con le sedute eseguibili.
     */
    @Transactional
    public BlocksCreated createFromTheCatalogue(UUID userId, PlanBlocksForm form) {
        return createBlocks(userId, form, null, false);
    }

    private BlocksCreated createBlocks(UUID userId, PlanBlocksForm form, String command, boolean capped) {
        SportType sport = blockSportOf(form.getSport());
        if (sport == null) {
            return new BlocksCreated(null, "plan.blocks.error.sport");
        }
        if (capped && plans.countByUserIdAndFromWorkoutIsNull(userId) >= MAX_PLANS_PER_USER) {
            log.warn("User {} is at the schedule limit; not creating another", userId);
            return new BlocksCreated(null, null);
        }
        if (form.getName() != null && form.getName().strip().length() > TextLimits.PLAN_NAME) {
            return new BlocksCreated(null, "plan.refused.tooLong");
        }
        List<ParsedBlock> parsed = new ArrayList<>();
        try {
            for (PlanBlocksForm.BlockRow row : rowsOf(form)) {
                if (parsed.size() < TrainingPlan.MOST_BLOCKS) {
                    try {
                        parsed.add(parse(row, sport, 0));
                    } catch (BlockFields.Unreadable unreadable) {
                        throw unreadable.inBlock(parsed.size() + 1);
                    }
                }
            }
        } catch (BlockFields.Unreadable unreadable) {
            form.refuse(unreadable.where());
            return new BlocksCreated(null, unreadable.messageKey());
        }
        TrainingPlan plan = new TrainingPlan(ids.newId(), userId, clean(form.getName(), "Scheda", TextLimits.PLAN_NAME),
                sport);
        plan.nameTheSport(form.getSportName());
        if (form.isImported()) {
            // Letta da una foto (06/12, V275): fra le importate di «Scegli la scheda».
            plan.markImported();
        }
        for (ParsedBlock block : parsed) {
            block.writeOn(plan.addBlock(ids.newId(), block.kind()), ids);
        }
        if (parsed.isEmpty() || "addBlock".equals(command)) {
            applyBlockCommand(plan, "addBlock", null);
        }
        plans.save(plan);
        return new BlocksCreated(plan.getId(), null);
    }

    /** L'esito di {@link #createBlocks}: la scheda nata, o la chiave della frase del rifiuto. */
    public record BlocksCreated(UUID planId, String refusal) {
    }

    /**
     * Il salvataggio di una scheda a blocchi: lo sport, il nome e tutti i blocchi, poi il comando premuto (V149).
     *
     * <p><b>Tutto o niente</b>, come la carta della palestra ({@link #refusalOf}): un numero che il server non legge, un
     * bersaglio piu' lungo del suo campo, una distanza e un tempo insieme rifiutano il salvataggio intero, e niente e'
     * scritto. Il controller rimanda il modulo com'era scritto, con la frase.
     *
     * <p>Ogni riga si scrive per id: un id che la scheda non ha non si trova ({@link TrainingPlan#block}), cioe' il
     * controllo dell'atleta. Il comando arriva con i campi, come «+ Aggiungi serie» della palestra: {@code addBlock},
     * {@code removeBlock:<id>}, e dal V157 {@code addSet:<id>} (una copia dell'ultima serie del blocco) e
     * {@code removeSet:<id>:<n>} (la serie n, contata da uno); la riga di un blocco o di una serie che si toglie non si
     * legge nemmeno, cosi' un numero sbagliato proprio li' non ferma la X. Dal 26/10 {@code duplicate}: una copia dei
     * blocchi spuntati ({@link PlanBlocksForm#getPicked}) in fondo, dopo averli scritti, e tutti o nessuno - se non ci
     * stanno nei {@link TrainingPlan#MOST_BLOCKS} il salvataggio si rifiuta con la frase, invece di copiarne una parte.
     * Dal 28/10 {@code deletePicked}: i blocchi spuntati se ne vanno, e le loro righe non si leggono, come quella di
     * {@code removeBlock}; tutti spuntati si rifiuta, perche' una scheda tiene sempre almeno un blocco.
     * L'ordine non e' piu' un comando: dal 09/10 sta in «Riordina» ({@link #orderBlocks}).
     *
     * <p><b>Lo sport si cambia fra gli sport a blocchi</b> (le pastiglie in cima alla scheda, mock B): una corsa diventa un
     * nuoto, mai una palestra, che ha esercizi e non blocchi. Lasciando Hyrox le stazioni si tolgono.
     *
     * @return la chiave della frase del rifiuto, o vuoto se e' scritto (o se la scheda non e' dell'atleta)
     */
    @Transactional
    public Optional<String> saveBlocks(UUID userId, UUID planId, PlanBlocksForm form, String command) {
        Optional<TrainingPlan> found = plans.findByIdAndUserId(planId, userId);
        if (found.isEmpty() || !found.get().getSport().usesBlocks()) {
            return Optional.empty();
        }
        TrainingPlan plan = found.get();
        SportType sport = form.getSport() == null ? plan.getSport() : blockSportOf(form.getSport());
        if (sport == null) {
            return Optional.of("plan.blocks.error.sport");
        }
        UUID removing = commandTarget(command, "removeBlock:");
        SetCommand removingSet = SetCommand.of(command);
        String name = form.getName();
        if (name != null && name.isBlank()) {
            return Optional.of("plan.refused.name");
        }
        if (name != null && name.strip().length() > TextLimits.PLAN_NAME) {
            return Optional.of("plan.refused.tooLong");
        }
        List<UUID> picked = form.getPicked() == null ? List.of() : form.getPicked();
        if ("duplicate".equals(command) && plan.getBlocks().size() + plan.countOf(picked) > TrainingPlan.MOST_BLOCKS) {
            return Optional.of("plan.blocks.error.duplicateFull");
        }
        boolean deleting = "deletePicked".equals(command);
        if (deleting && plan.countOf(picked) >= plan.getBlocks().size()) {
            return Optional.of("plan.blocks.error.keepOne");
        }
        java.util.Map<TrainingPlanBlock, ParsedBlock> writes = new java.util.LinkedHashMap<>();
        int number = 0;
        for (PlanBlocksForm.BlockRow row : rowsOf(form)) {
            number++;
            if (row.getId() == null || row.getId().equals(removing) || deleting && picked.contains(row.getId())) {
                continue;
            }
            Optional<TrainingPlanBlock> block = plan.block(row.getId());
            if (block.isEmpty()) {
                continue;
            }
            try {
                writes.put(block.get(), parse(row, sport,
                        removingSet != null && removingSet.blockId().equals(row.getId()) ? removingSet.n() : 0));
            } catch (BlockFields.Unreadable unreadable) {
                form.refuse(unreadable.inBlock(number).where());
                return Optional.of(unreadable.messageKey());
            }
        }
        if (name != null) {
            plan.rename(name.strip());
        }
        plan.changeSport(sport);
        // Passando all'Hyrox (25/11), un esercizio che è una stazione diventa la stazione anche nei blocchi che il modulo
        // non ha mandato, come in parse: un nome solo per la stessa cosa, e la stazione ha i suoi chili di gara.
        if (sport == SportType.HYROX) {
            plan.getBlocks().forEach(block -> {
                HyroxStation named = WorkoutCatalog.stationOf(block.getCatalogId());
                if (block.getStation() == null && named != null) {
                    block.becomeStation(named);
                }
            });
        }
        writes.forEach((block, parsed) -> parsed.writeOn(block, ids));
        applyBlockCommand(plan, command, removing);
        if ("duplicate".equals(command)) {
            plan.duplicate(picked, ids::newId);
        }
        if (deleting) {
            picked.forEach(plan::removeBlock);
        }
        UUID adding = commandTarget(command, "addSet:");
        if (adding != null) {
            plan.block(adding).ifPresent(block -> block.addSet(ids::newId));
        }
        // Il piano di schede che la usa riscrive le sue sedute future non toccate (DA-FARE §37, decisione 2).
        events.publishEvent(new ScheduleSaved(userId, planId));
        return Optional.empty();
    }

    /**
     * «Salva modifiche» → «Applica a questa scheda» (04/12, Luca: «un bottone "salva modifiche" che appare solo quando si
     * modifica qualcosa, salvando deve chiedere se crearne una nuova con le modifiche o applicare le modifiche a quella»).
     * La pagina non salva più da sola: aggiunge e toglie serie e blocchi senza il server, e qui arriva la scheda intera, nel
     * suo ordine. Un blocco con l'id della scheda si riscrive, una riga senza id è un blocco nuovo, un blocco che il modulo non
     * manda se ne va. Tutto o niente, come {@link #saveBlocks}: un numero che non si legge rifiuta con il blocco, e niente è
     * scritto. Un id che non è della scheda non si trova e la sua riga è un blocco nuovo: il controllo dell'atleta.
     *
     * @return la chiave della frase del rifiuto, o vuoto se è scritto (o se la scheda non è dell'atleta)
     */
    @Transactional
    public Optional<String> rewriteBlocks(UUID userId, UUID planId, PlanBlocksForm form) {
        Optional<TrainingPlan> found = plans.findByIdAndUserId(planId, userId);
        if (found.isEmpty() || !found.get().getSport().usesBlocks()) {
            return Optional.empty();
        }
        TrainingPlan plan = found.get();
        SportType sport = form.getSport() == null ? plan.getSport() : blockSportOf(form.getSport());
        if (sport == null) {
            return Optional.of("plan.blocks.error.sport");
        }
        String name = form.getName();
        if (name != null && name.isBlank()) {
            return Optional.of("plan.refused.name");
        }
        if (name != null && name.strip().length() > TextLimits.PLAN_NAME) {
            return Optional.of("plan.refused.tooLong");
        }
        List<PlanBlocksForm.BlockRow> rows = rowsOf(form).stream().limit(TrainingPlan.MOST_BLOCKS).toList();
        if (rows.isEmpty()) {
            return Optional.of("plan.blocks.error.keepOne");
        }
        List<ParsedBlock> parsed = new ArrayList<>();
        for (PlanBlocksForm.BlockRow row : rows) {
            try {
                parsed.add(parse(row, sport, 0));
            } catch (BlockFields.Unreadable unreadable) {
                form.refuse(unreadable.inBlock(parsed.size() + 1).where());
                return Optional.of(unreadable.messageKey());
            }
        }
        if (name != null) {
            plan.rename(name.strip());
        }
        plan.changeSport(sport);
        java.util.Set<UUID> kept = new java.util.HashSet<>();
        for (PlanBlocksForm.BlockRow row : rows) {
            if (row.getId() != null && plan.block(row.getId()).isPresent()) {
                kept.add(row.getId());
            }
        }
        plan.getBlocks().stream().map(TrainingPlanBlock::getId).filter(id -> !kept.contains(id)).toList()
                .forEach(plan::removeBlock);
        List<UUID> order = new ArrayList<>();
        java.util.Set<UUID> written = new java.util.HashSet<>();
        for (int i = 0; i < rows.size(); i++) {
            UUID id = rows.get(i).getId();
            // Una riga con l'id di un blocco già scritto da un'altra riga (due carte con lo stesso id) è un blocco nuovo.
            TrainingPlanBlock block = id != null && kept.contains(id) && written.add(id) ? plan.block(id).orElseThrow()
                    : plan.addBlock(ids.newId(), parsed.get(i).kind());
            parsed.get(i).writeOn(block, ids);
            order.add(block.getId());
        }
        plan.reorderBlocks(order);
        events.publishEvent(new ScheduleSaved(userId, planId));
        return Optional.empty();
    }

    /**
     * «Salva modifiche» → «Crea una nuova scheda» (04/12): una scheda nuova con quello che c'è nel modulo, dello sport di
     * quella aperta, con le regole e il tetto della creazione ({@link #createBlocks}); quella aperta resta com'era.
     *
     * @return l'id della scheda nata, o la frase del rifiuto; vuoti tutti e due al tetto delle schede, o se la scheda di
     *         partenza non è dell'atleta
     */
    @Transactional
    public BlocksCreated copyBlocks(UUID userId, UUID planId, PlanBlocksForm form) {
        Optional<TrainingPlan> found = plans.findByIdAndUserId(planId, userId);
        if (found.isEmpty() || !found.get().getSport().usesBlocks()) {
            return new BlocksCreated(null, null);
        }
        // Lo sport è quello della scheda aperta: il modulo non lo manda. Gli id delle righe non contano, perché la creazione
        // dà un id nuovo a ogni blocco.
        form.setSport(found.get().getSport().id());
        return createBlocks(userId, form, null, true);
    }

    /** Uno sport a blocchi fra quelli di una scheda, dall'id della pastiglia; null per ogni altro valore. */
    private static SportType blockSportOf(String id) {
        if (SportType.OTHER.id().equals(id)) {
            return SportType.OTHER;
        }
        return SportType.forSchedules().stream().filter(sport -> sport.usesBlocks() && sport.id().equals(id))
                .findFirst().orElse(null);
    }

    private static List<PlanBlocksForm.BlockRow> rowsOf(PlanBlocksForm form) {
        return form.getBlocks() == null ? List.of()
                : form.getBlocks().stream().filter(java.util.Objects::nonNull).toList();
    }

    /** Un blocco letto e controllato, con le sue serie; si scrive dopo, quando tutte le righe sono state lette. */
    private record ParsedBlock(TrainingPlanBlock.Kind kind, TrainingPlanBlock.Measure measure, HyroxStation station,
            List<TrainingPlanBlock.SetPlan> sets, TrainingPlanBlock.Measure recoveryMeasure, String catalogId,
            TrainingPlanBlock.Timing timing, String title, String how) {

        void writeOn(TrainingPlanBlock block, IdGenerator ids) {
            block.update(kind, measure, station, sets, ids::newId);
            block.name(catalogId);
            block.tell(title, how);
            block.time(timing);
            block.measureRecoveryIn(recoveryMeasure);
        }
    }

    /** {@code removeSet:<id del blocco>:<n>}: la serie n del blocco, da uno; null per ogni altro comando. */
    private record SetCommand(UUID blockId, int n) {

        static SetCommand of(String command) {
            if (command == null || !command.startsWith("removeSet:")) {
                return null;
            }
            String[] parts = command.substring("removeSet:".length()).split(":", 2);
            try {
                return parts.length == 2 ? new SetCommand(UUID.fromString(parts[0]), Integer.parseInt(parts[1])) : null;
            } catch (IllegalArgumentException notACommand) {
                return null;
            }
        }
    }

    /**
     * Un blocco dai suoi campi (V157): il tipo, la misura delle serie, la stazione e una serie per riga. I metri o il
     * tempo si leggono secondo la pastiglia scelta, e cosi' il recupero di ogni serie, secondo la sua (V179: secondi o
     * metri); una riga senza niente scritto non e' una serie, ma un blocco ne tiene sempre almeno una, vuota, perche' a
     * «Esegui» diventi almeno una ripetuta.
     *
     * @param skipping la serie da non leggere, da uno (la X della serie); zero per nessuna
     */
    private ParsedBlock parse(PlanBlocksForm.BlockRow row, SportType sport, int skipping) {
        TrainingPlanBlock.Kind kind = kindOf(row.getKind());
        TrainingPlanBlock.Measure measure = row.byTime() ? TrainingPlanBlock.Measure.TIME
                : TrainingPlanBlock.Measure.DISTANCE;
        // Nel CrossFit il recupero è sempre a tempo, e nell'Hyrox e nell'OCR non c'è (03/12): le pastiglie non ci sono, e
        // una misura mandata a mano non cambia come si legge.
        TrainingPlanBlock.Measure recoveryMeasure = row.recoversByDistance()
                && !TrainingPlanBlock.RECOVERS_BY_TIME.contains(sport)
                && !TrainingPlanBlock.WITHOUT_RECOVERY.contains(sport) ? TrainingPlanBlock.Measure.DISTANCE
                : TrainingPlanBlock.Measure.TIME;
        // Come si recupera (V165, di ogni serie dalla V179): corsa, trail, Hyrox e CrossFit (dal 26/10); un valore fuori
        // dall'elenco e' «non detto», come una stazione che non c'e'.
        boolean saysHow = TrainingPlanBlock.Recovery.SAID_IN.contains(sport);
        List<TrainingPlanBlock.SetPlan> sets = new ArrayList<>();
        List<PlanBlocksForm.SetRow> rows = row.getSets() == null ? List.of() : row.getSets();
        for (int i = 0; i < rows.size() && sets.size() < TrainingPlanBlock.MOST_SETS; i++) {
            PlanBlocksForm.SetRow set = rows.get(i);
            if (set == null || i + 1 == skipping) {
                continue;
            }
            TrainingPlanBlock.SetPlan plan;
            try {
                if (longerThan(set.getTarget(), TextLimits.BLOCK_TARGET)) {
                    throw new BlockFields.Unreadable("plan.refused.tooLong");
                }
                boolean byMetres = recoveryMeasure == TrainingPlanBlock.Measure.DISTANCE;
                plan = new TrainingPlanBlock.SetPlan(
                        measure == TrainingPlanBlock.Measure.DISTANCE ? BlockFields.metres(set.getAmount(), "m") : null,
                        measure == TrainingPlanBlock.Measure.TIME ? BlockFields.duration(set.getAmount()) : null,
                        clean(set.getTarget(), null, TextLimits.BLOCK_TARGET),
                        byMetres ? null : BlockFields.recovery(set.getRecovery()),
                        byMetres ? BlockFields.recoveryMetres(set.getRecovery()) : null,
                        saysHow ? recoveryOf(set.getRecoveryMode()) : null,
                        BlockFields.reps(set.getReps()), BlockFields.kilos(set.getKg()));
            } catch (BlockFields.Unreadable unreadable) {
                // La sessione e quello che c'era scritto (19/10): «il recupero si scrive in secondi» sopra a quattro 90 non
                // diceva quale campo, e quello sbagliato poteva essere in un altro blocco.
                throw unreadable.inSet(i + 1, writtenFor(unreadable.messageKey(), set));
            }
            if (!plan.isEmpty()) {
                sets.add(plan);
            }
        }
        if (sets.isEmpty()) {
            sets.add(new TrainingPlanBlock.SetPlan(null, null, null, null));
        }
        // La stazione e' solo di Hyrox: su un'altra scheda un valore mandato a mano non si scrive.
        HyroxStation station = sport == SportType.HYROX ? stationOf(row.getStation()) : null;
        // L'esercizio del catalogo (V251) e' solo degli sport che ne nominano: altrove un valore mandato a mano non si
        // scrive, come la stazione.
        String catalogId = TrainingPlanBlock.NAMES_AN_EXERCISE.contains(sport) ? exerciseOf(row.getExercise()) : null;
        // Nell'Hyrox (25/11) un esercizio che è una stazione - «Vogatore», «Wall ball» - è la stazione: un nome solo per la
        // stessa cosa, e la stazione ha i suoi chili di gara e il suo posto nella simulazione. Una stazione e un altro
        // esercizio insieme sono due nomi per un blocco: si rifiuta, dicendo il blocco, come un numero che non si legge.
        if (sport == SportType.HYROX && catalogId != null) {
            HyroxStation named = WorkoutCatalog.stationOf(catalogId);
            if (station != null && named != station) {
                throw new BlockFields.Unreadable("plan.blocks.error.oneName").inSet(0, row.getExercise());
            }
            if (named != null) {
                station = named;
                catalogId = null;
            }
        }
        // Le ripetizioni e i chili (V272) solo dove il blocco li prende: una stazione con un carico o un esercizio. Su una
        // corsa o un ergometro le caselle sono nascoste, e quello che c'era scritto prima di cambiare il nome non resta.
        if (station != null) {
            // Una stazione tiene solo le sue caselle (03/12, «cosa sono quei box vuoti?»): quelle nascoste non restano.
            HyroxStation kept = station;
            sets = sets.stream().map(set -> set.keeping(kept.takesAmount(), kept.takesReps(), kept.takesKilos())).toList();
        } else if (!TrainingPlanBlock.takesLoad(null, catalogId)) {
            sets = sets.stream().map(TrainingPlanBlock.SetPlan::withoutLoad).toList();
        }
        if (TrainingPlanBlock.WITHOUT_RECOVERY.contains(sport)) {
            sets = sets.stream().map(TrainingPlanBlock.SetPlan::withoutRecovery).toList();
        }
        // Una serie che aveva scritto solo quello che il blocco non prende non è una serie; il blocco ne tiene una, vuota.
        sets = sets.stream().filter(set -> !set.isEmpty()).toList();
        if (sets.isEmpty()) {
            sets = List.of(new TrainingPlanBlock.SetPlan(null, null, null, null));
        }
        // AMRAP ed EMOM (V273) solo nei WOD e nei circuiti; dove il blocco li può portare lo decide TrainingPlanBlock.time, sul
        // blocco scritto. Un valore che non è uno dei due non si scrive.
        TrainingPlanBlock.Timing timing = TrainingPlanBlock.TIMED.contains(sport) ? timingOf(row.getTiming()) : null;
        // The block's words (V285) only on a card of another sport; too long refuses, like a pace.
        boolean told = TrainingPlanBlock.TOLD_IN_WORDS.contains(sport);
        if (told && (longerThan(row.getTitle(), TextLimits.BLOCK_TITLE) || longerThan(row.getHow(), TextLimits.BLOCK_HOW))) {
            throw new BlockFields.Unreadable("plan.refused.tooLong");
        }
        return new ParsedBlock(kind, measure, station, sets, recoveryMeasure, catalogId, timing,
                told ? clean(row.getTitle(), null, TextLimits.BLOCK_TITLE) : null,
                told ? clean(row.getHow(), null, TextLimits.BLOCK_HOW) : null);
    }

    /** Il segno del tempo scritto nel modulo, o null per ogni valore che non è AMRAP o EMOM. */
    private static TrainingPlanBlock.Timing timingOf(String written) {
        return java.util.Arrays.stream(TrainingPlanBlock.Timing.values()).filter(one -> one.name().equals(written))
                .findFirst().orElse(null);
    }

    /**
     * L'id dell'esercizio che il campo «Esercizio» nomina, o null se e' vuoto. Il nome e' uno dei due del catalogo o un
     * suo sinonimo ({@link CatalogLink#idNamed}). Un nome che il catalogo non ha rifiuta il salvataggio, come un numero
     * che non si legge: un vuoto al suo posto cancellerebbe il movimento senza dirlo.
     */
    private String exerciseOf(String written) {
        if (written == null || written.isBlank()) {
            return null;
        }
        // Con il blocco e quello che c'era scritto (la regola del 19/10): la scheda si salva da sola a ogni campo, e un
        // nome sbagliato in un blocco rifiuta anche il salvataggio di un altro - la frase deve dire quale.
        if (written.strip().length() > TextLimits.EXERCISE_NAME) {
            throw new BlockFields.Unreadable("plan.blocks.error.exercise").inSet(0, written);
        }
        return links.idNamed(written)
                .orElseThrow(() -> new BlockFields.Unreadable("plan.blocks.error.exercise").inSet(0, written));
    }

    /** Il campo che una chiave di rifiuto riguarda, com'era scritto. */
    private static String writtenFor(String key, PlanBlocksForm.SetRow set) {
        return switch (key) {
            case "plan.blocks.error.recovery", "plan.blocks.error.recoveryMetres" -> set.getRecovery();
            case "plan.refused.tooLong" -> set.getTarget();
            case "plan.blocks.error.reps" -> set.getReps();
            case "plan.blocks.error.kilos" -> set.getKg();
            default -> set.getAmount();
        };
    }

    private static TrainingPlanBlock.Kind kindOf(String value) {
        for (TrainingPlanBlock.Kind kind : TrainingPlanBlock.Kind.values()) {
            if (kind.name().equals(value)) {
                return kind;
            }
        }
        throw new BlockFields.Unreadable("plan.blocks.error.kind");
    }

    private static TrainingPlanBlock.Recovery recoveryOf(String value) {
        for (TrainingPlanBlock.Recovery mode : TrainingPlanBlock.Recovery.values()) {
            if (mode.name().equals(value)) {
                return mode;
            }
        }
        return null;
    }

    private static HyroxStation stationOf(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        for (HyroxStation station : HyroxStation.values()) {
            if (station.name().equals(value)) {
                return station;
            }
        }
        throw new BlockFields.Unreadable("plan.blocks.error.kind");
    }

    private void applyBlockCommand(TrainingPlan plan, String command, UUID removing) {
        if ("addBlock".equals(command) && plan.getBlocks().size() < TrainingPlan.MOST_BLOCKS) {
            addBlankBlock(plan);
        } else if (removing != null) {
            plan.removeBlock(removing);
        }
    }

    /** Un blocco di lavoro nuovo, in fondo, con una serie vuota da scrivere. */
    private void addBlankBlock(TrainingPlan plan) {
        plan.addBlock(ids.newId(), TrainingPlanBlock.Kind.WORK).update(TrainingPlanBlock.Kind.WORK,
                TrainingPlanBlock.Measure.DISTANCE, null, List.of(new TrainingPlanBlock.SetPlan(null, null, null, null)),
                ids::newId);
    }

    /** L'id dopo il prefisso del comando, o null: un comando che non e' questo, o un id che non e' un id. */
    private static UUID commandTarget(String command, String prefix) {
        if (command == null || !command.startsWith(prefix)) {
            return null;
        }
        try {
            return UUID.fromString(command.substring(prefix.length()));
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    /**
     * Creates the first real version of a schedule in one transaction.
     *
     * <p>The creation wizard now uses the same nested shape as the normal builder: each exercise
     * carries its own note, and each of its sets carries its own load and recovery. Nothing is
     * persisted until the final press, so leaving halfway through never creates an empty schedule.
     *
     * <p>All structural limits are enforced again here. A crafted request can neither create more
     * exercises nor more sets than the editor itself allows. Numeric fields arrive as strings on
     * purpose, exactly like the editor, so a half-typed decimal cannot turn the whole request into
     * a binding error.
     *
     * <p>Dal 03/11 la scheda sola della creazione guidata - quella che porta «Perché questa scheda» - prende i chili
     * dell'ultima volta nelle serie senza carico, come le schede di Myono scritte insieme ({@link #createBuilderPlans}).
     * Scritta a mano o da una foto no: senza spiegazione, resta com'era scritta.
     */
    @Transactional
    public Optional<UUID> createStarted(UUID userId, PlanSaveForm form) {
        if (plans.countByUserIdAndFromWorkoutIsNull(userId) >= MAX_PLANS_PER_USER) {
            log.warn("User {} is at the schedule limit; not creating another", userId);
            return Optional.empty();
        }
        if (form == null || form.getExercises() == null || form.getExercises().isEmpty()) {
            return Optional.empty();
        }

        TrainingPlan plan =
                new TrainingPlan(ids.newId(), userId, clean(form.getName(), "Scheda", TextLimits.PLAN_NAME));
        // La spiegazione arriva solo dalla creazione guidata, quando e' stata Myono a scrivere la
        // scheda: sulle altre strade il campo non esiste nemmeno nel modulo, e resta null.
        plan.setSummary(clean(form.getSummary(), null, 500));
        if (plan.getSummary() != null) {
            // Il perché c'è solo quando l'ha scritta Myono (la creazione guidata «Me la scrive Myono»): sua (V220).
            plan.markWrittenByMyono();
        } else if (form.isImported()) {
            // Letta da una foto (06/12, V275): fra le importate di «Scegli la scheda». Una scheda di Myono resta sua.
            plan.markImported();
        }
        int addedExercises = 0;
        // I chili dell'ultima volta della scheda di Myono, letti una volta per esercizio (sotto).
        Map<app.myono.dto.ExerciseKey, List<BigDecimal>> lastTime = new java.util.HashMap<>();

        for (PlanSaveForm.ExerciseRow row : form.getExercises()) {
            if (row == null || row.getName() == null || row.getName().isBlank()
                    || addedExercises >= WorkoutSessionService.MAX_EXERCISES_PER_SESSION) {
                continue;
            }

            TrainingPlanExercise added = addNamed(plan, userId, row.getName(),
                    clean(row.getNotes(), null, TextLimits.EXERCISE_NOTES), row.getCatalogId());
            chooseMuscle(added, row);

            int addedSets = 0;
            if (row.getSets() != null) {
                for (PlanSaveForm.SetRow set : row.getSets()) {
                    if (set == null || addedSets >= MAX_SETS_PER_EXERCISE) {
                        continue;
                    }
                    /*
                      LE RIPETIZIONI SI SALVANO, e prima no: qui passava null e il campo non esisteva
                      nemmeno nel modulo. Andava bene finche' la creazione guidata era una scheda
                      scritta a mano da zero - si battevano i carichi e si andava a memoria sul resto -
                      e ha smesso di andare bene quando Myono ha cominciato a proporla: la proposta e'
                      fatta soprattutto di ripetizioni e recuperi, perche' i carichi non li da' per
                      scelta. Buttarle via voleva dire consegnare all'atleta la meta' vuota.
                    */
                    // Il recupero come il carico: quello che non si legge e' niente, e la forma della pagina lo
                    // ferma prima. Un intervallo, «90/120», e' 90 fino a 120 (01/11).
                    app.myono.dto.SetFields.Rest typedRest = planRestOrNone(set.getRestSeconds());
                    added.addSet(ids.newId(), clean(set.getReps(), null, TextLimits.SET_REPS),
                            app.myono.dto.SetFields.weightKg(set.getWeightKg()), typedRest.seconds(), typedRest.upTo());
                    addedSets++;
                }
            }

            // The UI always starts with one set. Keep that invariant for a no-script/crafted post.
            if (addedSets == 0) {
                added.addSet(ids.newId(), null, null, null);
            }
            if (plan.getSummary() != null) {
                // La scheda sola della creazione guidata (03/11, Luca: «I chili anche in guidata»): l'ha scritta Myono, e
                // la sua spiegazione è il segno - il campo c'è solo lì. Come createBuilderPlans per due o più schede, i
                // chili dell'ultima volta nelle serie senza carico; quelli scritti nella proposta restano.
                loadsOfLastTime(userId, added, lastTime);
            }
            addedExercises++;
        }

        if (addedExercises == 0) {
            return Optional.empty();
        }
        plans.save(plan);
        exercisesWritten(userId);
        return Optional.of(plan.getId());
    }

    /**
     * Una scheda proposta, come l'ha lasciata l'editor di «Modifica o integra questa scheda».
     *
     * @param name      il nome scritto, o null per tenere quello di prima
     * @param exercises gli esercizi, con le serie; vuoto con un rifiuto
     * @param errorKey  null quando si legge, altrimenti perché no
     */
    public record EditedCard(String name, List<ScannedExercise> exercises, String errorKey) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public EditedCard {
            exercises = exercises == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exercises));
        }

        public boolean refused() {
            return errorKey != null;
        }
    }

    /**
     * L'editor della creazione letto come una scheda proposta, per «Modifica o integra questa scheda» (Luca, 14/10: <i>«comando
     * per ogni scheda con scritto "modifica o integra questa scheda" che apre form uguale a quello durante esecuzione per
     * aggiungere esercizi rep e rest»</i>). Non scrive niente: la scheda torna nella proposta, e si crea con le altre. Le
     * regole di {@link #createStarted} e i suoi tetti; in più, come ogni salvataggio di una scheda, un carico o un recupero
     * che non si legge rifiuta tutto ({@link SetFields}), invece di diventare un vuoto. L'id del catalogo che arriva dal
     * modulo lo controlla la creazione ({@code CatalogLink}).
     */
    public static EditedCard editedCard(PlanSaveForm form) {
        List<ScannedExercise> exercises = new ArrayList<>();
        if (form != null && form.getExercises() != null) {
            for (PlanSaveForm.ExerciseRow row : form.getExercises()) {
                if (row == null || row.getName() == null || row.getName().isBlank()) {
                    continue;
                }
                if (exercises.size() >= WorkoutSessionService.MAX_EXERCISES_PER_SESSION) {
                    break;
                }
                List<ScannedSet> sets = new ArrayList<>();
                for (PlanSaveForm.SetRow set : row.getSets() == null ? List.<PlanSaveForm.SetRow>of() : row.getSets()) {
                    if (set == null || sets.size() >= MAX_SETS_PER_EXERCISE) {
                        continue;
                    }
                    if (SetFields.unreadableWeight(set.getWeightKg())) {
                        return new EditedCard(null, List.of(), "plan.refused.weight");
                    }
                    if (SetFields.unreadablePlanRest(set.getRestSeconds())) {
                        return new EditedCard(null, List.of(), "plan.refused.rest");
                    }
                    SetFields.Rest typedRest = SetFields.planRest(set.getRestSeconds());
                    sets.add(new ScannedSet(clean(set.getReps(), null, TextLimits.SET_REPS),
                            SetFields.weightKg(set.getWeightKg()), typedRest.seconds(), typedRest.upTo()));
                }
                if (sets.isEmpty()) {
                    sets.add(new ScannedSet(null, null, null));
                }
                exercises.add(new ScannedExercise(clean(row.getName(), null, TextLimits.EXERCISE_NAME), sets,
                        clean(row.getNotes(), null, TextLimits.EXERCISE_NOTES), row.getCatalogId(),
                        MuscleWork.groupNamed(row.getMuscle()).map(Enum::name).orElse(null),
                        Boolean.TRUE.equals(row.getSingleLimb()), app.myono.model.Effort.ofForm(row.getEffort())));
            }
        }
        if (exercises.isEmpty()) {
            return new EditedCard(null, List.of(), "plan.refused.exerciseName");
        }
        return new EditedCard(form == null ? null : clean(form.getName(), null, TextLimits.PLAN_NAME),
                List.copyOf(exercises), null);
    }

    /**
     * Le schede proposte da Myono (il builder, 04/10), tutte insieme, in una transazione: nessuna divisione scritta a
     * metà, perché la capienza e ogni limite di struttura si controllano prima di salvare la prima scheda. Con «Perché
     * questa scheda» e le note di esecuzione di ogni esercizio, che la proposta mostra prima della creazione; e dal 03/11
     * con i chili dell'ultima volta nelle serie senza carico di un esercizio già fatto, come l'editor a un esercizio che
     * prende il nome. È anche la strada delle schede che mancano a un piano ({@link GymBuilder#writeForAPlan}), della
     * scheda del test di forza e, dal 28/11, delle schede confermate in chat: fino ad allora la chat aveva una strada
     * sua ({@code createCoachPlans}), che buttava il perché, le note e ogni carico, perché le sue schede il modello le
     * scriveva con nomi liberi. Ora le progetta lo stesso coach da ogni ingresso ({@link GymDesigner}), che un carico
     * non lo scrive mai.
     *
     * @return quello che ha scritto, con gli id delle schede nell'ordine dei giorni, o vuoto quando la bozza non è
     *         valida o l'atleta non ha posto per altre schede
     */
    @Transactional
    public Optional<CoachPlansWritten> createBuilderPlans(UUID userId, List<CoachPlanDraft> drafts) {
        if (drafts == null || drafts.isEmpty()
                || drafts.size() > MAX_COACH_PLANS_PER_DRAFT
                || plans.countByUserIdAndFromWorkoutIsNull(userId) + drafts.size() > MAX_PLANS_PER_USER) {
            return Optional.empty();
        }
        for (CoachPlanDraft draft : drafts) {
            if (draft == null || draft.exercises() == null || draft.exercises().isEmpty()
                    || draft.exercises().size() > WorkoutSessionService.MAX_EXERCISES_PER_SESSION
                    || draft.exercises().stream().anyMatch(exercise ->
                            exercise == null || exercise.name() == null
                                    || exercise.name().isBlank() || exercise.sets() == null
                                    || exercise.sets().isEmpty()
                                    || exercise.sets().size() > MAX_SETS_PER_EXERCISE
                                    || exercise.sets().stream()
                                            .anyMatch(java.util.Objects::isNull))) {
                return Optional.empty();
            }
        }

        List<TrainingPlan> created = new ArrayList<>(drafts.size());
        int exerciseCount = 0;
        // Lo stesso esercizio in due schede si legge una volta: i chili dell'ultima volta per esercizio, non per riga.
        Map<app.myono.dto.ExerciseKey, List<BigDecimal>> lastTime = new java.util.HashMap<>();
        for (CoachPlanDraft draft : drafts) {
            TrainingPlan plan =
                    new TrainingPlan(ids.newId(), userId, clean(draft.name(), "Scheda", TextLimits.PLAN_NAME));
            // Ogni bozza qui l'ha scritta Myono: l'ingresso, un piano, il test di forza, la chat (V220).
            plan.markWrittenByMyono();
            plan.setSummary(clean(draft.summary(), null, 500));
            for (ScannedExercise exercise : draft.exercises()) {
                // L'id c'e' quando l'esercizio viene dal catalogo (le schede del coach, GymDesigner): la scheda nasce
                // collegata per scelta. Senza, come nella scheda del test di forza, il nome si collega da se'.
                TrainingPlanExercise added = addNamed(plan, userId, exercise.name(),
                        clean(exercise.notes(), null, TextLimits.EXERCISE_NOTES), exercise.catalogId());
                added.effort(exercise.effort());
                for (ScannedSet set : exercise.sets()) {
                    if (set == null) {
                        continue;
                    }
                    String reps = clean(set.reps(), null, TextLimits.SET_REPS);
                    // Il carico c'e' solo quando l'atleta l'ha scritto lui con «Modifica o integra questa scheda»
                    // (14/10): Myono non ne propone mai.
                    added.addSet(ids.newId(), reps, set.weightKg(),
                            rest.fillIfMissing(reps, set.restSeconds()),
                            set.restSeconds() == null ? null : set.restUpToSeconds());
                }
                // Come nell'editor (03/11, Luca: «myono deve creare delle vere e proprie schede con l'editor,
                // eseguibili»): un esercizio già fatto porta i chili dell'ultima volta nelle serie senza carico,
                // la regola di «+ Aggiungi esercizio» e di «Sostituisci» (loadsOfLastTime). I chili sono
                // dell'atleta, non di Myono: il modello continua a non proporne.
                loadsOfLastTime(userId, added, lastTime);
                exerciseCount++;
            }
            created.add(plan);
        }
        plans.saveAll(created);
        exercisesWritten(userId);
        int exercises = exerciseCount;
        app.myono.util.AfterCommit.run(() -> log.info("Stored {} confirmed coach gym plans with {} exercises for user {}",
                created.size(), exercises, userId));
        return Optional.of(new CoachPlansWritten(created.size(), exerciseCount,
                created.stream().map(TrainingPlan::getId).toList()));
    }

    /**
     * Elimina una scheda, se nessun piano aperto la usa: <i>«una scheda usata da un piano attivo non si elimina finche'
     * non la si toglie dal piano»</i> (decisione 2 dell'08/10, DA-FARE §37). Eliminata, i giorni dei piani chiusi che la
     * usavano se ne vanno con lei (V150, {@code ON DELETE CASCADE}).
     *
     * @return false quando un piano aperto la usa, e la scheda resta
     */
    @Transactional
    public boolean delete(UUID userId, UUID planId) {
        if (weekDays.usedByAnOpenPlan(userId, planId)) {
            return false;
        }
        plans.findByIdAndUserId(planId, userId).ifPresent(plan -> {
            plans.delete(plan);
            log.info("Training plan {} deleted for user {}", planId, userId);
        });
        return true;
    }

    /**
     * Il nome con cui nasce una carta senza nome, qui e nella seduta in corso.
     *
     * <p>«Nuovo esercizio» e non «Esercizio»: non è più solo il ripiego di un nome lasciato in
     * bianco, è il nome con cui una carta <b>nasce</b> — e una carta che si chiama «Esercizio» non
     * dice a chi la guarda che tocca a lui darle un nome.
     *
     * <p>Pubblica perché la stessa carta si crea da due schermate, il costruttore e l'allenamento
     * in corso, e da quando i due comandi fanno la stessa cosa devono anche dire la stessa cosa:
     * due costanti con lo stesso testo restano uguali solo finché nessuno tocca la prima.
     */
    public static final String NEW_EXERCISE_NAME = "Nuovo esercizio";

    /**
     * Aggiunge un esercizio alla scheda: «Nuovo esercizio», con dentro una serie vuota.
     *
     * <p>Prendeva nome, note e le serie gia' composte, perche' il comando apriva un modulo da
     * compilare. Adesso crea e basta — <i>"aggiungi esercizio deve creare direttamente una nuova
     * card con nome Nuovo esercizio con una serie vuota, se la apri puoi modificarla"</i> — e tutto
     * quello che c'era in quel modulo si scrive aprendo la carta, dove lo si corregge comunque.
     *
     * <p><b>Restituisce l'id della carta creata</b>, che e' come la pagina sa quale aprire: "e la
     * card deve essere aperta". Deciso dal server e non dallo script, quindi vale anche senza
     * JavaScript - dove la risposta e' un redirect con l'ancora su quella stessa carta.
     *
     * <p><b>Una serie vuota e non zero.</b> Un esercizio senza serie e' una carta che non dice
     * niente e su cui il primo gesto e' sempre lo stesso: aggiungere la riga. Vuota perche' i numeri
     * sono esattamente cio' che l'atleta sta per scrivere, ed e' gia' il contenuto normale di una
     * scheda appena nata.
     *
     * <p><b>E si ferma dove si ferma la seduta</b> (scan S-109): una scheda piena restituisce vuoto e
     * non scrive niente. Il «+» e' un bottone, e un bottone e' qualcosa che un ritentativo bloccato
     * preme in un ciclo; il numero e' quello della seduta, che nasce copiando la scheda.
     */
    @Transactional
    public java.util.Optional<UUID> addExercise(UUID userId, UUID planId) {
        return plans.findByIdAndUserId(planId, userId)
                .filter(plan -> plan.getExercises().size() < WorkoutSessionService.MAX_EXERCISES_PER_SESSION)
                .map(plan -> {
                    TrainingPlanExercise added = plan.addExercise(ids.newId(), exerciseName(null), null);
                    added.addSet(ids.newId(), null, null, null);
                    return added.getId();
                });
    }

    /**
     * Gli esercizi scelti nel catalogo con i filtri, in fondo alla scheda (25/11, Luca: «Filtri adesso», e il «+» che apre
     * il catalogo: «5 ok»): uno per id, con il nome nella lingua dell'atleta, collegato per scelta, e come si esegue nelle
     * note, come «Sostituisci»; o il nome scritto nella ricerca, che passa da {@link #addNamed} come ogni nome scritto. Ognuno
     * con una serie vuota come il «+» di sempre, e i carichi dell'ultima volta se l'esercizio è già stato fatto. Un id che il
     * catalogo non offre (ritirato, sconosciuto, ripetuto) si salta; ci si ferma al tetto della scheda.
     *
     * @param language «it» o «en», la lingua della pagina
     * @return la prima carta nuova, o vuoto quando la scheda non è dell'atleta, è piena, o non c'era niente da aggiungere
     */
    @Transactional
    public java.util.Optional<UUID> addFromCatalog(UUID userId, UUID planId, List<String> catalogIds, String name,
            String language) {
        TrainingPlan plan = plans.findByIdAndUserId(planId, userId).orElse(null);
        if (plan == null) {
            return java.util.Optional.empty();
        }
        List<TrainingPlanExercise> added = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String id : catalogIds == null ? List.<String>of() : catalogIds) {
            app.myono.dto.CatalogExercise chosen = links.valid(id).orElse(null);
            if (chosen == null || !seen.add(chosen.id())
                    || plan.getExercises().size() >= WorkoutSessionService.MAX_EXERCISES_PER_SESSION) {
                continue;
            }
            TrainingPlanExercise exercise = plan.addExercise(ids.newId(), exerciseName(chosen.name(language)),
                    clean(chosen.cue(language), null, TextLimits.EXERCISE_NOTES));
            link(exercise, new CatalogLink.Link(chosen.id(), app.myono.model.CatalogLinkedBy.CHOICE));
            added.add(exercise);
        }
        if (name != null && !name.isBlank()
                && plan.getExercises().size() < WorkoutSessionService.MAX_EXERCISES_PER_SESSION) {
            added.add(addNamed(plan, userId, name, null, null));
        }
        for (TrainingPlanExercise exercise : added) {
            exercise.addSet(ids.newId(), null, null, null);
            loadsOfLastTime(userId, exercise);
        }
        if (added.isEmpty()) {
            return java.util.Optional.empty();
        }
        exercisesWritten(userId);
        return java.util.Optional.of(added.get(0).getId());
    }

    /**
     * Un esercizio con il suo nome e le sue serie, in fondo alla scheda: l'aggiunta che il coach propone in chat e l'atleta
     * conferma ({@code CoachGestures}, 04/11). Il «+» della pagina aggiunge una riga vuota e poi l'atleta scrive; qui il nome
     * arriva già, e passa da {@link #addNamed} come ogni altra strada (il nome del catalogo, il collegamento), con i carichi
     * dell'ultima volta e il recupero delle ripetizioni. Lo stesso tetto del «+».
     *
     * @return l'id della riga nuova, o vuoto quando la scheda non è dell'atleta o è piena
     */
    @Transactional
    public java.util.Optional<UUID> addNamedExercise(UUID userId, UUID planId, String name, int sets, String reps) {
        return plans.findByIdAndUserId(planId, userId)
                .filter(plan -> plan.getExercises().size() < WorkoutSessionService.MAX_EXERCISES_PER_SESSION)
                .map(plan -> {
                    TrainingPlanExercise added = addNamed(plan, userId, name, null, null);
                    String written = clean(reps, null, TextLimits.SET_REPS);
                    for (int i = 0; i < Math.min(sets, WorkoutSessionService.MAX_SETS_PER_EXERCISE); i++) {
                        added.addSet(ids.newId(), written, null, rest.suggestFor(written));
                    }
                    loadsOfLastTime(userId, added);
                    exercisesWritten(userId);
                    return added.getId();
                });
    }

    @Transactional
    public void removeExercise(UUID userId, UUID planId, UUID exerciseId) {
        plans.findByIdAndUserId(planId, userId).ifPresent(plan -> plan.removeExercise(exerciseId));
    }

    /**
     * L'ordine di tutti gli esercizi, come l'atleta l'ha lasciato trascinando la presa in «Riordina» (Luca, 05/10:
     * <i>«il riordina ... deve avere il solito simbolo per trascinare»</i>). Arriva l'elenco intero, nell'ordine delle
     * righe sulla pagina: un id che non è di questa scheda non si trova e non conta, e le voci che l'elenco non nomina
     * restano dopo, nel loro ordine ({@link TrainingPlan#reorderExercises}). La proprietà è nella lettura della scheda.
     */
    @Transactional
    public void orderExercises(UUID userId, UUID planId, List<UUID> ids) {
        plans.findByIdAndUserId(planId, userId).ifPresent(plan -> plan.reorderExercises(ids));
    }

    /**
     * L'ordine dei blocchi di una scheda a blocchi, dalla presa di «Riordina» (09/10): come {@link #orderExercises}. La
     * proprietà è nella lettura della scheda.
     */
    @Transactional
    public void orderBlocks(UUID userId, UUID planId, List<UUID> ids) {
        plans.findByIdAndUserId(planId, userId).ifPresent(plan -> plan.reorderBlocks(ids));
    }

    /** Un blocco su o giù di un posto: le frecce di «Riordina» senza script, come {@link #moveExercise}. */
    @Transactional
    public void moveBlock(UUID userId, UUID planId, UUID blockId, boolean up) {
        plans.findByIdAndUserId(planId, userId).ifPresent(plan -> plan.moveBlock(blockId, up));
    }

    /**
     * Sposta un esercizio di un posto, su o giù: le frecce della vista «Riordina», per chi non ha lo script e quindi
     * non trascina (05/10). Con lo script si trascina la presa, e l'ordine arriva intero ({@link #orderExercises}).
     *
     * <p>Lo scambio con il vicino, nell'elenco della scheda - un id che non è suo non c'è - e al bordo dell'elenco non
     * succede niente.
     */
    @Transactional
    public void moveExercise(UUID userId, UUID planId, UUID exerciseId, boolean up) {
        plans.findByIdAndUserId(planId, userId).ifPresent(plan -> {
            List<UUID> order = new ArrayList<>(plan.getExercises().stream().map(TrainingPlanExercise::getId).toList());
            int here = order.indexOf(exerciseId);
            int there = up ? here - 1 : here + 1;
            if (here < 0 || there < 0 || there >= order.size()) {
                return;
            }
            java.util.Collections.swap(order, here, there);
            plan.reorderExercises(order);
        });
    }

    /**
     * Opens one more blank set at the end of an exercise.
     *
     * <p>It used to take reps, load and rest, because the way to add a set was to type them into a
     * row of fields and press a button. Now the row of fields <em>is</em> the set: the "+" opens a
     * blank one and the athlete types into it, so there is nothing left for this to carry.
     *
     * <p>Blank all the way down, rest included, for the reason in {@link #addExercise}: the textbook
     * rest is filled in at the save, when there are reps to read it from.
     *
     * <p>Up to the session's ceiling of sets, and nothing past it, for the reason in
     * {@link #addExercise} (scan S-109): false, and the page says so (26/09 - it was silent).
     *
     * @return true when a set was added
     */
    @Transactional
    public boolean addSet(UUID userId, UUID planId, UUID exerciseId) {
        return plans.findByIdAndUserId(planId, userId)
                .flatMap(plan -> plan.exercise(exerciseId))
                .filter(exercise -> exercise.getSets().size() < WorkoutSessionService.MAX_SETS_PER_EXERCISE)
                .map(exercise -> exercise.addSet(ids.newId(), null, null, null) != null)
                .orElse(false);
    }

    @Transactional
    public void removeSet(UUID userId, UUID planId, UUID exerciseId, UUID setId) {
        plans.findByIdAndUserId(planId, userId)
                .flatMap(plan -> plan.exercise(exerciseId))
                .ifPresent(exercise -> exercise.removeSet(setId));
    }

    /**
     * Applies every edit on the builder in one go: the name, the exercises, the sets.
     *
     * <p>The page had a Save button per row - one for the schedule's name, one under each exercise,
     * one on every set. A session of five exercises with four sets each was twenty-six presses and
     * twenty-six round trips, and three weights corrected in a row was three chances to walk away
     * having saved two of them. One button at the end, and this is what it calls.
     *
     * <p>One transaction, so a schedule cannot be left half-changed, and the plan is loaded once
     * rather than once per row: the old path re-read it twenty-six times.
     *
     * <p><b>All or nothing.</b> A value out of its bounds refuses the whole save before anything is
     * written ({@link #refusalOf}), and the caller hands the sheet back as it was typed. It used to
     * read «5000 kg» as «no load» and write that over the 62,5 the set had, under «Scheda salvata»
     * (browser check of cut 4a, 26/09, D1).
     *
     * <p><b>Every id is checked against this athlete's own plan.</b> The ids come off the form, so
     * they are input like any other: an exercise id belonging to somebody else is not found on this
     * plan and the row is skipped, silently and harmlessly. Nothing here can reach outside the plan
     * it was given.
     *
     * <p>Rows the form does not mention are left alone rather than deleted - on the field-by-field
     * save. Removing a set is what the × is for, and a save that quietly dropped whatever the browser
     * failed to submit would be the worst possible reading of a network hiccup.
     *
     * @return why nothing was written, or empty when the form was saved (or there was no such plan)
     */
    @Transactional
    public Optional<Refusal> saveAll(UUID userId, UUID planId, PlanSaveForm form) {
        if (form == null) {
            return Optional.empty();
        }
        Optional<Refusal> refused = refusalOf(form);
        if (refused.isPresent()) {
            log.info("Plan {} not saved for user {}: {}", planId, userId, refused.get().messageKey());
            return refused;
        }
        plans.findByIdAndUserId(planId, userId).ifPresent(plan -> {
            String name = clean(form.getName(), plan.getName(), TextLimits.PLAN_NAME);
            if (!name.equals(plan.getName())) {
                plan.rename(name);
            }
            // La lettura dei muscoli guarda solo i nomi cambiati: un carico scritto non ha niente da farle
            // leggere, e la pagina ora salva a ogni campo lasciato (critica dell'architetto, 05/10).
            if (mergeFields(plan, userId, form)) {
                exercisesWritten(userId);
            }
            log.info("Plan {} saved for user {}: {} exercises", planId, userId,
                    form.getExercises() == null ? 0 : form.getExercises().size());
        });
        return Optional.empty();
    }

    /**
     * «Salva modifiche» → «Applica a questa scheda» per la palestra (04/12, DA-FARE §120; Luca: <i>«un bottone "salva modifiche"
     * che appare solo quando si modifica qualcosa, salvando deve chiedere se crearne una nuova con le modifiche o applicare le
     * modifiche a quella»</i>, per <i>«tutte le schede in app, anche schede palestra»</i>). Arriva la scheda intera, nel suo
     * ordine, come la scrive l'editor della creazione: un esercizio con l'id di una voce della scheda la riscrive - il nome con
     * il suo collegamento al catalogo, le note, le serie per id - e tiene il suo id, cioè la storia dei carichi e la lettura dei
     * muscoli; una riga senza id è una voce nuova, con i chili dell'ultima volta nelle serie vuote; una voce che il modulo non
     * manda se ne va. Lo stesso per le serie di una voce.
     * Tutto o niente, con i limiti di {@link #saveAll}: un numero fuori misura rifiuta, e niente è scritto. Un id che non è della
     * scheda non si trova, e la sua riga è una voce nuova: il controllo dell'atleta è nella lettura della scheda.
     *
     * @return perché niente è scritto, o vuoto se è scritto (o se la scheda non è dell'atleta, o non è di palestra)
     */
    @Transactional
    public Optional<Refusal> rewriteGym(UUID userId, UUID planId, PlanSaveForm form) {
        Optional<TrainingPlan> found = plans.findByIdAndUserId(planId, userId);
        if (found.isEmpty() || found.get().getSport().usesBlocks() || form == null) {
            return Optional.empty();
        }
        Optional<Refusal> refused = refusalOf(form);
        if (refused.isPresent()) {
            return refused;
        }
        List<PlanSaveForm.ExerciseRow> rows = form.getExercises() == null ? List.of() : form.getExercises().stream()
                .filter(java.util.Objects::nonNull).limit(WorkoutSessionService.MAX_EXERCISES_PER_SESSION).toList();
        if (rows.isEmpty()) {
            return Optional.of(new Refusal("plan.refused.keepOne", null));
        }
        TrainingPlan plan = found.get();
        String name = clean(form.getName(), plan.getName(), TextLimits.PLAN_NAME);
        if (!name.equals(plan.getName())) {
            plan.rename(name);
        }
        java.util.Set<UUID> kept = new java.util.HashSet<>();
        rows.stream().map(PlanSaveForm.ExerciseRow::getId)
                .filter(id -> id != null && plan.exercise(id).isPresent()).forEach(kept::add);
        plan.getExercises().stream().map(TrainingPlanExercise::getId).filter(id -> !kept.contains(id)).toList()
                .forEach(plan::removeExercise);
        List<UUID> order = new ArrayList<>();
        java.util.Set<UUID> written = new java.util.HashSet<>();
        Map<app.myono.dto.ExerciseKey, List<BigDecimal>> read = new java.util.HashMap<>();
        for (PlanSaveForm.ExerciseRow row : rows) {
            UUID id = row.getId();
            TrainingPlanExercise item;
            boolean fresh = !(id != null && kept.contains(id) && written.add(id));
            if (!fresh) {
                item = plan.exercise(id).orElseThrow();
                String before = item.getName();
                app.myono.dto.ExerciseKey was = item.key();
                item.update(exerciseName(row.getName()), clean(row.getNotes(), null, TextLimits.EXERCISE_NOTES));
                links.follow(item, before, row.getCatalogId(), userId);
                if (!item.key().equals(was)) {
                    item.setCoachRaiseStep(null);
                    item.variant(null);
                }
            } else {
                item = addNamed(plan, userId, row.getName(), clean(row.getNotes(), null, TextLimits.EXERCISE_NOTES),
                        row.getCatalogId());
            }
            chooseMuscle(item, row);
            writeTheSets(item, row);
            if (fresh) {
                // Una voce nuova, come «+ Aggiungi esercizio» della carta di prima: se l'esercizio è già stato fatto, i chili
                // dell'ultima volta nelle serie lasciate vuote. Una voce che resta no: un carico tolto a mano resta tolto.
                loadsOfLastTime(userId, item, read);
            }
            order.add(item.getId());
        }
        plan.reorderExercises(order);
        exercisesWritten(userId);
        events.publishEvent(new ScheduleSaved(userId, planId));
        log.info("Gym plan {} rewritten: {} exercises", plan.getId(), rows.size());
        return Optional.empty();
    }

    /**
     * Le serie di una voce come le manda il modulo intero ({@link #rewriteGym}): quelle con l'id di una serie della voce si
     * riscrivono, le altre si aggiungono in fondo, e quelle che il modulo non manda se ne vanno. Almeno una resta.
     */
    private void writeTheSets(TrainingPlanExercise item, PlanSaveForm.ExerciseRow row) {
        List<PlanSaveForm.SetRow> sets = row.getSets() == null ? List.of() : row.getSets().stream()
                .filter(java.util.Objects::nonNull).limit(WorkoutSessionService.MAX_SETS_PER_EXERCISE).toList();
        java.util.Set<UUID> kept = new java.util.HashSet<>();
        sets.stream().map(PlanSaveForm.SetRow::getId).filter(id -> id != null && item.set(id).isPresent())
                .forEach(kept::add);
        item.getSets().stream().map(app.myono.model.TrainingPlanSet::getId).filter(id -> !kept.contains(id)).toList()
                .forEach(item::removeSet);
        java.util.Set<UUID> written = new java.util.HashSet<>();
        for (PlanSaveForm.SetRow setRow : sets) {
            String reps = clean(setRow.getReps(), null, TextLimits.SET_REPS);
            BigDecimal weight = app.myono.dto.SetFields.weightKg(setRow.getWeightKg());
            app.myono.dto.SetFields.Rest typedRest = planRestOrNone(setRow.getRestSeconds());
            Short restSeconds = rest.fillIfMissing(reps, typedRest.seconds());
            if (setRow.getId() != null && kept.contains(setRow.getId()) && written.add(setRow.getId())) {
                item.set(setRow.getId()).ifPresent(value -> value.update(reps, weight, restSeconds, typedRest.upTo()));
            } else {
                item.addSet(ids.newId(), reps, weight, restSeconds, typedRest.upTo());
            }
        }
        if (item.getSets().isEmpty()) {
            item.addSet(ids.newId(), null, null, null);
        }
    }

    /**
     * «Salva modifiche» → «Crea una nuova scheda» per la palestra (04/12): una scheda nuova con quello che c'è nel modulo, con
     * le regole e il tetto della creazione ({@link #createStarted}); quella aperta resta com'era. Gli id delle righe non contano.
     * Prima, i limiti di «Applica» ({@link #refusalOf}): la creazione legge un numero fuori misura come «niente», e la copia
     * avrebbe perso un carico scritto male invece di dirlo.
     *
     * @return la scheda nata; o la frase del rifiuto, quella del tetto delle schede, o nessuna delle due se la scheda di partenza
     *         non è dell'atleta
     */
    @Transactional
    public BlocksCreated copyGym(UUID userId, UUID planId, PlanSaveForm form) {
        if (form == null || plans.findByIdAndUserId(planId, userId).filter(plan -> !plan.getSport().usesBlocks()).isEmpty()) {
            return new BlocksCreated(null, null);
        }
        Optional<Refusal> refused = refusalOf(form);
        if (refused.isPresent()) {
            return new BlocksCreated(null, refused.get().messageKey());
        }
        return createStarted(userId, form).map(id -> new BlocksCreated(id, null))
                .orElseGet(() -> new BlocksCreated(null, "plan.copy.full"));
    }

    /**
     * Perché il foglio non si salva così com'è: la frase da mostrare, e l'esercizio da aprire perché
     * la si trovi accanto al campo (null quando il campo è il nome della scheda, in cima al foglio).
     */
    public record Refusal(String messageKey, UUID exerciseId) {
    }

    /**
     * Il primo valore del foglio che il server non scrive, o vuoto se si scrive tutto.
     *
     * <p><b>Si rifiuta, non si tronca e non si azzera</b> (26/09): un carico o un recupero fuori
     * scala o illeggibile, un nome svuotato - della scheda o di un esercizio - un testo più lungo del
     * suo campo, più serie o esercizi di quanti una seduta ne apra. Erano tutti letti come «niente» o
     * tagliati, e il salva completo scriveva quel niente sopra a quello che c'era. Un campo lasciato
     * vuoto è un'altra cosa - un carico vuoto è un corpo libero - e si salva.
     *
     * <p>Le ripetizioni sono testo per costruzione («8-10», «max», «cedimento»): lì una parola non è
     * un errore, e l'unico limite è la lunghezza. Un nome che il modulo non manda ({@code null}) non
     * si tocca: lo mandano solo il foglio e i comandi che se lo portano dietro.
     */
    static Optional<Refusal> refusalOf(PlanSaveForm form) {
        String name = form.getName();
        if (name != null && name.isBlank()) {
            return refuse("plan.refused.name", null);
        }
        if (name != null && name.strip().length() > TextLimits.PLAN_NAME) {
            return refuse("plan.refused.tooLong", null);
        }
        List<PlanSaveForm.ExerciseRow> rows = form.getExercises() == null ? List.of()
                : form.getExercises().stream().filter(java.util.Objects::nonNull).toList();
        if (rows.size() > WorkoutSessionService.MAX_EXERCISES_PER_SESSION) {
            return refuse("plan.exercise.full", null);
        }
        for (PlanSaveForm.ExerciseRow row : rows) {
            Optional<String> why = refusalOf(row);
            if (why.isPresent()) {
                return refuse(why.get(), row.getId());
            }
        }
        return Optional.empty();
    }

    /** Il primo valore di un esercizio che non si scrive: il nome, la nota, le serie. */
    private static Optional<String> refusalOf(PlanSaveForm.ExerciseRow row) {
        if (row.getName() == null || row.getName().isBlank()) {
            return Optional.of("plan.refused.exerciseName");
        }
        if (row.getName().strip().length() > TextLimits.EXERCISE_NAME
                || longerThan(row.getNotes(), TextLimits.EXERCISE_NOTES)) {
            return Optional.of("plan.refused.tooLong");
        }
        List<PlanSaveForm.SetRow> sets = row.getSets() == null ? List.of()
                : row.getSets().stream().filter(java.util.Objects::nonNull).toList();
        if (sets.size() > WorkoutSessionService.MAX_SETS_PER_EXERCISE) {
            return Optional.of("plan.set.full");
        }
        for (PlanSaveForm.SetRow set : sets) {
            if (longerThan(set.getReps(), TextLimits.SET_REPS)) {
                return Optional.of("plan.refused.tooLong");
            }
            // La stessa domanda che fa la seduta (SetFields.anyUnreadable): una regola, due chiamanti.
            if (app.myono.dto.SetFields.unreadableWeight(set.getWeightKg())) {
                return Optional.of("plan.refused.weight");
            }
            if (app.myono.dto.SetFields.unreadablePlanRest(set.getRestSeconds())) {
                return Optional.of("plan.refused.rest");
            }
        }
        return Optional.empty();
    }

    private static Optional<Refusal> refuse(String messageKey, UUID exerciseId) {
        return Optional.of(new Refusal(messageKey, exerciseId));
    }

    private static boolean longerThan(String value, int limit) {
        return value != null && value.strip().length() > limit;
    }

    /**
     * Scrive i campi che il modulo porta, riga per riga: una carta della scheda manda il suo esercizio,
     * il titolo il solo nome. Una riga che il modulo non nomina non si tocca e non si toglie: togliere
     * è il mestiere delle X, e un salvataggio che cancellasse quello che il browser non ha mandato
     * sarebbe la peggiore lettura di un intoppo di rete.
     *
     * @return vero se un nome è cambiato, cioè se c'è qualcosa da far leggere ({@link ExerciseReader})
     */
    private boolean mergeFields(TrainingPlan plan, UUID userId, PlanSaveForm form) {
        if (form.getExercises() == null) {
            return false;
        }
        boolean renamed = false;
        for (PlanSaveForm.ExerciseRow row : form.getExercises()) {
            if (row == null || row.getId() == null) {
                continue;
            }
            TrainingPlanExercise item = plan.exercise(row.getId()).orElse(null);
            if (item != null) {
                String before = item.getName();
                app.myono.dto.ExerciseKey was = item.key();
                item.update(exerciseName(row.getName()), clean(row.getNotes(), null, TextLimits.EXERCISE_NOTES));
                links.follow(item, before, row.getCatalogId(), userId);
                renamed |= !item.getName().equals(before) | chooseMuscle(item, row);
                if (!item.key().equals(was)) {
                    // Un altro esercizio sulla stessa riga: il consiglio di salire e la variante erano di quello di prima.
                    item.setCoachRaiseStep(null);
                    item.variant(null);
                }
                if (row.getSets() == null) {
                    continue;
                }
                for (PlanSaveForm.SetRow setRow : row.getSets()) {
                    if (setRow == null || setRow.getId() == null) {
                        continue;
                    }
                    String reps = clean(setRow.getReps(), null, TextLimits.SET_REPS);
                    BigDecimal weight = app.myono.dto.SetFields.weightKg(setRow.getWeightKg());
                    app.myono.dto.SetFields.Rest typedRest = planRestOrNone(setRow.getRestSeconds());
                    item.set(setRow.getId()).ifPresent(value -> value.update(reps, weight,
                            rest.fillIfMissing(reps, typedRest.seconds()), typedRest.upTo()));
                }
                if (NEW_EXERCISE_NAME.equals(before) && !NEW_EXERCISE_NAME.equals(item.getName())) {
                    // «+ Aggiungi esercizio» ha preso un nome: se l'esercizio è già stato fatto, i chili dell'ultima
                    // volta nelle serie ancora vuote. Solo qui e con «Sostituisci»: a ogni rinomina, un nome salvato a
                    // metà («Squat», riempito a 120) e poi finito («Squat bulgaro») resterebbe a 120 (l'architetto).
                    loadsOfLastTime(userId, item);
                }
            }
        }
        return renamed;
    }

    /**
     * I chili dell'ultima volta che l'esercizio di questa riga è stato fatto, serie per serie, nelle serie senza un
     * carico: mai sopra a uno scritto. Una serie in più di quelle fatte l'ultima volta resta vuota.
     */
    private void loadsOfLastTime(UUID userId, TrainingPlanExercise exercise) {
        loadsOfLastTime(userId, exercise, new java.util.HashMap<>());
    }

    /**
     * Come sopra, con le letture già fatte in {@code read}: le schede scritte insieme da Myono (il builder, le schede che
     * mancano a un piano) chiedono una volta per esercizio, non una per riga.
     */
    private void loadsOfLastTime(UUID userId, TrainingPlanExercise exercise,
            Map<app.myono.dto.ExerciseKey, List<BigDecimal>> read) {
        List<BigDecimal> last = read.computeIfAbsent(exercise.key(), key -> history.lastLoads(userId, key));
        for (int i = 0; i < exercise.getSets().size() && i < last.size(); i++) {
            app.myono.model.TrainingPlanSet set = exercise.getSets().get(i);
            if (set.getWeightKg() == null) {
                set.update(set.getReps(), last.get(i), set.getRestSeconds());
            }
        }
    }

    /**
     * Una scheda fotografata, pronta per l'editor della creazione guidata: niente si salva qui (19/10).
     *
     * <p>Luca, con una scheda appena letta da uno screenshot: <i>«deve sempre chiedermi di fargli un titolo e scegliere alla
     * fine se salvarla o modificarla come quando la scrivo io»</i>. Fino ad allora la foto creava subito una scheda chiamata
     * «Scheda» e apriva la sua pagina. Adesso riempie il passo «Nome ed esercizi» di «La scrivo io», con il nome vuoto (si
     * chiede, come scrivendola), e la scheda nasce con «Crea scheda» da {@link #createStarted}, che rilegge tutto e collega i
     * nomi al catalogo come per una scheda scritta a mano.
     *
     * <p>I tetti sono quelli di una scheda (esercizi, serie, testo delle ripetizioni), e un recupero che la foto non dice
     * prende quello delle ripetizioni ({@link RestPeriod#fillIfMissing}), come prima. Vuoto quando l'atleta ha gia' tutte
     * le schede che puo' avere, o la foto non ha esercizi con un nome: allora la foto non si legge per niente.
     */
    public Optional<PlanDraftView> scannedDraft(UUID userId, List<ScannedExercise> scanned) {
        if (isFull(userId) || scanned == null) {
            return Optional.empty();
        }
        List<ScannedExercise> rows = new ArrayList<>();
        for (ScannedExercise exercise : scanned) {
            if (exercise == null || exercise.name() == null || exercise.name().isBlank()
                    || rows.size() >= WorkoutSessionService.MAX_EXERCISES_PER_SESSION) {
                continue;
            }
            List<ScannedSet> sets = new ArrayList<>();
            for (ScannedSet set : exercise.sets() == null ? List.<ScannedSet>of() : exercise.sets()) {
                if (set == null || sets.size() >= MAX_SETS_PER_EXERCISE) {
                    continue;
                }
                String reps = clean(set.reps(), null, TextLimits.SET_REPS);
                sets.add(new ScannedSet(reps, set.weightKg(), rest.fillIfMissing(reps, set.restSeconds()),
                        set.restSeconds() == null ? null : set.restUpToSeconds()));
            }
            if (sets.isEmpty()) {
                sets.add(new ScannedSet(null, null, null));
            }
            rows.add(new ScannedExercise(clean(exercise.name(), null, TextLimits.EXERCISE_NAME), sets,
                    clean(exercise.notes(), null, TextLimits.EXERCISE_NOTES)));
        }
        return rows.isEmpty() ? Optional.empty() : Optional.of(new PlanDraftView("", null, rows));
    }

    /** Se l'atleta ha gia' tutte le schede che puo' avere: una nuova non nascerebbe, e una foto non va letta per lei. */
    public boolean isFull(UUID userId) {
        return plans.countByUserIdAndFromWorkoutIsNull(userId) >= MAX_PLANS_PER_USER;
    }

    /**
     * Appends what was read off a photograph of a schedule.
     *
     * <p>Appends rather than replaces: the athlete may be photographing the second page of a
     * printout, and a scan that silently wiped the exercises they had already typed would be
     * unforgivable for something as fallible as reading a phone photo. Anything wrong is then
     * fixed with the same Remove buttons as everything else.
     *
     * <p>Reading the image is {@link ScheduleVisionService}'s job, and it happens outside this
     * transaction on purpose: a call to an external model takes seconds, and holding one of the
     * ten database connections open for the duration would let a handful of athletes scanning at
     * once starve every other page in the application.
     *
     * @return how many exercises were added
     */
    @Transactional
    public int appendScanned(UUID userId, UUID planId, List<ScannedExercise> scanned) {
        return plans.findByIdAndUserId(planId, userId).map(plan -> {
            for (ScannedExercise exercise : scanned) {
                TrainingPlanExercise added = addNamed(plan, userId, exercise.name(), null, null);
                for (ScannedSet set : exercise.sets()) {
                    // A photographed schedule almost never states the rest. Filling it in from the
                    // rep count is what makes the tracker's countdown work on a scanned card at all.
                    String reps = clean(set.reps(), null, TextLimits.SET_REPS);
                    added.addSet(ids.newId(), reps, set.weightKg(),
                            rest.fillIfMissing(reps, set.restSeconds()),
                            set.restSeconds() == null ? null : set.restUpToSeconds());
                }
            }
            exercisesWritten(userId);
            log.info("Scan added {} exercises to plan {} for user {}", scanned.size(), planId, userId);
            return scanned.size();
        }).orElse(0);
    }

    /**
     * An exercise name as it should be stored: cleaned, then starting with a capital.
     *
     * <p>Only the first letter, never the whole thing. {@code text-transform: capitalize} in the
     * stylesheet would have been one line, and would have turned "flat bb press" into "Flat Bb
     * Press" and "RDL" into "Rdl". Raising one letter leaves "flat bb press" as "Flat bb press",
     * "RDL" as "RDL", and anything already capitalised exactly as the athlete typed it.
     *
     * <p>Done here rather than in CSS because the name is not only rendered: it is copied into
     * every workout logged from this schedule, and read back to the coach as part of the athlete's
     * history. A capital that exists only in a stylesheet is absent from both.
     */
    static String exerciseName(String value) {
        // Gli spazi bianchi si incollano in uno solo, a capo compresi: il nome si scrive in un
        // <textarea> perche' deve andare a capo sullo schermo, ma resta una riga sola - e un nome
        // incollato da fuori puo' portarsi dietro degli a capo qualunque campo lo raccolga.
        String oneLine = value == null ? null : value.replaceAll("\\s+", " ");
        String cleaned = clean(oneLine, NEW_EXERCISE_NAME, TextLimits.EXERCISE_NAME);
        if (cleaned.isEmpty() || Character.isUpperCase(cleaned.charAt(0))) {
            return cleaned;
        }
        return Character.toUpperCase(cleaned.charAt(0)) + cleaned.substring(1);
    }

    /**
     * Trims, applies the fallback, and cuts to the column's length.
     *
     * <p>The truncation is the point: validation catches an over-long name on the form, but this is
     * the last line before the database, and a value that slipped past would fail the insert with a
     * constraint error rather than simply being shortened.
     */
    private static String clean(String value, String fallback, int maxLength) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String trimmed = value.strip();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }

    /** La scheda senza i blocchi: per chi la legge per il nome o per gli esercizi (i blocchi sono una lettura in piu'). */
    private static TrainingPlanView toView(TrainingPlan plan) {
        return new TrainingPlanView(plan.getId(), plan.getName(), plan.getSummary(),
                plan.getExercises().stream().map(TrainingPlanService::toView).toList(),
                plan.totalSets(), plan.getSport(), List.of(), plan.isMyonoWrote(), plan.isImported(), plan.getCreatedAt());
    }

    /** La scheda con i blocchi, quando e' fatta di blocchi: la pagina della scheda e la libreria. */
    private TrainingPlanView toViewWithBlocks(TrainingPlan plan) {
        if (!plan.getSport().usesBlocks()) {
            return toView(plan);
        }
        return new TrainingPlanView(plan.getId(), plan.getName(), plan.getSummary(), List.of(), 0, plan.getSport(),
                plan.getBlocks().stream().map(block -> new PlanBlockView(block.getId(), block.getKind(),
                        block.getMeasure(), block.getStation(), block.getSets().stream()
                                .map(set -> new PlanBlockView.SetView(set.getDistanceM(), set.getDurationS(),
                                        set.getTarget(), set.getRecoveryS(), set.getRecoveryM(), set.getRecoveryMode(),
                                        set.getReps(), set.getWeightKg()))
                                .toList(), block.getRecoveryMeasure(), block.getCatalogId(),
                        links.englishName(block.getCatalogId()), block.getTiming(), block.getTitle(), block.getHow()))
                        .toList(),
                plan.isMyonoWrote(), plan.isImported(), plan.getCreatedAt(), plan.getSportName());
    }

    /**
     * Il recupero di una serie come scritto, o nessuno se non si legge: per chi scrive una serie che non c'era, dove il
     * rifiuto l'ha gia' fatto la pagina o {@code refusalOf}.
     */
    private static app.myono.dto.SetFields.Rest planRestOrNone(String typed) {
        app.myono.dto.SetFields.Rest read = app.myono.dto.SetFields.planRest(typed);
        return read == null ? app.myono.dto.SetFields.Rest.NONE : read;
    }

    private static PlanExerciseView toView(TrainingPlanExercise exercise) {
        return new PlanExerciseView(exercise.getId(), exercise.getName(), exercise.getNotes(),
                exercise.getSets().stream()
                        .map(set -> new PlanSetView(set.getId(), set.getPosition(), set.getReps(),
                                set.getWeightKg(), set.getRestSeconds(), set.getRestUpToSeconds()))
                        .toList(), exercise.getCatalogId(), exercise.getMuscle(), exercise.isSingleLimb(),
                exercise.getEffort(), exercise.getVariant());
    }

    /**
     * One card in a generated draft; still inert until {@link #createBuilderPlans} is called.
     *
     * @param summary «Perché questa scheda», or null
     */
    public record CoachPlanDraft(String name, String summary, List<ScannedExercise> exercises) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public CoachPlanDraft {
            exercises = exercises == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exercises));
        }
    }

    /**
     * What the all-or-nothing write produced.
     *
     * @param ids the new schedules, in the order of the drafts: the builder puts each on its day
     */
    public record CoachPlansWritten(int plans, int exercises, List<UUID> ids) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public CoachPlansWritten {
            ids = ids == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(ids));
        }
    }

}
