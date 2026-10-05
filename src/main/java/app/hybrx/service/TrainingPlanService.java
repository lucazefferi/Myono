package app.hybrx.service;

import app.hybrx.dto.TextLimits;

import app.hybrx.dto.PlanSaveForm;
import app.hybrx.dto.PlanExerciseView;
import app.hybrx.dto.PlanSetView;
import app.hybrx.dto.ScannedSchedule.ScannedExercise;
import app.hybrx.dto.ScannedSchedule.ScannedSet;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.event.PlanExercisesWritten;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.util.IdGenerator;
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
     * Hard bounds for a schedule written in one go - by the model, by the creation wizard, from a
     * photograph - rechecked when it is stored. Not the builder's: there a schedule grows a row at a
     * time, up to what a session holds ({@link WorkoutSessionService#MAX_EXERCISES_PER_SESSION}),
     * and its full save keeps every row that ceiling lets exist.
     */
    private static final int MAX_COACH_PLANS_PER_DRAFT = 6;
    private static final int MAX_EXERCISES_PER_PLAN = 12;
    private static final int MAX_SETS_PER_EXERCISE = 12;

    private final TrainingPlanRepository plans;
    private final IdGenerator ids;
    private final RestPeriod rest;
    private final ApplicationEventPublisher events;
    /** Il collegamento al catalogo di ogni esercizio scritto qui: una regola sola (§7.3 del piano del catalogo). */
    private final CatalogLink links;
    /** I simili di un esercizio per «Sostituisci»: il catalogo in memoria, nessuna query. */
    private final GymCandidates candidates;

    public TrainingPlanService(TrainingPlanRepository plans, IdGenerator ids, RestPeriod rest,
            ApplicationEventPublisher events, CatalogLink links, GymCandidates candidates) {
        this.plans = plans;
        this.ids = ids;
        this.rest = rest;
        this.events = events;
        this.links = links;
        this.candidates = candidates;
    }

    private static void link(TrainingPlanExercise exercise, CatalogLink.Link link) {
        exercise.linkToCatalog(link.catalogId(), link.by());
    }

    /**
     * Un esercizio nuovo nella scheda, con il collegamento del suo nome e il nome che il catalogo gli dà, se lo
     * riconosce (Luca, 05/10: <i>«se metto panca piana ma abbiamo Panca Piana deve diventare nome standard»</i>); un
     * nome libero resta com'è scritto. Tutte le strade che scrivono un esercizio nuovo passano da qui: la scheda
     * nuova, Hybrx, la chat, la foto.
     *
     * @param sentId l'id scelto dalla lista o dal catalogo, o null
     */
    private TrainingPlanExercise addNamed(TrainingPlan plan, UUID userId, String written, String notes, String sentId) {
        String name = exerciseName(written);
        CatalogLink.Link link = links.of(name, sentId);
        TrainingPlanExercise added = plan.addExercise(ids.newId(), links.standardName(name, link, userId), notes);
        link(added, link);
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
     * The first few schedules of the athlete's library, for the dashboard card.
     *
     * <p>Returns records rather than entities: {@code open-in-view} is off, so an entity reaching a
     * template would fail the moment it touched a lazy field, and a view that can only read a DTO
     * cannot accidentally write anything either (spec §4.4).
     */
    @Transactional(readOnly = true)
    public List<TrainingPlanView> recent(UUID userId) {
        return plans.findByUserIdOrderByPositionAscUpdatedAtDesc(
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
                .map(exercise -> new Swap(exercise.getName(), candidates.similarTo(exercise.getCatalogId())));
    }

    /**
     * Sostituisce un esercizio della scheda con uno dei suoi simili: il nome e come si esegue nella lingua dell'atleta,
     * collegato per scelta. Restano le serie, le ripetizioni e i recuperi; i carichi no - erano dell'esercizio di
     * prima, e un numero sulla scheda è uno che l'atleta prova.
     *
     * <p>Il server non crede all'id del modulo: deve essere fra i simili che {@link #swapsFor} propone, e la scheda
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
        app.hybrx.dto.CatalogExercise chosen = candidates.similarTo(exercise.getCatalogId()).stream()
                .filter(option -> option.id().equals(catalogId))
                .findFirst().orElse(null);
        if (chosen == null) {
            return false;
        }
        exercise.update(exerciseName(chosen.name(language)),
                clean(chosen.cue(language), null, TextLimits.EXERCISE_NOTES));
        link(exercise, new CatalogLink.Link(chosen.id(), app.hybrx.model.CatalogLinkedBy.CHOICE));
        for (app.hybrx.model.TrainingPlanSet set : exercise.getSets()) {
            set.update(set.getReps(), null, set.getRestSeconds());
        }
        exercisesWritten(userId);
        return true;
    }

    /** Quanti esercizi propone il foglio «Collega al catalogo»: abbastanza per trovare quello giusto, una schermata. */
    public static final int LINK_OPTIONS = 6;

    /**
     * Un esercizio della scheda e gli esercizi del catalogo più vicini al suo nome: il foglio «Collega al catalogo»
     * (05/10, lotto 5). Vuoto quando la scheda o l'esercizio non sono dell'atleta.
     */
    @Transactional(readOnly = true)
    public Optional<LinkChoice> linkChoice(UUID userId, UUID planId, UUID exerciseId) {
        return plans.findByIdAndUserId(planId, userId)
                .flatMap(plan -> plan.exercise(exerciseId))
                .map(exercise -> new LinkChoice(exercise.getName(), exercise.getCatalogId(),
                        links.nearest(exercise.getName(), LINK_OPTIONS).stream()
                                .filter(option -> !option.id().equals(exercise.getCatalogId()))
                                .toList()));
    }

    /**
     * Collega un esercizio della scheda a un esercizio del catalogo, per scelta dell'atleta: il nome resta il suo
     * («Panca personal»), il collegamento dice quale esercizio è, per lo storico e i record - anche delle sedute già
     * fatte da questa voce ({@link TrainingPlanRepository#linkTheSessionsOf}). Un id che non si può
     * scegliere ({@link CatalogLink#valid}) non scrive niente; un vuoto non scollega mai - per quello c'è
     * {@link #unlink}.
     *
     * @return false quando non si è scritto niente
     */
    @Transactional
    public boolean linkTo(UUID userId, UUID planId, UUID exerciseId, String catalogId) {
        TrainingPlanExercise exercise = plans.findByIdAndUserId(planId, userId)
                .flatMap(plan -> plan.exercise(exerciseId)).orElse(null);
        app.hybrx.dto.CatalogExercise chosen = links.valid(catalogId).orElse(null);
        if (exercise == null || chosen == null) {
            return false;
        }
        String previous = exercise.getCatalogId();
        link(exercise, new CatalogLink.Link(chosen.id(), app.hybrx.model.CatalogLinkedBy.ATHLETE));
        // Le sedute già fatte da questa voce sono lo stesso esercizio: senza, i record avevano due righe con lo stesso
        // nome, una per le sedute di prima e una per quelle nuove.
        plans.linkTheSessionsOf(userId, exerciseId, previous, chosen.id());
        return true;
    }

    /**
     * L'atleta dice «nessuno di questi»: l'esercizio resta libero, con le sue sedute già fatte, e un salvataggio che
     * non cambia il nome non lo ricollega.
     */
    @Transactional
    public boolean unlink(UUID userId, UUID planId, UUID exerciseId) {
        return plans.findByIdAndUserId(planId, userId)
                .flatMap(plan -> plan.exercise(exerciseId))
                .map(exercise -> {
                    String previous = exercise.getCatalogId();
                    exercise.unlinkedByTheAthlete();
                    plans.linkTheSessionsOf(userId, exerciseId, previous, null);
                    return true;
                })
                .orElse(false);
    }

    /**
     * «collegato a: …» per ogni esercizio della scheda collegato a un esercizio del catalogo di cui non porta il nome,
     * nella lingua della pagina.
     */
    public Map<UUID, String> linkLabels(TrainingPlanView plan, String language) {
        Map<UUID, String> labels = new java.util.HashMap<>();
        for (PlanExerciseView exercise : plan.exercises()) {
            links.shownAs(exercise.name(), exercise.catalogId(), language)
                    .ifPresent(label -> labels.put(exercise.id(), label));
        }
        return labels;
    }

    /**
     * Quello che il foglio «Collega al catalogo» mostra.
     *
     * @param exerciseName il nome com'è sulla scheda
     * @param catalogId    l'esercizio a cui è collegato adesso, o null
     * @param options      i più vicini al nome, senza quello di adesso
     */
    public record LinkChoice(String exerciseName, String catalogId, List<app.hybrx.dto.CatalogExercise> options) {
    }

    /**
     * Quello che il foglio «Sostituisci» mostra.
     *
     * @param exerciseName il nome com'è sulla scheda
     * @param options      i simili, il più adatto prima
     */
    public record Swap(String exerciseName, List<app.hybrx.dto.CatalogExercise> options) {
    }

    /** Gli esercizi del catalogo che l'atleta ha su una scheda con un carico: la continuità della scheda nuova. */
    @Transactional(readOnly = true)
    public java.util.Set<String> catalogIdsWithALoad(UUID userId) {
        return java.util.Set.copyOf(plans.catalogIdsWithALoad(userId));
    }

    /** All of them, in the order the athlete put them in, for the list page. */
    @Transactional(readOnly = true)
    public List<TrainingPlanView> all(UUID userId) {
        return plans.findByUserIdOrderByPositionAscUpdatedAtDesc(userId).stream()
                .map(TrainingPlanService::toView).toList();
    }

    /** The bounded, most relevant slice exposed to the conversational coach. */
    @Transactional(readOnly = true)
    public List<TrainingPlanView> forCoach(UUID userId) {
        return plans.findByUserIdOrderByPositionAscUpdatedAtDesc(
                        userId, PageRequest.of(0, MAX_PLANS_FOR_COACH))
                .stream().map(TrainingPlanService::toView).toList();
    }

    /** How many there are, so the dashboard knows whether the list holds more than it showed. */
    @Transactional(readOnly = true)
    public long count(UUID userId) {
        return plans.countByUserId(userId);
    }

    @Transactional(readOnly = true)
    public Optional<TrainingPlanView> find(UUID userId, UUID planId) {
        return plans.findByIdAndUserId(planId, userId).map(TrainingPlanService::toView);
    }

    /**
     * Starts a new schedule.
     *
     * @return its id, or empty when the athlete is already at the ceiling
     */
    @Transactional
    public Optional<UUID> create(UUID userId, String name) {
        if (plans.countByUserId(userId) >= MAX_PLANS_PER_USER) {
            log.warn("User {} is at the schedule limit; not creating another", userId);
            return Optional.empty();
        }
        TrainingPlan plan = new TrainingPlan(ids.newId(), userId, clean(name, "Scheda", TextLimits.PLAN_NAME));
        plans.save(plan);
        return Optional.of(plan.getId());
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
     */
    @Transactional
    public Optional<UUID> createStarted(UUID userId, PlanSaveForm form) {
        if (plans.countByUserId(userId) >= MAX_PLANS_PER_USER) {
            log.warn("User {} is at the schedule limit; not creating another", userId);
            return Optional.empty();
        }
        if (form == null || form.getExercises() == null || form.getExercises().isEmpty()) {
            return Optional.empty();
        }

        TrainingPlan plan =
                new TrainingPlan(ids.newId(), userId, clean(form.getName(), "Scheda", TextLimits.PLAN_NAME));
        // La spiegazione arriva solo dalla creazione guidata, quando e' stata Hybrx a scrivere la
        // scheda: sulle altre strade il campo non esiste nemmeno nel modulo, e resta null.
        plan.setSummary(clean(form.getSummary(), null, 500));
        int addedExercises = 0;

        for (PlanSaveForm.ExerciseRow row : form.getExercises()) {
            if (row == null || row.getName() == null || row.getName().isBlank()
                    || addedExercises >= MAX_EXERCISES_PER_PLAN) {
                continue;
            }

            TrainingPlanExercise added = addNamed(plan, userId, row.getName(),
                    clean(row.getNotes(), null, TextLimits.EXERCISE_NOTES), row.getCatalogId());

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
                      e ha smesso di andare bene quando Hybrx ha cominciato a proporla: la proposta e'
                      fatta soprattutto di ripetizioni e recuperi, perche' i carichi non li da' per
                      scelta. Buttarle via voleva dire consegnare all'atleta la meta' vuota.
                    */
                    added.addSet(ids.newId(), clean(set.getReps(), null, TextLimits.SET_REPS),
                            app.hybrx.dto.SetFields.weightKg(set.getWeightKg()),
                            app.hybrx.dto.SetFields.restSeconds(set.getRestSeconds()));
                    addedSets++;
                }
            }

            // The UI always starts with one set. Keep that invariant for a no-script/crafted post.
            if (addedSets == 0) {
                added.addSet(ids.newId(), null, null, null);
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
     * Stores a confirmed coach draft as new gym schedules in one transaction.
     *
     * <p>No partially-created split: capacity and every structural bound are checked before the
     * first aggregate is saved. Loads supplied by a model are discarded even if they somehow make
     * it past the draft parser; an athlete chooses their own starting weights.
     *
     * @return what was written, or empty when the draft is invalid or the account lacks capacity
     */
    @Transactional
    public Optional<CoachPlansWritten> createCoachPlans(
            UUID userId, List<CoachPlanDraft> drafts) {
        return createDrafted(userId, drafts, false);
    }

    /**
     * Le schede proposte dal builder (04/10), tutte insieme: come {@link #createCoachPlans}, e in più con
     * «Perché questa scheda» e le note di esecuzione di ogni esercizio, che il builder mostra prima della
     * creazione e che la scheda singola del builder ha sempre salvato. La chat no: le sue schede restano
     * come erano.
     *
     * @return quello che ha scritto, con gli id delle schede nell'ordine dei giorni, o vuoto
     */
    @Transactional
    public Optional<CoachPlansWritten> createBuilderPlans(UUID userId, List<CoachPlanDraft> drafts) {
        return createDrafted(userId, drafts, true);
    }

    private Optional<CoachPlansWritten> createDrafted(UUID userId, List<CoachPlanDraft> drafts,
            boolean keepTheWords) {
        if (drafts == null || drafts.isEmpty()
                || drafts.size() > MAX_COACH_PLANS_PER_DRAFT
                || plans.countByUserId(userId) + drafts.size() > MAX_PLANS_PER_USER) {
            return Optional.empty();
        }
        for (CoachPlanDraft draft : drafts) {
            if (draft == null || draft.exercises() == null || draft.exercises().isEmpty()
                    || draft.exercises().size() > MAX_EXERCISES_PER_PLAN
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
        for (CoachPlanDraft draft : drafts) {
            TrainingPlan plan =
                    new TrainingPlan(ids.newId(), userId, clean(draft.name(), "Scheda", TextLimits.PLAN_NAME));
            if (keepTheWords) {
                plan.setSummary(clean(draft.summary(), null, 500));
            }
            for (ScannedExercise exercise : draft.exercises()) {
                // L'id c'e' quando l'esercizio l'ha scelto Java dal catalogo (GymPlanFromCatalog): la scheda nasce
                // collegata per scelta. Senza, come dalla chat, il nome si collega da se'.
                TrainingPlanExercise added = addNamed(plan, userId, exercise.name(),
                        keepTheWords ? clean(exercise.notes(), null, TextLimits.EXERCISE_NOTES) : null,
                        exercise.catalogId());
                for (ScannedSet set : exercise.sets()) {
                    if (set == null) {
                        continue;
                    }
                    String reps = clean(set.reps(), null, TextLimits.SET_REPS);
                    added.addSet(ids.newId(), reps, null,
                            rest.fillIfMissing(reps, set.restSeconds()));
                }
                exerciseCount++;
            }
            created.add(plan);
        }
        plans.saveAll(created);
        exercisesWritten(userId);
        log.info("Stored {} confirmed coach gym plans with {} exercises for user {}",
                created.size(), exerciseCount, userId);
        return Optional.of(new CoachPlansWritten(created.size(), exerciseCount,
                created.stream().map(TrainingPlan::getId).toList()));
    }

    @Transactional
    public void delete(UUID userId, UUID planId) {
        plans.findByIdAndUserId(planId, userId).ifPresent(plan -> {
            plans.delete(plan);
            log.info("Training plan {} deleted for user {}", planId, userId);
        });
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
     * Moves a whole schedule one place up or down the library.
     *
     * <p>The order of the exercises, one level out, and asked for in the same breath:
     * <i>"metti tasto per spostare le schede anche qua, mi urta avere ordine sballato delle
     * lettere"</i>. The list was ordered by the last edit, so three schedules named A, B and C came
     * out C, A, B - and the letters are in those names because the sequence means something.
     *
     * <p>Swaps the two positions rather than renumbering the library. It is the smallest write that
     * says the truth and it cannot renumber anything it was not asked about. Both rows are the
     * athlete's own or nothing happens: the neighbour comes from their own ordered list, so an id
     * belonging to somebody else is simply not in it.
     *
     * <p>Positions are written out for the whole library the first time anything moves, because until
     * then they can all be zero - a schedule created after V68 has never been placed. Swapping two
     * zeroes would be a move that changes nothing, which is worse than an error: the athlete presses
     * the arrow and the page comes back identical.
     *
     * <p>At the end of the library in the direction asked for, nothing happens. Deliberately not an
     * error: pressing "up" on the first schedule is a normal thing to do with a thumb.
     */
    @Transactional
    public void movePlan(UUID userId, UUID planId, boolean up) {
        List<TrainingPlan> library = plans.findByUserIdOrderByPositionAscUpdatedAtDesc(userId);
        int here = -1;
        for (int at = 0; at < library.size(); at++) {
            if (library.get(at).getId().equals(planId)) {
                here = at;
            }
            // Numerate in the order they are already being read, so the first move preserves what the
            // athlete was looking at instead of shuffling it.
            library.get(at).setPosition((short) (at + 1));
        }
        int there = up ? here - 1 : here + 1;
        if (here < 0 || there < 0 || there >= library.size()) {
            return;
        }
        TrainingPlan moving = library.get(here);
        TrainingPlan other = library.get(there);
        short was = moving.getPosition();
        moving.setPosition(other.getPosition());
        other.setPosition(was);
    }

    /**
     * A whole rearrangement of the library, applied in one go.
     *
     * <p>What the grip produces: the athlete drags two or three schedules into the order they want
     * and presses save once, exactly as the week does. The arrows above are the same operation one
     * step at a time, for a page with no script to drag with.
     *
     * <p>Every schedule of the library arrives, not only the moved ones - the page renumbers all of
     * them from their place in the document, because it cannot know which ones the athlete touched
     * and has no business tracking it. A place for an id that is not this athlete's is not found in
     * their library and changes nothing.
     *
     * @param places the place each schedule should end up in, keyed by schedule
     */
    @Transactional
    public void reorder(UUID userId, Map<UUID, Integer> places) {
        for (TrainingPlan plan : plans.findByUserIdOrderByPositionAscUpdatedAtDesc(userId)) {
            Integer place = places.get(plan.getId());
            if (place != null) {
                // Numbered from one, so a schedule created later - position zero, never placed - still
                // arrives above the placed ones rather than in the middle of them.
                plan.setPosition((short) Math.max(1, Math.min(Short.MAX_VALUE, place + 1)));
            }
        }
    }

    @Transactional
    public void removeExercise(UUID userId, UUID planId, UUID exerciseId) {
        plans.findByIdAndUserId(planId, userId).ifPresent(plan -> plan.removeExercise(exerciseId));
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
     * failed to submit would be the worst possible reading of a network hiccup. The full save of the
     * edit sheet is the other reading ({@link #applySnapshot}): there a missing row is a row
     * removed on screen.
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
            plan.rename(clean(form.getName(), plan.getName(), TextLimits.PLAN_NAME));
            if (form.isSnapshot()) {
                applySnapshot(plan, userId, form);
            } else {
                mergeFields(plan, userId, form);
            }
            exercisesWritten(userId);
            log.info("Plan {} saved for user {}: {} exercises{}", planId, userId,
                    form.getExercises() == null ? 0 : form.getExercises().size(),
                    form.isSnapshot() ? " (snapshot)" : "");
        });
        return Optional.empty();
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
            if (app.hybrx.dto.SetFields.unreadableWeight(set.getWeightKg())) {
                return Optional.of("plan.refused.weight");
            }
            if (app.hybrx.dto.SetFields.unreadableRest(set.getRestSeconds())) {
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
     * The edit sheet's save submits the complete builder. In that request absence is meaningful:
     * a row removed on screen is a row the athlete wants removed, and list order is intentional.
     *
     * <p>Every row is written: past the ceiling a session holds, and not the twelve of a schedule
     * written in one go, the save never gets here ({@link #refusalOf}). Here it kept the first rows
     * and dropped the rest under a "saved" - the thirteenth exercise when the ceiling was twelve
     * (scan S-109, reopened in round 3), and the twenty-first set when the draft «+» went past
     * twenty (26/09).
     */
    private void applySnapshot(TrainingPlan plan, UUID userId, PlanSaveForm form) {
        List<PlanSaveForm.ExerciseRow> rows = form.getExercises() == null
                ? List.of()
                : form.getExercises().stream()
                        .filter(java.util.Objects::nonNull)
                        .toList();

        java.util.Set<UUID> keptExercises = rows.stream()
                .map(PlanSaveForm.ExerciseRow::getId)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());

        for (TrainingPlanExercise existing : new ArrayList<>(plan.getExercises())) {
            if (!keptExercises.contains(existing.getId())) {
                plan.removeExercise(existing.getId());
            }
        }

        List<UUID> exerciseOrder = new ArrayList<>();
        for (PlanSaveForm.ExerciseRow row : rows) {
            TrainingPlanExercise target;
            if (row.getId() == null) {
                target = addNamed(plan, userId, row.getName(), clean(row.getNotes(), null, TextLimits.EXERCISE_NOTES),
                        row.getCatalogId());
            } else {
                target = plan.exercise(row.getId()).orElse(null);
                if (target == null) {
                    continue;
                }
                String before = target.getName();
                target.update(exerciseName(row.getName()), clean(row.getNotes(), null, TextLimits.EXERCISE_NOTES));
                links.follow(target, before, row.getCatalogId(), userId);
            }
            syncSets(target, row);
            exerciseOrder.add(target.getId());
        }
        plan.reorderExercises(exerciseOrder);
    }

    private void syncSets(TrainingPlanExercise exercise, PlanSaveForm.ExerciseRow row) {
        List<PlanSaveForm.SetRow> rows = row.getSets() == null
                ? List.of()
                : row.getSets().stream()
                        .filter(java.util.Objects::nonNull)
                        .toList();

        java.util.Set<UUID> keptSets = rows.stream()
                .map(PlanSaveForm.SetRow::getId)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());

        for (app.hybrx.model.TrainingPlanSet existing : new ArrayList<>(exercise.getSets())) {
            if (!keptSets.contains(existing.getId())) {
                exercise.removeSet(existing.getId());
            }
        }

        List<UUID> setOrder = new ArrayList<>();
        for (PlanSaveForm.SetRow rowValue : rows) {
            String reps = clean(rowValue.getReps(), null, TextLimits.SET_REPS);
            BigDecimal weight = app.hybrx.dto.SetFields.weightKg(rowValue.getWeightKg());
            Short seconds = app.hybrx.dto.SetFields.restSeconds(rowValue.getRestSeconds());
            app.hybrx.model.TrainingPlanSet target;
            if (rowValue.getId() == null) {
                target = exercise.addSet(ids.newId(), reps, weight,
                        rest.fillIfMissing(reps, seconds));
            } else {
                target = exercise.set(rowValue.getId()).orElse(null);
                if (target == null) {
                    continue;
                }
                target.update(reps, weight, rest.fillIfMissing(reps, seconds));
            }
            setOrder.add(target.getId());
        }
        exercise.reorderSets(setOrder);
    }

    /**
     * Tiny fallback action forms are not complete snapshots. Merge fields they happened to carry,
     * but never infer deletion from an omitted row.
     */
    private void mergeFields(TrainingPlan plan, UUID userId, PlanSaveForm form) {
        if (form.getExercises() == null) {
            return;
        }
        for (PlanSaveForm.ExerciseRow row : form.getExercises()) {
            if (row == null || row.getId() == null) {
                continue;
            }
            plan.exercise(row.getId()).ifPresent(item -> {
                String before = item.getName();
                item.update(exerciseName(row.getName()), clean(row.getNotes(), null, TextLimits.EXERCISE_NOTES));
                links.follow(item, before, row.getCatalogId(), userId);
                if (row.getSets() == null) {
                    return;
                }
                for (PlanSaveForm.SetRow setRow : row.getSets()) {
                    if (setRow == null || setRow.getId() == null) {
                        continue;
                    }
                    String reps = clean(setRow.getReps(), null, TextLimits.SET_REPS);
                    BigDecimal weight = app.hybrx.dto.SetFields.weightKg(setRow.getWeightKg());
                    Short seconds = app.hybrx.dto.SetFields.restSeconds(setRow.getRestSeconds());
                    item.set(setRow.getId()).ifPresent(value ->
                            value.update(reps, weight, rest.fillIfMissing(reps, seconds)));
                }
            });
        }
    }

    /**
     * Creates a new schedule from a photographed one.
     *
     * <p>The photograph has already been read before this method starts, so this transaction only
     * creates rows. The normal per-user, per-plan and per-exercise limits are enforced again here.
     */
    @Transactional
    public Optional<UUID> createScanned(UUID userId, List<ScannedExercise> scanned) {
        if (plans.countByUserId(userId) >= MAX_PLANS_PER_USER) {
            log.warn("User {} is at the schedule limit; not importing another", userId);
            return Optional.empty();
        }
        if (scanned == null || scanned.isEmpty()) {
            return Optional.empty();
        }

        TrainingPlan plan = new TrainingPlan(ids.newId(), userId, "Scheda");
        int addedExercises = 0;

        for (ScannedExercise exercise : scanned) {
            if (exercise == null || addedExercises >= MAX_EXERCISES_PER_PLAN) {
                continue;
            }

            TrainingPlanExercise added = addNamed(plan, userId, exercise.name(), null, null);
            int addedSets = 0;
            if (exercise.sets() != null) {
                for (ScannedSet set : exercise.sets()) {
                    if (set == null || addedSets >= MAX_SETS_PER_EXERCISE) {
                        continue;
                    }
                    String reps = clean(set.reps(), null, TextLimits.SET_REPS);
                    added.addSet(ids.newId(), reps, set.weightKg(),
                            rest.fillIfMissing(reps, set.restSeconds()));
                    addedSets++;
                }
            }
            addedExercises++;
        }

        if (addedExercises == 0) {
            return Optional.empty();
        }

        plans.save(plan);
        exercisesWritten(userId);
        log.info("Imported {} exercises into new plan {} for user {}",
                addedExercises, plan.getId(), userId);
        return Optional.of(plan.getId());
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
                            rest.fillIfMissing(reps, set.restSeconds()));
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

    private static TrainingPlanView toView(TrainingPlan plan) {
        return new TrainingPlanView(plan.getId(), plan.getName(), plan.getSummary(),
                plan.getExercises().stream().map(TrainingPlanService::toView).toList(),
                plan.totalSets());
    }

    private static PlanExerciseView toView(TrainingPlanExercise exercise) {
        return new PlanExerciseView(exercise.getId(), exercise.getName(), exercise.getNotes(),
                exercise.getSets().stream()
                        .map(set -> new PlanSetView(set.getId(), set.getPosition(), set.getReps(),
                                set.getWeightKg(), set.getRestSeconds()))
                        .toList(), exercise.getCatalogId());
    }

    /**
     * One day in a generated draft; still inert until {@link #createCoachPlans} is called.
     *
     * @param summary «Perché questa scheda», kept only by {@link #createBuilderPlans}; null from the chat
     */
    public record CoachPlanDraft(String name, String summary, List<ScannedExercise> exercises) {

        /** The chat's draft: no summary. */
        public CoachPlanDraft(String name, List<ScannedExercise> exercises) {
            this(name, null, exercises);
        }
    }

    /**
     * What the all-or-nothing write produced.
     *
     * @param ids the new schedules, in the order of the drafts: the builder puts each on its day
     */
    public record CoachPlansWritten(int plans, int exercises, List<UUID> ids) {
    }

}
