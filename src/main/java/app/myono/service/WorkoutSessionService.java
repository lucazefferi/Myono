package app.myono.service;

import app.myono.dto.TextLimits;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.BlockFields;
import app.myono.dto.BlockTrendView;
import app.myono.dto.ForgottenWorkout;
import app.myono.dto.GymCoachReply;
import app.myono.dto.KeepOffer;
import app.myono.dto.LoadTrendView;
import app.myono.dto.RunningWorkout;
import app.myono.dto.WorkoutStart;
import app.myono.dto.SetFields;
import app.myono.dto.WorkoutBlockLogView;
import app.myono.dto.WorkoutBlockRepView;
import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionSummary;
import app.myono.dto.WorkoutSessionView;
import app.myono.dto.WorkoutSetLogView;
import app.myono.event.PlanExercisesWritten;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock;
import app.myono.model.WorkoutBlockLog;
import app.myono.model.WorkoutBlockRep;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * A workout from "Esegui Scheda" to "Termina Allenamento": start it, log against it, close it.
 *
 * <p>Every method starts from a session belonging to the caller, found by {@code (id, userId)}.
 * Exercise logs and set logs are then reached inside that object, so an id from somebody else's
 * workout simply is not there and the operation does nothing (spec §7.6) — the same isolation
 * {@code TrainingPlanService} gets from being one aggregate.
 *
 * <p>Once a session is finished it is read-only here: every write method below is a no-op against
 * a finished session, because the tracker's job — logging a set in real time — is over, and the
 * finished recap must keep saying what actually happened during the workout, not what someone
 * changed on the page afterwards.
 *
 * <p>External AI calls are the deliberate exception to the ordinary transaction-per-method shape.
 * For them this service snapshots the attached entities in a short transaction, commits, calls the
 * provider with plain strings, then opens a second short transaction only if there is a result to
 * cache. Waiting on the network must never reserve a database connection.
 */
@Service
public class WorkoutSessionService {


    /**
     * How many recent sessions the coach reads for the advice under the dashboard boxes. The home
     * page itself draws the last session from {@code LastSessionsService}, not from here.
     */
    public static final int RECENT_ON_DASHBOARD = 3;


    /**
     * Quante sedute passate legge il consiglio di salire di carico: le più recenti che hanno almeno un esercizio della
     * scheda, da ogni scheda (02/11).
     *
     * <p>Con un tetto perché la lettura avviene a ogni «Termina», con gli esercizi e le serie di ogni seduta: senza, cresceva
     * con la storia dell'atleta per sempre. Trenta perché il ritmo degli aumenti ({@link LoadProgression}) chiede almeno
     * due aumenti alle spalle, e un esercizio che sale ogni tre o quattro volte, in due schede a settimana, ne mostra
     * cinque o sei; la parte lontana di una storia più lunga non dice niente su cosa sollevare oggi.
     */
    private static final int PROGRESSION_WINDOW = 30;

    /**
     * Quante sedute disegna un andamento: una dozzina e' cio' che si legge su una miniatura larga
     * cento pixel e su un grafico da telefono. Il resto della storia non si perde - semplicemente
     * non e' la domanda, che e' "per vedere incrementi nel tempo".
     */
    private static final int TREND_SESSIONS = 12;

    /**
     * Il tetto di righe che una lettura del trend porta a casa, ed e' un'altra cosa da
     * {@link #TREND_SESSIONS}: una riga e' una coppia (esercizio, seduta), quindi una scheda da
     * otto esercizi ne produce otto per seduta. Duecento coprono la finestra con abbondanza, e sono
     * il motivo per cui una scheda usata per due anni non fa una lettura che cresce con gli anni.
     */
    private static final int TREND_ROWS = 200;

    /**
     * How many exercises one workout may hold, planned and added together.
     *
     * <p>Thirty is a long session nobody trains past. Like the ceilings above it is not a product
     * opinion: adding an exercise mid-workout is a button, and a button is something a stuck retry
     * can press in a loop.
     */
    static final int MAX_EXERCISES_PER_SESSION = 30;

    /**
     * How many sets one exercise may hold. Twenty is a drop-set pyramid and then some.
     *
     * <p>Public because the edit sheet of a schedule reads it: its draft «+» stops here, the number
     * the save stops at (26/09).
     */
    public static final int MAX_SETS_PER_EXERCISE = 20;

    private static final Logger log = LoggerFactory.getLogger(WorkoutSessionService.class);

    private final WorkoutSessionRepository sessions;
    private final TrainingPlanRepository plans;
    private final IdGenerator ids;
    private final GymCoachService coach;
    private final InAppWorkoutHistory history;
    private final AthleteClock clock;
    private final TransactionTemplate transactions;
    private final LoadProgression progression;
    private final SelfReportNotes selfReports;
    /**
     * Il check-up dell'atleta, letto per una cosa sola: trattenere il consiglio di salire di
     * carico quando ha dichiarato di essere stanco o indolenzito. Vedi
     * {@link LoadProgression#tooTiredToProgress}.
     */
    private final DailyCheckInService checkIns;
    private final HeavyLegs heavyLegs;
    private final ApplicationEventPublisher events;
    /** Il collegamento al catalogo di un esercizio aggiunto in palestra (§7.3 del piano del catalogo). */
    private final CatalogLink links;
    /**
     * Lo storico per esercizio: una lettura dello stesso repository delle sedute, costruita qui e non iniettata, perché
     * non ha altro che quel repository e le sedici prove che costruiscono questo servizio a mano la avrebbero vuota.
     */
    private final ExerciseHistory exerciseHistory;
    /**
     * L'andamento dei carichi che legge il coach, letto anche dal consiglio di salire (02/11): costruito qui come lo storico,
     * per la stessa ragione.
     */
    private final ExerciseTrends exerciseTrends;
    /** Il dolore in palestra (lotto 2, 06/10): l'aumento che non si applica, e quanto pesa «Abbassa» al tocco. */
    private final GymPain gymPain;
    /** Gli esercizi dello stesso movimento: le alternative di «Sostituisci per oggi» (08/10), calcolate in Java. */
    private final GymCandidates candidates;

    public WorkoutSessionService(
            WorkoutSessionRepository sessions,
            TrainingPlanRepository plans,
            IdGenerator ids,
            GymCoachService coach,
            InAppWorkoutHistory history,
            AthleteClock clock,
            TransactionTemplate transactions,
            LoadProgression progression,
            SelfReportNotes selfReports,
            DailyCheckInService checkIns,
            HeavyLegs heavyLegs,
            ApplicationEventPublisher events,
            CatalogLink links,
            GymPain gymPain,
            GymCandidates candidates) {
        this(sessions, plans, ids, coach, history, clock, transactions, progression, selfReports, checkIns, heavyLegs, events, links, gymPain, candidates, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public WorkoutSessionService(
            WorkoutSessionRepository sessions,
            TrainingPlanRepository plans,
            IdGenerator ids,
            GymCoachService coach,
            InAppWorkoutHistory history,
            AthleteClock clock,
            TransactionTemplate transactions,
            LoadProgression progression,
            SelfReportNotes selfReports,
            DailyCheckInService checkIns,
            HeavyLegs heavyLegs,
            ApplicationEventPublisher events,
            CatalogLink links,
            GymPain gymPain,
            GymCandidates candidates, app.myono.repository.CoachNudgeRepository changesSeen) {
        this.changesSeen = changesSeen;
        this.gymPain = gymPain;
        this.candidates = candidates;
        this.sessions = sessions;
        this.plans = plans;
        this.ids = ids;
        this.coach = coach;
        this.history = history;
        this.clock = clock;
        this.transactions = transactions;
        this.progression = progression;
        this.selfReports = selfReports;
        this.checkIns = checkIns;
        this.heavyLegs = heavyLegs;
        this.events = events;
        this.links = links;
        this.exerciseHistory = new ExerciseHistory(sessions);
        this.exerciseTrends = new ExerciseTrends(sessions);
    }

    /**
     * How far back a session may be moved.
     *
     * <p>Correcting yesterday's date is the case this exists for; a session moved two years back is
     * either a typo or an attempt to rewrite a history the figures are built on. A year is generous
     * for the first and refuses the second, and the number is here rather than in the controller
     * because it is a rule about training, not about a form.
     */
    private static final java.time.Period FURTHEST_BACK = java.time.Period.ofYears(1);

    /** Whether a corrected moment is one this application will store. */
    private static boolean isPlausible(java.time.LocalDateTime when, java.time.ZoneId zone) {
        java.time.ZonedDateTime moment = when.atZone(zone);
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now(zone);
        return !moment.isAfter(now) && !moment.isBefore(now.minus(FURTHEST_BACK));
    }

    /**
     * Corrects when a session happened.
     *
     * <p>The gap that made this necessary: the start was stamped when the athlete pressed the
     * button, which is right for training tracked live and wrong for training written up
     * afterwards. A Friday gym session logged on the Sunday landed in Sunday's week, Sunday's
     * volume, Sunday's readiness figure and every sentence the coach built on them.
     *
     * <p>Interpreted in the athlete's own zone: they type "venerdì alle 18:30", which is a wall
     * clock, and the same wall clock is a different instant in Rome and in Denver.
     *
     * <p>Refused rather than clamped when the moment is in the future or further back than
     * {@link #FURTHEST_BACK}. Clamping would silently store a date nobody chose, and this is the
     * field everything else is computed from.
     *
     * @return true when the session moved; false when it is not this athlete's, or the moment is
     *     one this refuses
     */
    @Transactional
    public boolean moveTo(UUID userId, UUID sessionId, java.time.LocalDateTime when) {
        if (when == null) {
            return false;
        }
        java.time.ZoneId zone = clock.zoneOf(userId);
        if (!isPlausible(when, zone)) {
            return false;
        }
        java.time.Instant moment = when.atZone(zone).toInstant();
        return sessions.findByIdAndUserId(sessionId, userId).map(session -> {
            session.moveTo(moment);
            // The activity built from this session has to move with it, or the same training shows
            // two different dates on two screens - which reads as two workouts.
            history.moveTo(userId, session);
            log.info("Moved workout session {} for user {}", sessionId, userId);
            return true;
        }).orElse(false);
    }

    /**
     * "Esegui Scheda": snapshots the template into a fresh log the athlete can track against.
     *
     * <p><b>Nella settimana di scarico di un piano</b> (03/11, DA-FARE §65): quando oggi c'è da fare la seduta di questa
     * scheda in una settimana di scarico ({@code planned_sessions.lighter}), nessuna voce sale. I carichi partono quelli
     * della scheda dal 01/12, e lo scarico è una proposta in cima alla seduta ({@link #deloadOffer}, {@link #decideDeload}):
     * fino ad allora partivano più leggeri da soli, e Davide se li è trovati tutti a due terzi (Luca: «assolutamente no»,
     * «Scarico deve essere una proposta»).
     *
     * @return the new session, or why there is none: another workout open, a schedule without
     *     exercises, or one that does not belong to this athlete
     */
    @Transactional
    public WorkoutStart start(UUID userId, UUID planId) {
        // One workout at a time. Asked for after the alternative had been built and looked at:
        // "facciamo che non puoi far partire più allenamenti in contemporanea e ricevi un alert di
        // errore se provi, che dice di terminare l'allenamento già avviato".
        //
        // The right rule, and for a reason beyond tidiness: two open sessions of the same schedule
        // are two sets of load figures for one afternoon, and the progression that reads the last
        // finished runs would be reading a session somebody abandoned halfway. Refusing is also only
        // fair because the way to clear it is on the home page - the reminder names the open workout
        // and links into it, where finishing and deleting both live.
        //
        // Whatever its age. A session opened last week still holds figures the athlete may want, and
        // deciding on their behalf that it is stale enough to overwrite is not this method's call.
        Optional<RunningWorkout> alreadyOpen = inProgress(userId);
        if (alreadyOpen.isPresent()) {
            return WorkoutStart.blockedBy(alreadyOpen.get());
        }
        // No ceiling on how many are stored: there was one, five hundred with the oldest deleted to make room, and past
        // two years of training it deleted real history and the gym records computed from it (scan S-039). A workout is
        // the athlete's history, and it stays as long as the account does.
        //
        // Ma un tetto su quante se ne avviano si' (14/11): la regola qui sopra NON ferma un giro Esegui-Termina, perche'
        // «Termina» libera il posto, e ogni giro copia fino a mille righe da una scheda a blocchi. Lo conta dal database
        // WorkoutStarts, dopo il controllo «una alla volta» e con la seduta gia' costruita (saved): un doppio tocco
        // fermato qui sopra non conta, e le righe sono quelle vere.
        return plans.findByIdAndUserId(planId, userId).map(plan -> {
            // Una scheda a blocchi ha il tracker suo dal 09/10 (V154): i blocchi copiati, una riga per ripetuta.
            if (plan.getSport().usesBlocks()) {
                if (plan.getBlocks().isEmpty()) {
                    return WorkoutStart.emptyPlan();
                }
                WorkoutSession session = new WorkoutSession(ids.newId(), userId, plan.getId(), plan.getName(),
                        plan.getSport());
                session.copyBlocksFrom(plan, ids::newId);
                return saved(userId, session);
            }
            // Una scheda vuota non si esegue: «Esegui» e' spento, ma il bottone e' del browser
            // (26/09). Una seduta senza esercizi diventava l'allenamento aperto.
            if (plan.getExercises().isEmpty()) {
                return WorkoutStart.emptyPlan();
            }
            WorkoutSession session = new WorkoutSession(ids.newId(), userId, plan.getId(), plan.getName());
            // La settimana di scarico di un piano, sulla seduta di oggi di questa scheda (03/11): nessun aumento, e dal 01/12 i
            // carichi della scheda, con la proposta di abbassarli in cima (deloadOffer).
            copyInto(session, plan, sessions.lighterToday(userId, plan.getId(), clock.today(userId)));
            return saved(userId, session);
        }).orElseGet(WorkoutStart::noSuchPlan);
    }

    /** La seduta costruita, salvata se il tetto del giorno e il disco la lasciano partire ({@link WorkoutStarts}). */
    private WorkoutStart saved(UUID userId, WorkoutSession session) {
        String refused = starts == null ? null : starts.refusal(userId, session.rowsCopied());
        if (refused != null) {
            return WorkoutStart.refused(refused);
        }
        sessions.save(session);
        return WorkoutStart.started(session.getId());
    }

    /**
     * Il tetto delle sedute avviate (14/11). Con un setter e non nel costruttore: le prove che costruiscono il servizio a
     * mano sono decine, e quelle che non lo passano avviano senza tetto; Spring lo passa sempre (e' obbligatorio).
     */
    private WorkoutStarts starts;

    @org.springframework.beans.factory.annotation.Autowired
    public void setStarts(WorkoutStarts starts) {
        this.starts = starts;
    }

    /**
     * Se la seduta è quella del test di forza (V211), che non si adatta (02/12, DA-FARE §118 B): niente avvisi dei dolori e
     * della stanchezza, niente gambe pesanti.
     */
    private boolean isTheTest(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId).map(WorkoutSession::getPlanId)
                .flatMap(planId -> plans.findByIdAndUserId(planId, userId)).map(TrainingPlan::isStrengthTest).orElse(false);
    }

    /** @param deloadWeek se oggi la seduta di questa scheda è di scarico: niente aumento del coach */
    private void copyInto(WorkoutSession session, TrainingPlan plan, boolean deloadWeek) {
        // Le voci che caricano una zona che fa male (06/10), o stanca da una gara o da una seduta dei giorni prima (02/11):
        // niente aumento del coach, l'avviso propone di scendere.
        java.util.Set<UUID> underPain = gymPain.linesUnderPain(session.getUserId(), plan.getExercises(), Instant.now());
        // E quelle che il coach propone di alleggerire per una corsa dura (20/11, Davide: «prima consiglia di abbassare poi di
        // aumentare il carico?»): la stessa regola, un esercizio con una proposta di ridurre non ha un aumento.
        java.util.Set<UUID> heavyToday = heavyLegs.forSession(session.getUserId(), plan.getId(), clock.today(session.getUserId()))
                .map(warning -> warning.heavy().stream().map(HeavyLegs.Exercise::planExerciseId)
                        .collect(java.util.stream.Collectors.toSet()))
                .orElse(java.util.Set.of());
        plan.getExercises().forEach(exercise -> {
            WorkoutExerciseLog exerciseLog =
                    session.addExercise(ids.newId(), exercise.getId(), exercise.getName());
            exerciseLog.linkToCatalog(exercise.getCatalogId());
            // «Memorizza appunto» (10/12): the note kept on the schedule comes back, with its box ticked.
            if (exercise.getKeptNote() != null) {
                exerciseLog.updateNote(exercise.getKeptNote());
                exerciseLog.noteKept(true);
            }
            exercise.getSets().forEach(set -> exerciseLog.addSet(ids.newId(), set.getReps(), set.getWeightKg(),
                    set.getRestSeconds(), set.getRestUpToSeconds()));
            doneAsInTheSchedule(exerciseLog, exercise);
            // The suggestion the last finished workout left ready: apply the increase now, mark the
            // exercise so the tracker draws the raise arrow, and leave it awaiting the athlete's
            // confirmation. Nothing is computed here - the verdict was worked out on finishing, so
            // "Esegui" stays instant. Nella settimana di scarico non si sale: il consiglio resta sulla scheda per la
            // settimana dopo.
            if (!underPain.contains(exercise.getId()) && !heavyToday.contains(exercise.getId()) && !deloadWeek) {
                exerciseLog.suggestRaise(exercise.getCoachRaiseStepKg());
            }
        });
    }

    /**
     * Una seduta di palestra già fatta, scritta da «Registra un allenamento» con la scheda che l'atleta ha fatto (08/12, Luca:
     * <i>«Registra allenamento fa schifo per palestra [...] deve far scegliere la scheda fatta»</i>): fino ad allora la
     * palestra scritta a mano era una riga con la durata e i gruppi muscolari, senza esercizi, e lo storico, i record e il
     * coach non sapevano cosa si era fatto.
     *
     * <p>Nasce chiusa: gli esercizi e le serie della scheda, tutte spuntate con i loro carichi, dall'inizio per la durata. Il
     * giorno e la durata li ha già controllati il foglio ({@code ManualActivityService}). Entra nello storico come un
     * «Termina» ({@link InAppWorkoutHistory#record}), quindi chiude la seduta in programma di quel giorno e si unisce a un
     * orologio che l'ha registrata.
     *
     * <p><b>La scheda non impara niente</b>: né i carichi, né il prossimo aumento. I numeri sono quelli della scheda, non
     * scritti dall'atleta serie per serie, e un aumento calcolato su numeri che nessuno ha confermato sarebbe un aumento
     * inventato. I record e l'andamento degli esercizi invece li leggono, come leggono ogni seduta finita: l'atleta ha detto
     * di aver fatto quella scheda. Non c'è il controllo «un allenamento alla volta»: questa seduta non resta aperta. Il tetto
     * delle sedute del giorno sì ({@link WorkoutStarts}), perché copia le righe della scheda come «Esegui».
     *
     * <p><b>Un doppio tocco su «Salva» scrive una seduta sola</b>: la scheda si tiene fino alla fine della transazione, e una
     * seduta finita della stessa scheda nata nell'ultimo {@link #A_DOUBLE_TAP} è la risposta anche per la seconda richiesta.
     *
     * @param start quando è cominciata: lo decide chi scrive ({@code ManualActivityService}), nel giorno che l'atleta ha scelto
     * @param end   quando è finita
     * @return la seduta scritta, o perché non c'è: una scheda non dell'atleta, non di palestra o vuota, o il tetto
     */
    @Transactional
    public WorkoutStart recordDone(UUID userId, UUID planId, Instant start, Instant end) {
        Optional<TrainingPlan> found = plans.lockByIdAndUserId(planId, userId)
                .filter(plan -> plan.getSport() == SportType.STRENGTH);
        if (found.isEmpty()) {
            return WorkoutStart.noSuchPlan();
        }
        TrainingPlan plan = found.get();
        if (plan.getExercises().isEmpty()) {
            return WorkoutStart.emptyPlan();
        }
        Instant now = Instant.now();
        Optional<UUID> justWritten = sessions.doneFromPlanSince(userId, planId, now.minus(A_DOUBLE_TAP));
        if (justWritten.isPresent()) {
            return WorkoutStart.started(justWritten.get());
        }
        Instant from = start;
        WorkoutSession session = new WorkoutSession(ids.newId(), userId, plan.getId(), plan.getName());
        plan.getExercises().forEach(exercise -> {
            WorkoutExerciseLog done = session.addExercise(ids.newId(), exercise.getId(), exercise.getName());
            done.linkToCatalog(exercise.getCatalogId());
            exercise.getSets().forEach(set -> done.addSet(ids.newId(), set.getReps(), set.getWeightKg(),
                    set.getRestSeconds(), set.getRestUpToSeconds()));
            done.getSets().forEach(WorkoutSetLog::toggle);
            doneAsInTheSchedule(done, exercise);
            done.conclude(now);
        });
        session.moveTo(from);
        session.finishAt(end, now);
        WorkoutStart written = saved(userId, session);
        if (written.started()) {
            history.record(userId, session);
            log.info("Gym workout {} written as done from plan {} for user {}", session.getId(), planId, userId);
        }
        return written;
    }

    /** Quanto dopo il primo «Salva» un secondo, con la stessa scheda, è lo stesso tocco ripetuto ({@link #recordDone}). */
    static final java.time.Duration A_DOUBLE_TAP = java.time.Duration.ofMinutes(1);

    /**
     * «Palestra libera» (14/11, da un tester: <i>«ogni tanto mi alleno con il coach, sarebbe bello avere la possibilità di
     * scrivere l'allenamento mentre lo faccio, come quando scrivi le rep mentre esegui la scheda ma senza la scheda già
     * impostata»</i>): una seduta di palestra senza scheda, vuota, che si riempie con «Aggiungi un esercizio» come quella di
     * una scheda. A «Termina» chiede se tenerla come scheda ({@link #keepOffer}).
     *
     * <p>Nel modello è una seduta con {@code plan_id} nullo, che la colonna ammetteva già (una scheda cancellata lascia le sue
     * sedute così, e la corsa dal vivo nasce così): nessuna migrazione. Le regole di «Esegui» valgono anche qui - un
     * allenamento aperto per volta - e la seduta in programma oggi la chiude il suo allenamento di palestra, per giorno e
     * disciplina come ogni altro ({@code PlannedSessionService.onWorkoutRecorded}).
     *
     * @param name il nome della seduta, nella lingua dell'atleta: lo scrive il controller, il servizio non ha le frasi
     * @return la seduta nuova, o l'allenamento aperto che la ferma
     */
    @Transactional
    public WorkoutStart startFree(UUID userId, String name) {
        Optional<RunningWorkout> alreadyOpen = inProgress(userId);
        if (alreadyOpen.isPresent()) {
            return WorkoutStart.blockedBy(alreadyOpen.get());
        }
        String named = clean(name, TextLimits.PLAN_NAME);
        WorkoutSession session = new WorkoutSession(ids.newId(), userId, null, named == null ? FREE_GYM : named);
        // Dal tetto delle sedute del giorno e dal disco, come «Esegui» (14/11, unendo le reti di sicurezza): «Termina»
        // libera il posto, e un giro Palestra libera-Termina scriveva sedute senza fine.
        WorkoutStart start = saved(userId, session);
        if (start.started()) {
            log.info("Free gym workout {} started for user {}", session.getId(), userId);
        }
        return start;
    }

    /** Il nome di una «Palestra libera» quando il controller non ne dà uno: le prove che costruiscono il controller a mano. */
    static final String FREE_GYM = "Palestra libera";

    /**
     * Il foglio «Fine allenamento» di una seduta aperta di palestra, o niente quando «Termina» la chiude come sempre (14/11,
     * {@link KeepOffer}).
     *
     * <p>Una seduta libera lo ha appena ha un esercizio da tenere; una seduta di una scheda quando oggi ha un esercizio
     * aggiunto e fatto - quello che «Aggiorna» porterebbe nella scheda, la stessa regola di «Memorizza per prossime sedute»
     * ({@link #keepAddedExercises}: solo fatto) - o uno fatto al posto di quello della scheda. Non conta un esercizio messo
     * dalle gambe pesanti, che è l'alternativa più leggera della voce per un giorno solo, né uno a cui l'atleta ha già detto
     * «Solo oggi» sopra la carta: sono decisioni già prese per oggi.
     */
    @Transactional(readOnly = true)
    public Optional<KeepOffer> keepOffer(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished() && !session.usesBlocks() && !session.isRecordedLive())
                .flatMap(session -> {
                    TrainingPlan plan = session.getPlanId() == null ? null
                            : plans.findByIdAndUserId(session.getPlanId(), userId).orElse(null);
                    List<KeepOffer.Kept> kept = new ArrayList<>();
                    List<String> added = new ArrayList<>();
                    List<KeepOffer.Replaced> replaced = new ArrayList<>();
                    for (WorkoutExerciseLog exercise : session.getExercises()) {
                        if (!worthKeeping(exercise)) {
                            continue;
                        }
                        kept.add(new KeepOffer.Kept(exercise.getId(), exercise.getExerciseName(),
                                exercise.getCatalogId(), setsToKeep(exercise)));
                        if (keptByUpdate(exercise)) {
                            added.add(exercise.getExerciseName());
                        } else if (replacedForGood(plan, exercise)) {
                            replaced.add(new KeepOffer.Replaced(exercise.getExerciseName(), exercise.getReplacedFrom()));
                        }
                    }
                    boolean free = session.getPlanId() == null;
                    if (kept.isEmpty() || !free && added.isEmpty() && replaced.isEmpty()) {
                        return Optional.empty();
                    }
                    return Optional.of(new KeepOffer(free, session.getPlanName(), kept, added, replaced,
                            proposedName(free, session.getPlanName(), kept, added, replaced)));
                });
    }

    /**
     * Se un esercizio di oggi entra in una scheda nuova: non uno tolto per oggi, non uno senza serie, e non la carta «Nuovo
     * esercizio» aggiunta e lasciata com'era, senza nome e senza una serie fatta.
     */
    private static boolean worthKeeping(WorkoutExerciseLog exercise) {
        if (exercise.isLeftOut() || exercise.getSets().isEmpty()) {
            return false;
        }
        return exercise.getPlanExerciseId() != null
                || !TrainingPlanService.NEW_EXERCISE_NAME.equals(exercise.getExerciseName())
                || exercise.getSets().stream().anyMatch(WorkoutSetLog::isCompleted);
    }

    /** Le serie che una scheda nuova prende da un esercizio: le spuntate, o tutte quelle scritte se non ce n'è nessuna. */
    private static List<WorkoutExerciseLog.SetFigures> setsToKeep(WorkoutExerciseLog exercise) {
        List<WorkoutSetLog> done = exercise.getSets().stream().filter(WorkoutSetLog::isCompleted).toList();
        return (done.isEmpty() ? exercise.getSets() : done).stream()
                .map(set -> new WorkoutExerciseLog.SetFigures(set.getReps(), set.getWeightKg(), set.getRestSeconds()))
                .toList();
    }

    /** Un esercizio aggiunto oggi a una scheda, e fatto: quello che «Aggiorna» e «Memorizza» portano nella scheda. */
    private static boolean keptByUpdate(WorkoutExerciseLog exercise) {
        return exercise.getSession().getPlanId() != null && exercise.getPlanExerciseId() == null
                && exercise.isAddedDuringSession() && exercise.getReplacedFrom() == null && !exercise.isLeftOut()
                && exercise.getSets().stream().anyMatch(WorkoutSetLog::isCompleted);
    }

    /**
     * Un esercizio fatto oggi al posto di quello della scheda che «Aggiorna» mette nella scheda: non l'alternativa più leggera
     * delle gambe pesanti (è la voce stessa a proporla, per un giorno), non uno a cui si è già risposto «Solo oggi».
     */
    private static boolean replacedForGood(TrainingPlan plan, WorkoutExerciseLog exercise) {
        if (exercise.getPlanExerciseId() == null || exercise.getReplacedFrom() == null || exercise.isLeftOut()
                || exercise.getPastSwapAnswer() == WorkoutExerciseLog.PastSwapAnswer.TODAY) {
            return false;
        }
        String lighter = plan == null ? null : plan.exercise(exercise.getPlanExerciseId())
                .map(app.myono.model.TrainingPlanExercise::getLighterAlternative).orElse(null);
        return lighter == null || !lighter.strip().equalsIgnoreCase(exercise.getExerciseName());
    }

    /**
     * Il nome proposto nel campo: per una seduta libera i primi due esercizi («Panca piana + Crunch»), per una scheda cambiata
     * il suo nome e il primo esercizio nuovo («Giorno 1 + Crunch»). Un segno e non una parola, perché vale in ogni lingua.
     */
    private static String proposedName(boolean free, String planName, List<KeepOffer.Kept> kept, List<String> added,
            List<KeepOffer.Replaced> replaced) {
        String proposed = free
                ? String.join(" + ", kept.stream().limit(2).map(KeepOffer.Kept::name).toList())
                : planName + " + " + (added.isEmpty() ? replaced.get(0).now() : added.get(0));
        return clean(proposed, TextLimits.PLAN_NAME);
    }

    /**
     * «Salva come scheda» di una seduta libera (14/11): la seduta diventa la prima della scheda appena scritta da lei - il suo
     * nome, e ogni riga collegata alla sua voce. Così «Scegli la scheda» dice «Ultima volta oggi», e a «Termina» la
     * progressione prepara già il prossimo aumento sulla scheda nuova. Le serie non si riscrivono sulla scheda: sono tutte
     * aggiunte in seduta e nessuna è segnata da tenere ({@link #keepInPlan} non la mette su una seduta libera), quindi
     * {@link #writeBackInto} non le aggiunge una seconda volta.
     *
     * <p>La scheda e il nome li scrive un {@code UPDATE} condizionato ({@code WorkoutSessionRepository.adoptPlan}), non
     * l'entità: le due colonne sono {@code updatable = false}, e una nota o una durata salvate nello stesso istante
     * riscriverebbero la riga con la scheda di quando l'hanno letta (la revisione del 14/11). La condizione - seduta ancora
     * libera e aperta - fa di un doppio invio un'adozione sola: il secondo trova la seduta già adottata, e chi lo chiama
     * toglie la scheda che ha scritto per niente.
     *
     * @param lines la voce della scheda nuova per ogni riga della seduta che l'ha scritta
     * @return false quando la seduta non è dell'atleta, è chiusa, ha già una scheda, o la scheda non è sua
     */
    @Transactional
    public boolean becomesThePlan(UUID userId, UUID sessionId, UUID planId, String planName, Map<UUID, UUID> lines) {
        if (planId == null || planName == null || planName.isBlank()
                || plans.findByIdAndUserId(planId, userId).isEmpty()) {
            return false;
        }
        if (sessions.adoptPlan(sessionId, userId, planId, planName) == 0) {
            return false;
        }
        sessions.findByIdAndUserId(sessionId, userId).ifPresent(session -> session.getExercises().forEach(exercise -> {
            UUID line = lines.get(exercise.getId());
            if (line != null) {
                exercise.linkToPlanExercise(line);
            }
        }));
        log.info("Free gym workout {} became the first of schedule {}", sessionId, planId);
        return true;
    }

    /**
     * «Aggiorna «NOME»» (14/11): la scheda prende quello che oggi è cambiato, dalle due strade che c'erano già. Ogni esercizio
     * aggiunto e fatto prende la spunta «Memorizza per prossime sedute», e «Termina» lo mette nella scheda
     * ({@link #keepAddedExercises}); ogni esercizio fatto al posto di uno della scheda torna come «per sempre nella scheda»
     * della sostituzione dell'ultima volta - la scheda la cambia {@code TrainingPlanService#replaceForGood}, poi
     * {@link #keptInThePlan}, e a «Termina» i suoi chili vanno sulla voce.
     *
     * @return le voci da cambiare nella scheda, con la riga della seduta che le cambia; vuoto per una seduta libera, chiusa
     *         o d'altri
     */
    @Transactional
    public List<PlanChange> keepChangesInThePlan(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished() && session.getPlanId() != null && !session.usesBlocks())
                .map(session -> {
                    TrainingPlan plan = plans.findByIdAndUserId(session.getPlanId(), userId).orElse(null);
                    List<PlanChange> forGood = new ArrayList<>();
                    for (WorkoutExerciseLog exercise : session.getExercises()) {
                        if (keptByUpdate(exercise)) {
                            exercise.keepInPlan(true);
                        } else if (replacedForGood(plan, exercise)) {
                            forGood.add(new PlanChange(exercise.getId(), new ForGood(session.getPlanId(),
                                    exercise.getPlanExerciseId(), exercise.getExerciseName(), exercise.getCatalogId())));
                        }
                    }
                    return forGood;
                }).orElse(List.of());
    }

    /**
     * «Solo per oggi» del foglio «Fine allenamento» (14/11): la scheda resta com'era, come dice il foglio. Toglie le spunte
     * «Memorizza per prossime sedute» messe sopra le carte durante la seduta - un esercizio aggiunto, una serie in più - che
     * a «Termina» avrebbero cambiato la scheda lo stesso (la revisione del 14/11: il foglio diceva «resta com'era» e Crunch
     * entrava in «Giorno 1»). La risposta del foglio è l'ultima parola sulla seduta. I carichi delle voci la scheda li impara
     * come a ogni «Termina»: non sono la sua forma.
     */
    @Transactional
    public void onlyForToday(UUID userId, UUID sessionId) {
        sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished() && session.getPlanId() != null)
                .ifPresent(session -> session.getExercises().stream().filter(WorkoutExerciseLog::isKeptInPlan)
                        .forEach(exercise -> exercise.keepInPlan(false)));
    }

    /** Una voce che «Aggiorna» cambia nella scheda ({@code good}), e la riga della seduta che la cambia. */
    public record PlanChange(UUID exerciseLogId, ForGood good) {
    }

    /** Come scende il carico di una voce nella settimana di scarico: l'attrezzo e i carichi passati dell'esercizio. */
    private record Lighter(LoadProgression.Kit kit, List<BigDecimal> past) {

        BigDecimal of(BigDecimal load) {
            return LoadProgression.lighter(load, kit, past);
        }
    }

    /**
     * Per ogni voce della scheda, come scende il suo carico nella settimana di scarico (03/11, Luca: <i>«la scheda in
     * esecuzione deve mettere da sola i carichi al 70%»</i>): la regola e la griglia stanno in
     * {@link LoadProgression#lighter}; qui l'attrezzo dal catalogo e i carichi delle ultime sedute dell'esercizio, da ogni
     * scheda, quelli che dicono la griglia di una macchina - la stessa lettura del consiglio di salire
     * ({@link #refreshProgression}), solo quando la seduta è di scarico. La scheda non cambia.
     */
    private Map<UUID, Lighter> lighterLoads(UUID userId, TrainingPlan plan) {
        Map<UUID, app.myono.dto.ExerciseKey> keys = new java.util.HashMap<>();
        Map<app.myono.dto.ExerciseKey, LoadProgression.Kit> kits = new java.util.HashMap<>();
        plan.getExercises().forEach(line -> {
            app.myono.dto.ExerciseKey key = line.key();
            keys.put(line.getId(), key);
            kits.putIfAbsent(key, LoadProgression.kitOf(links.valid(line.getCatalogId())
                    .map(app.myono.dto.CatalogExercise::equipment).orElse(null), line.getName()));
        });
        List<Map<app.myono.dto.ExerciseKey, LoadProgression.Run>> past = pastRuns(userId, kits.keySet());
        Map<UUID, Lighter> lighter = new java.util.HashMap<>();
        keys.forEach((line, key) -> lighter.put(line, new Lighter(kits.get(key), past.stream()
                .map(run -> run.get(key)).filter(java.util.Objects::nonNull).map(LoadProgression.Run::load).toList())));
        return lighter;
    }

    /**
     * Come sono andati questi esercizi nelle ultime sedute finite, dalla più vecchia: la storia della progressione. Senza
     * le sedute di scarico, che hanno i carichi più leggeri per scelta: lette, la settimana dopo sarebbe un salto
     * all'indietro, e una seduta di scarico chiusa bene un motivo per salire dal carico leggero.
     */
    private List<Map<app.myono.dto.ExerciseKey, LoadProgression.Run>> pastRuns(UUID userId,
            java.util.Set<app.myono.dto.ExerciseKey> keys) {
        List<WorkoutSession> runs = new ArrayList<>(exerciseHistory.finishedWith(userId, keys, PROGRESSION_WINDOW));
        runs.removeIf(WorkoutSession::isLighter);
        java.util.Collections.reverse(runs);
        return runs.stream().map(run -> comeEAndata(run, keys)).toList();
    }

    /**
     * How long a started workout is still described as being under way.
     *
     * <p>Six hours. Long enough for any real session including a long break, short enough that one
     * opened yesterday is not still described as happening. Past it the reminder stays on the page —
     * there is a workout to close and nothing else will close it — but it stops saying "in
     * esecuzione" and stops its clock, because both had become untrue.
     */
    private static final java.time.Duration STILL_RUNNING = java.time.Duration.ofHours(6);

    /**
     * The workout that is open, if there is one.
     *
     * <p>What the home page's reminder is built from — the schedule's name, a clock and the way back
     * in — and what "Esegui" checks before it starts another.
     *
     * <p>One, and now that is a rule rather than a simplification. It briefly returned a list,
     * because several could be open at once and only the first was reachable; the answer turned out
     * to be upstream — <i>"facciamo che non puoi far partire più allenamenti in contemporanea"</i> —
     * so there is nothing left to list. The query still asks for the newest of however many an older
     * account already carries, so those accounts work their way clear one closed workout at a time
     * instead of being stuck behind a list nothing can shorten.
     *
     * <p>Offered whatever its age, deliberately. The only thing that closes a session on the
     * athlete's behalf is the sweep of {@link #closeForgottenWorkouts} (two hours after the last
     * tick, [v4.10]); until then one left open stays open, and a reminder that gave up after a few
     * hours would leave a schedule open with no way to close it — and no way to start another. What
     * changes with age is what the reminder says, not whether it is there.
     */
    @Transactional(readOnly = true)
    public Optional<RunningWorkout> inProgress(UUID userId) {
        Instant fresh = Instant.now().minus(STILL_RUNNING);
        return sessions.findByUserIdAndFinishedAtIsNullOrderByStartedAtDesc(userId, PageRequest.of(0, 1))
                .stream()
                .findFirst()
                .map(session -> new RunningWorkout(session.getId(), session.getPlanName(),
                        session.getStartedAt(), session.getStartedAt().isAfter(fresh)));
    }

    /**
     * Quando ogni scheda dell'atleta e' stata fatta l'ultima volta, per scheda: l'inizio della seduta finita piu' recente
     * ({@link WorkoutSessionRepository#lastDoneByPlan}). Una scheda mai fatta non c'e'. La legge «Scegli la scheda».
     */
    @Transactional(readOnly = true)
    public Map<UUID, Instant> lastDoneByPlan(UUID userId) {
        return sessions.lastDoneByPlan(userId).stream()
                .collect(java.util.stream.Collectors.toMap(app.myono.dto.PlanLastDone::planId,
                        app.myono.dto.PlanLastDone::startedAt));
    }

    @Transactional(readOnly = true)
    public Optional<WorkoutSessionView> find(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId).map(WorkoutSessionService::toView);
    }

    /** The most recent few, for the prompts and fingerprints of the dashboard advice. */
    @Transactional(readOnly = true)
    public List<WorkoutSessionSummary> recent(UUID userId) {
        return sessions.findByUserIdAndSportOrderByStartedAtDesc(userId, SportType.STRENGTH,
                        PageRequest.of(0, RECENT_ON_DASHBOARD))
                .stream().map(WorkoutSessionService::toSummary).toList();
    }

    /**
     * Deletes one logged workout, and everything logged under it.
     *
     * <p>A session started by mistake, or a schedule pressed twice, is noise in a history the coach
     * reads — and an athlete who cannot remove it learns to distrust the whole list.
     *
     * <p>The cascade is not written here and that is deliberate: {@code WorkoutSession} owns its
     * exercises with {@code cascade = ALL, orphanRemoval = true}, each exercise owns its sets the
     * same way, and both foreign keys are {@code ON DELETE CASCADE} in the schema. Deleting the root
     * is therefore complete by construction, at both levels — a hand-written "delete the sets, then
     * the exercises, then the session" would be a third place to keep in step with the other two.
     *
     * <p>Found by {@code (id, userId)}, so somebody else's id simply is not there. Nothing is
     * thrown for an unknown one either: a page left open whose Delete refers to a workout already
     * gone should do nothing, not show a stack trace.
     *
     * @return whether anything was deleted
     */
    @Transactional
    public boolean delete(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId).map(session -> {
            sessions.delete(session);
            // And its row in the activity history, which would otherwise be a link to a workout
            // that no longer exists.
            //
            //
            // Only for a workout that finished. The companion activity row is written at "Termina
            // Allenamento" and at no other moment, so a session deleted before it was ever finished
            // has nothing to forget — and asking anyway meant a query, an event listener and a cache
            // eviction on the one path that has to be simplest: getting rid of a workout started by
            // mistake. Fewer moving parts on the route out of a schedule somebody is stuck in.
            if (session.getFinishedAt() != null) {
                history.forget(userId, sessionId);
            }
            log.info("Workout session {} deleted for user {} (finished: {})",
                    sessionId, userId, session.getFinishedAt() != null);
            return true;
        }).orElse(false);
    }

    /**
     * Saves a whole exercise: every set's figures, and optionally one tick.
     *
     * <p>One call, because the tracker is one form per exercise. It was one per set, plus one per
     * tick, and Davide reported the three "SALVA" buttons that produced. Merging them fixed more than
     * the clutter: a figure typed and not yet saved was lost the moment anything else on the page was
     * pressed, because that re-rendered the tracker from the database.
     *
     * <p>The order matters. The figures are written first and the tick second, so ticking a set saves
     * what is in its fields at the same time — which is the gesture an athlete actually makes: type
     * the weight, then tick it off.
     *
     * <p>A set id the exercise does not hold is skipped. A stale page, or a crafted payload, cannot
     * write into another exercise's sets this way — the lookup goes through this exercise, which was
     * itself reached through the caller's own session.
     *
     * <p><b>A figure the server does not take writes nothing</b> - not the name, not the other
     * figures, not the tick ({@link SetFields#anyUnreadable}). «1025» used to be read as "no load"
     * and written over the 62,5 the set had (26/09).
     *
     * <p><b>And only what arrived is written.</b> A field the payload does not carry keeps what the
     * set had ({@link SetFields#parse}), and the row is written column by column
     * ({@code WorkoutSetLog}, {@code @DynamicUpdate}): the save of a field left, running beside the
     * tick of the same set, rewrote the whole row with the tick as it had read it, and the tick was
     * lost (26/09, la spunta persa).
     *
     * @param fields the whole form payload: {@code reps-}, {@code weight-} and {@code rest-} of each
     *               set, the rest ignored
     * @param toggle the set to flip afterwards, or null when nothing is being ticked
     * @param name the name of an exercise added at the gym, or null where the form has no name field
     * @param catalogId the catalogue entry picked from the list for that name, or null; {@link CatalogLink}
     *                  decides whether it holds
     * <p><b>A concluded exercise takes one thing: a tick taken off</b>, which opens it again (24/10, Luca: «Se tolgo una
     * spunta si riapre»). Nothing else is written - not the figures its read-only fields still send.
     *
     * @return what happened: written, refused for what was typed, or nothing to write to - a workout
     *         already closed, somebody else's, or gone
     */
    @Transactional
    public ExerciseSave saveExercise(UUID userId, UUID sessionId, UUID exerciseLogId,
            Map<String, String> fields, UUID toggle, String name, String catalogId) {
        Optional<WorkoutExerciseLog> concluded = sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished())
                .flatMap(session -> session.exercise(exerciseLogId))
                .filter(WorkoutExerciseLog::isConcluded);
        if (concluded.isPresent()) {
            return reopenedByAnUntick(concluded.get(), toggle) ? ExerciseSave.SAVED : ExerciseSave.NOT_OPEN;
        }
        Optional<WorkoutExerciseLog> open = openExercise(userId, sessionId, exerciseLogId);
        if (open.isEmpty()) {
            return ExerciseSave.NOT_OPEN;
        }
        if (SetFields.anyUnreadable(fields)) {
            log.info("Exercise {} not saved for user {}: a figure out of shape", exerciseLogId, userId);
            return ExerciseSave.REFUSED;
        }
        WorkoutExerciseLog exercise = open.get();
        // Il nome c'e' solo nel modulo di un esercizio aggiunto in palestra; dove il modulo non
        // lo manda arriva nullo, e nullo o vuoto lascia quello che c'era.
        if (name != null && !name.isBlank()) {
            String before = exercise.getExerciseName();
            exercise.rename(TrainingPlanService.exerciseName(name));
            // Il collegamento segue il nome; un esercizio della scheda non si rinomina qui, e tiene il suo.
            if (exercise.isAddedDuringSession()) {
                links.follow(exercise, before, catalogId, userId);
            }
        }
        // Ogni serie parte da com'era: un campo che il modulo non manda la lascia (SetFields.parse).
        SetFields.parse(fields, setId -> exercise.set(setId)
                        .map(set -> new SetFields(set.getReps(), set.getWeightKg(), set.getRestSeconds()))
                        .orElse(null))
                .forEach((setId, typed) -> exercise.set(setId).ifPresent(set ->
                        set.update(typed.reps(), typed.weightKg(), typed.restSeconds())));
        if (toggle != null) {
            exercise.set(toggle).ifPresent(set -> flip(exercise, set));
            // L'ultima spunta conclude (Luca, 24/10: «l'esercizio è considerato terminato quando ha spuntato tutte le
            // serie»), nella stessa transazione della spunta: fra le due non passa un'altra richiesta.
            if (exercise.everySetTicked()) {
                exercise.conclude(java.time.Instant.now());
                return ExerciseSave.CONCLUDED;
            }
        }
        return ExerciseSave.SAVED;
    }

    /** La spunta tolta da una serie di un esercizio concluso: lo riapre (24/10). Una serie non spuntata non lo fa. */
    private static boolean reopenedByAnUntick(WorkoutExerciseLog exercise, UUID toggle) {
        Optional<WorkoutSetLog> ticked = toggle == null ? Optional.empty()
                : exercise.set(toggle).filter(WorkoutSetLog::isCompleted);
        ticked.ifPresent(set -> {
            flip(exercise, set);
            exercise.reopen();
        });
        return ticked.isPresent();
    }

    /** The tick of a set: a whole one, or half a tap at a time on an exercise done one arm or one leg at a time (28/12). */
    private static void flip(WorkoutExerciseLog exercise, WorkoutSetLog set) {
        if (exercise.isSingleLimb()) {
            set.toggleHalf();
        } else {
            set.toggle();
        }
    }

    /**
     * How a save of the tracker went. Not a boolean, because the page answers each differently: a refusal keeps what
     * was typed and says so; a workout that is not open any more shows what it is now (the recap, or the library) - and
     * a 422 for a closed workout would have hidden that it was closed; and the tick of the last set concluded the
     * exercise (24/10), and the next one opens.
     */
    public enum ExerciseSave { SAVED, CONCLUDED, REFUSED, NOT_OPEN }

    /** Al piu' tanti blocchi in una seduta: i venti della scheda e altrettanti aggiunti (chk_workout_blocks_position). */
    static final int MOST_BLOCKS = 40;

    /**
     * Salva le righe di un blocco di una seduta a blocchi (09/10, V154): il tempo, la distanza e il recupero scritti, la
     * spunta e «+ Aggiungi ripetuta». Come la carta di un esercizio: un campo che il modulo non manda lascia quello che
     * c'era, e un valore che non si legge rifiuta tutto il salvataggio - niente scritto, la frase nella carta.
     *
     * @param fields    i campi del modulo: {@code time-<id>}, {@code dist-<id>}, {@code rec-<id>}
     * @param toggle    la ripetuta a cui mettere o togliere la spunta, o null
     * @param addRep    se aggiungere una ripetuta in fondo
     * @return il messaggio del rifiuto, o null quando e' salvato; vuoto quando la seduta non e' aperta o non e' sua
     */
    @Transactional
    public Optional<String> saveBlock(UUID userId, UUID sessionId, UUID blockId, Map<String, String> fields,
            UUID toggle, boolean addRep) {
        Optional<WorkoutBlockLog> open = openBlock(userId, sessionId, blockId);
        if (open.isEmpty()) {
            return Optional.empty();
        }
        WorkoutBlockLog block = open.get();
        String unit = block.getDistanceM() == null && block.getDurationS() != null
                && block.getSession().getSport() == SportType.SWIMMING ? "m" : "km";
        Map<UUID, Integer[]> typed = new java.util.LinkedHashMap<>();
        try {
            for (var rep : block.getReps()) {
                String id = rep.getId().toString();
                Integer[] values = {rep.getTimeS(), rep.getDistanceM(), rep.getRecoveryS()};
                if (fields.containsKey("time-" + id)) {
                    values[0] = BlockFields.duration(fields.get("time-" + id));
                }
                if (fields.containsKey("dist-" + id)) {
                    values[1] = BlockFields.metres(fields.get("dist-" + id), unit);
                }
                if (fields.containsKey("rec-" + id)) {
                    values[2] = BlockFields.recovery(fields.get("rec-" + id));
                }
                typed.put(rep.getId(), values);
            }
        } catch (BlockFields.Unreadable refused) {
            log.info("Block {} of workout {} not saved for user {}: a figure out of shape", blockId, sessionId, userId);
            return Optional.of(refused.messageKey());
        }
        typed.forEach((repId, values) -> block.rep(repId).ifPresent(rep -> rep.update(values[0], values[1], values[2])));
        if (toggle != null) {
            block.rep(toggle).ifPresent(WorkoutBlockRep::toggle);
        }
        if (addRep && block.getReps().size() < WorkoutBlockLog.MOST_REPS) {
            block.addRep(ids.newId(), false);
        }
        return Optional.of("");
    }

    /** La nota di un blocco, tagliata alla sua casella; vuota la toglie. Falso quando la seduta non e' aperta. */
    @Transactional
    public boolean saveBlockNote(UUID userId, UUID sessionId, UUID blockId, String note) {
        return openBlock(userId, sessionId, blockId).map(block -> {
            block.updateNote(clean(note, TextLimits.EXERCISE_NOTE));
            return true;
        }).orElse(false);
    }

    /**
     * «+ Aggiungi un blocco» durante la seduta: un blocco di lavoro senza misura, con una ripetuta vuota. Resta della
     * seduta, la scheda non cambia (mock approvato, 09/10).
     *
     * @return l'id del blocco nuovo, o vuoto quando la seduta non e' aperta, non e' a blocchi o e' piena
     */
    @Transactional
    public Optional<UUID> addBlock(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished() && session.usesBlocks())
                .filter(session -> session.getBlocks().size() < MOST_BLOCKS)
                .map(session -> {
                    WorkoutBlockLog block = session.addBlock(ids.newId(), TrainingPlanBlock.Kind.WORK, null, null,
                            null, null, null, false);
                    block.addRep(ids.newId(), false);
                    return block.getId();
                });
    }

    private Optional<WorkoutBlockLog> openBlock(UUID userId, UUID sessionId, UUID blockId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished())
                .flatMap(session -> session.block(blockId));
    }


    /**
     * Aggiunge un esercizio alla seduta in corso: «Nuovo esercizio», con dentro una serie vuota.
     *
     * <p>Chiesto da Davide: il rack era occupato, o ce n'era ancora uno dentro, e l'unico modo di
     * segnarlo era fermarsi, modificare la scheda e ricominciare — perdendo tutto lo spuntato.
     *
     * <p><b>Lo stesso gesto del costruttore di schede</b>, e non una cosa che gli assomiglia:
     * <i>"la funzionalità aggiungi un esercizio deve funzionare come aggiungi un esercizio quando
     * stai creando la scheda, identico"</i>. Qui si passava per un modulo — nome, le serie composte
     * riga per riga, un invio — mentre lì il comando crea la carta e basta, e la si corregge dove
     * si corregge tutto il resto. Due posti in cui si scrive un esercizio, diversi fra loro, erano
     * due cose da imparare per fare la stessa cosa.
     *
     * <p>Il nome è {@link TrainingPlanService#NEW_EXERCISE_NAME}, condiviso e non ricopiato: una
     * carta che nasce in palestra e una che nasce sulla scheda si devono chiamare uguale, e due
     * costanti con lo stesso testo restano uguali solo finché nessuno tocca la prima.
     *
     * <p>La serie arriva <b>non spuntata</b> e con le colonne del piano vuote: i numeri sono quello
     * che si sta per fare, la spunta la mette l'atleta quando la serie è andata, e un esercizio che
     * la scheda non nomina non ha un piano da cui discostarsi.
     *
     * <p>Se tenerlo nella scheda non si decide qui: lo dice la spunta «Memorizza per prossime sedute»
     * sotto l'esercizio, e la scheda cambia quando l'allenamento si chiude ({@link #keepInPlan}).
     *
     * @return the new exercise's id, or empty when the session is not the caller's, is finished, or
     *         already holds as many exercises as one workout may
     */
    @Transactional
    public Optional<UUID> addExercise(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished())
                .filter(session -> session.getExercises().size() < MAX_EXERCISES_PER_SESSION)
                .map(session -> {
                    WorkoutExerciseLog added = session.addExercise(ids.newId(), null,
                            TrainingPlanService.NEW_EXERCISE_NAME);
                    added.addEmptySet(ids.newId());
                    return added.getId();
                });
    }

    /**
     * Gli esercizi scelti nel catalogo con i filtri, in fondo alla seduta (25/11, Luca: «Filtri adesso»; il «+» della seduta
     * apre il catalogo come quello della scheda): uno per id, con il nome nella lingua dell'atleta e il collegamento che il
     * nome scelto dà ({@link CatalogLink#follow}), o il nome scritto nella ricerca, che resta un esercizio a sé se il
     * catalogo non lo riconosce. Ognuno come il «+» di sempre: aggiunto in seduta, con una serie vuota non spuntata, e la
     * scheda cambia solo con «Memorizza per prossime sedute». Un id che il catalogo non offre si salta; ci si ferma al tetto
     * della seduta.
     *
     * @param language «it» o «en», la lingua della pagina
     * @return il primo esercizio nuovo, o vuoto quando la seduta non è dell'atleta, è chiusa o piena, o non c'era niente
     */
    @Transactional
    public Optional<UUID> addFromCatalog(UUID userId, UUID sessionId, List<String> catalogIds, String name,
            String language) {
        WorkoutSession session = sessions.findByIdAndUserId(sessionId, userId)
                .filter(found -> !found.isFinished()).orElse(null);
        if (session == null) {
            return Optional.empty();
        }
        List<WorkoutExerciseLog> added = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String id : catalogIds == null ? List.<String>of() : catalogIds) {
            app.myono.dto.CatalogExercise chosen = links.valid(id).orElse(null);
            if (chosen != null && seen.add(chosen.id()) && session.getExercises().size() < MAX_EXERCISES_PER_SESSION) {
                added.add(named(session, userId, chosen.name(language), chosen.id()));
            }
        }
        if (name != null && !name.isBlank() && session.getExercises().size() < MAX_EXERCISES_PER_SESSION) {
            added.add(named(session, userId, name, null));
        }
        return added.isEmpty() ? Optional.empty() : Optional.of(added.get(0).getId());
    }

    /** Un esercizio aggiunto in seduta con il suo nome, collegato come un nome scritto nella sua carta. */
    private WorkoutExerciseLog named(WorkoutSession session, UUID userId, String name, String catalogId) {
        WorkoutExerciseLog exercise = session.addExercise(ids.newId(), null, TrainingPlanService.NEW_EXERCISE_NAME);
        exercise.addEmptySet(ids.newId());
        exercise.rename(TrainingPlanService.exerciseName(name));
        links.follow(exercise, TrainingPlanService.NEW_EXERCISE_NAME, catalogId, userId);
        exercise.singleLimb(oneLimb(exercise.getCatalogId()));
        return exercise;
    }

    /**
     * «+ Aggiungi serie» sotto un esercizio: una serie vuota in fondo, segnata come aggiunta in seduta.
     *
     * <p>Segnalato il 29/09: <i>«non c'è la possibilità di inserire nuove serie»</i>. Prima solo
     * sull'esercizio aggiunto in palestra, poi - lo stesso giorno - <i>«aggiungi serie anche sugli
     * esercizi già in scheda»</i>. La serie resta di questa seduta, a meno che l'atleta non spunti
     * «Memorizza per prossime sedute» ({@link #keepInPlan}). Non su un esercizio tolto per oggi, che
     * le serie non le mostra. Fino a {@link #MAX_SETS_PER_EXERCISE}, per la ragione del tetto degli
     * esercizi: un bottone e' qualcosa che un invio bloccato puo' premere in un giro. Anche su un esercizio concluso
     * dalla spunta dell'ultima serie (18/11): lo riapre.
     *
     * <p>With {@code copy} it is «Copia serie precedente» (21/12, Luca): the new set repeats the last one's repetitions,
     * load and rest, still to tick.
     *
     * @return whether a set was added
     */
    @Transactional
    public boolean addSet(UUID userId, UUID sessionId, UUID exerciseLogId, boolean copy) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished())
                .flatMap(session -> session.exercise(exerciseLogId))
                .filter(exercise -> !exercise.isLeftOut())
                .filter(exercise -> exercise.getSets().size() < MAX_SETS_PER_EXERCISE)
                .map(exercise -> {
                    // Un esercizio concluso dalla spunta dell'ultima serie si riapre con la serie nuova (Davide, 18/11):
                    // la serie vuota non e' spuntata, quindi l'esercizio non e' piu' finito.
                    exercise.reopen();
                    return (copy ? exercise.copyLastSet(ids.newId()) : exercise.addEmptySet(ids.newId())) != null;
                })
                .orElse(false);
    }

    /**
     * Toglie una serie aggiunta per sbaglio (Luca, 08/10: <i>«ho aggiunto una serie ma non devo farla, però ora non posso
     * cancellarla e rimane a conteggio nel totale delle serie»</i>): solo una serie aggiunta in seduta e non ancora spuntata, e
     * mai l'ultima rimasta - una carta senza serie non si potrebbe più compilare. Sulla seduta aperta dell'atleta.
     *
     * @return whether a set was taken away
     */
    @Transactional
    public boolean removeSet(UUID userId, UUID sessionId, UUID exerciseLogId, UUID setId) {
        return openExercise(userId, sessionId, exerciseLogId)
                .map(exercise -> exercise.removeAddedSet(setId))
                .orElse(false);
    }

    /**
     * «Memorizza per prossime sedute», messa o tolta.
     *
     * <p><i>«Se spuntata memorizza la serie o l'esercizio (come con gli incrementi di carico) e
     * inserisce nella scheda da quel momento in poi»</i> (29/09). Qui si scrive solo la spunta: la
     * scheda cambia quando l'allenamento si chiude ({@link #writeBackInto}), come per i carichi. Solo
     * dove la riga compare ({@link WorkoutExerciseLog#offersToKeep}): da una pagina vecchia, su un
     * esercizio che non ha niente di nuovo, la spunta non ha niente da tenere. E non su una «Palestra libera» (14/11), che
     * una scheda non ce l'ha: il tracker non la mostra, e una richiesta scritta a mano, seguita da «Salva come scheda»,
     * accodava le serie una seconda volta alla scheda appena nata (la revisione del 14/11).
     */
    @Transactional
    public void keepInPlan(UUID userId, UUID sessionId, UUID exerciseLogId, boolean keep) {
        openExercise(userId, sessionId, exerciseLogId)
                .filter(exercise -> exercise.getSession().getPlanId() != null)
                .filter(WorkoutExerciseLog::offersToKeep)
                .ifPresent(exercise -> exercise.keepInPlan(keep));
    }

    /** The catalogue, for the cue of an exercise in «Come si fa». A setter, like {@link #setStarts}. */
    private ExerciseCatalog catalog;

    @org.springframework.beans.factory.annotation.Autowired
    public void setCatalog(ExerciseCatalog catalog) {
        this.catalog = catalog;
    }

    /**
     * «Braccio singolo» / «Gamba singola», messa o tolta (10/12, Davide): con la casella ogni serie ha due spunte, una per
     * lato. Solo su un esercizio aperto: concluso o in una seduta chiusa non cambia più.
     *
     * <p>The schedule remembers it (23/12, Luca: «Scheda deve memorizzare braccio singolo e metterlo già di default alla
     * prossima esecuzione»): a box that changes is written on the exercise of the schedule too, and the next «Esegui»
     * starts from it. Only when it changes, because the form sends the box at every save; and not for an exercise swapped
     * for today, which is not the one of the schedule.
     */
    @Transactional
    public void singleLimb(UUID userId, UUID sessionId, UUID exerciseLogId, boolean single) {
        openExercise(userId, sessionId, exerciseLogId).ifPresent(exercise -> {
            if (exercise.isSingleLimb() == single) {
                return;
            }
            exercise.singleLimb(single);
            UUID planId = exercise.getSession().getPlanId();
            if (planId == null || exercise.getPlanExerciseId() == null || exercise.getReplacedFrom() != null) {
                return;
            }
            plans.findByIdAndUserId(planId, userId)
                    .flatMap(plan -> plan.exercise(exercise.getPlanExerciseId()))
                    .ifPresent(line -> line.singleLimb(single));
        });
    }

    /** How many variants of one exercise a card offers as chips, and how many rows are read to find them. */
    static final int VARIANT_CHIPS = 6;
    private static final int VARIANTS_READ = 200;

    /**
     * The variants the athlete already used for each exercise of this workout, the most recent first, without the one the
     * exercise has now: the chips of «Imposta una variante». By exercise of the workout; one without any is not there.
     */
    @Transactional(readOnly = true)
    public Map<UUID, List<String>> variantsUsed(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId).map(session -> {
            Map<app.myono.dto.ExerciseKey, List<String>> byExercise = new java.util.HashMap<>();
            for (app.myono.dto.UsedVariant used : sessions.variantsUsed(userId, PageRequest.of(0, VARIANTS_READ))) {
                List<String> names = byExercise.computeIfAbsent(used.exercise(), key -> new ArrayList<>());
                String how = app.myono.model.ExerciseVariant.key(used.variant());
                if (names.size() < VARIANT_CHIPS
                        && names.stream().noneMatch(name -> app.myono.model.ExerciseVariant.key(name).equals(how))) {
                    names.add(used.variant());
                }
            }
            Map<UUID, List<String>> chips = new java.util.HashMap<>();
            for (WorkoutExerciseLog exercise : session.getExercises()) {
                String now = app.myono.model.ExerciseVariant.key(exercise.getVariant());
                List<String> names = byExercise
                        .getOrDefault(app.myono.dto.ExerciseKey.ofLine(exercise.getCatalogId(), exercise.getExerciseName(), null),
                                List.of())
                        .stream().filter(name -> !app.myono.model.ExerciseVariant.key(name).equals(now)).toList();
                if (!names.isEmpty()) {
                    chips.put(exercise.getId(), names);
                }
            }
            return Map.copyOf(chips);
        }).orElseGet(Map::of);
    }

    /**
     * «Imposta una variante» (23/12, Luca: «ogni esercizio ha uno storico diverso per le varianti»): the free text the
     * exercise is done in today, or none. Only on an open exercise. The schedule remembers it like «Braccio singolo», so
     * the next «Esegui» starts from it; not for an exercise swapped for today, which is not the one of the schedule.
     */
    @Transactional
    public void variant(UUID userId, UUID sessionId, UUID exerciseLogId, String typed) {
        openExercise(userId, sessionId, exerciseLogId).ifPresent(exercise -> {
            exercise.variant(typed);
            UUID planId = exercise.getSession().getPlanId();
            if (planId == null || exercise.getPlanExerciseId() == null || exercise.getReplacedFrom() != null) {
                return;
            }
            plans.findByIdAndUserId(planId, userId)
                    .flatMap(plan -> plan.exercise(exercise.getPlanExerciseId()))
                    .ifPresent(line -> line.variant(exercise.getVariant()));
        });
    }

    /**
     * L'esercizio da aprire dopo uno concluso dall'ultima spunta (Luca, 21/10: <i>«apre il successivo»</i>; dal 24/10 senza
     * bottone, {@link #saveExercise}): il primo non concluso dopo questo, o se non ce n'è il primo non concluso prima.
     *
     * @return vuoto quando sono conclusi tutti, o quando la seduta non c'è o è d'altri
     */
    @Transactional(readOnly = true)
    public Optional<UUID> nextToOpen(UUID userId, UUID sessionId, UUID exerciseLogId) {
        return sessions.findByIdAndUserId(sessionId, userId).flatMap(session -> {
            List<WorkoutExerciseLog> all = session.getExercises();
            int at = java.util.stream.IntStream.range(0, all.size())
                    .filter(i -> all.get(i).getId().equals(exerciseLogId)).findFirst().orElse(-1);
            if (at < 0) {
                return Optional.empty();
            }
            return java.util.stream.Stream.concat(all.subList(at + 1, all.size()).stream(), all.subList(0, at).stream())
                    .filter(other -> !other.isConcluded())
                    .map(WorkoutExerciseLog::getId)
                    .findFirst();
        });
    }

    /**
     * Removes an exercise from the workout in progress.
     *
     * <p>Only one added during the session. A planned exercise stays on the card even when it is
     * skipped, because the fact that it was skipped is information the coach reads — deleting it
     * would make a half-done workout look like a complete one, which is a bug this application has
     * already had once (see the finished-recap comment in workout-tracker.html).
     *
     * @return whether anything was removed
     */
    @Transactional
    public boolean removeAddedExercise(UUID userId, UUID sessionId, UUID exerciseLogId) {
        return openExercise(userId, sessionId, exerciseLogId)
                .map(exercise -> exercise.getSession().removeAddedExercise(exerciseLogId))
                .orElse(false);
    }

    /** Saves the athlete's free-text note for the session as a whole. */
    @Transactional
    public void updateSessionNote(UUID userId, UUID sessionId, String notes) {
        sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished())
                .ifPresent(session -> session.updateNotes(clean(notes, TextLimits.WORKOUT_NOTES)));
    }

    /**
     * L'andamento dei carichi di ogni esercizio di una seduta: una lettura sola per tutta la
     * schermata.
     *
     * <p><i>"Aggiungi per ogni esercizio una voce trend carichi... per vedere incrementi nel
     * tempo."</i> Nella carta di ogni esercizio c'è una miniatura, e una miniatura per esercizio
     * fatta con una lettura per esercizio è la forma che arriva in produzione e muore all'ottava
     * carta. Il database raggruppa una volta per tutti.
     *
     * <p>Dal 05/10 ogni riga ha le sedute del suo <b>esercizio</b> ({@link app.myono.dto.ExerciseKey}): da ogni scheda,
     * e anche un esercizio scritto a mano o aggiunto in palestra, per il suo nome. Una seduta con soli nomi segnaposto
     * non chiede niente.
     *
     * <p>La mappa è per id della riga della seduta, perché è quello che la pagina ha in mano mentre disegna.
     *
     * @return una voce per ogni esercizio che ha almeno due sedute alle spalle; gli altri non
     *         compaiono, perché un andamento con un punto solo non è un andamento
     */
    @Transactional(readOnly = true)
    public Map<UUID, LoadTrendView> loadTrends(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .map(session -> {
                    java.time.ZoneId zone = clock.zoneOf(userId);
                    List<app.myono.dto.ExerciseLoadPoint> punti = exerciseHistory.points(userId,
                            session.getExercises().stream().map(WorkoutSessionService::keyOf).toList(), TREND_ROWS);
                    Map<UUID, LoadTrendView> trends = new java.util.HashMap<>();
                    for (WorkoutExerciseLog exercise : session.getExercises()) {
                        List<app.myono.dto.ExerciseLoadPoint> suoi = ofTheExercise(punti, keyOf(exercise));
                        if (suoi.isEmpty()) {
                            continue;
                        }
                        LoadTrendView trend = LoadTrendView.fromMoments(
                                exercise.getExerciseName(), momenti(suoi, zone));
                        if (trend.hasTrend()) {
                            trends.put(exercise.getId(), trend);
                        }
                    }
                    return trends;
                })
                .orElseGet(Map::of);
    }

    /**
     * Gli andamenti di una scheda, per voce di scheda: quello che serve alla pagina della scheda.
     *
     * <p><i>"Devo poter vedere il trend anche in modifica scheda e storico."</i> È la stessa
     * lettura che fa la schermata dell'allenamento — un {@code GROUP BY} solo per tutti gli
     * esercizi — cambia solo la chiave della mappa: lì la riga della seduta, qui la voce della scheda, perché è
     * quello che le due pagine hanno in mano mentre disegnano.
     *
     * <p>Ogni voce porta le sedute del suo esercizio, da ogni scheda ({@link app.myono.dto.ExerciseKey}): non quelle della
     * voce quando era un altro esercizio. Fino al 05/10 una voce collegata prendeva anche le sedute della voce di prima
     * del collegamento, e una libera tutte le sue: dopo «Sostituisci» la panca inclinata mostrava la piana.
     *
     * <p>La scheda la passa chi chiama, che l'ha già letta con l'atleta dentro la query: rileggerla qui era una query in
     * più per ogni pagina della scheda e per ogni scheda del ritratto (scan del ramo, 05/10). I punti si leggono con
     * l'atleta dentro la query, come sempre.
     *
     * @return una voce per ogni esercizio con almeno due sedute alle spalle
     */
    @Transactional(readOnly = true)
    public Map<UUID, LoadTrendView> loadTrendsOfPlan(UUID userId, app.myono.dto.TrainingPlanView plan) {
        java.time.ZoneId zone = clock.zoneOf(userId);
        List<app.myono.dto.PlanExerciseView> voci = plan.exercises();
        List<app.myono.dto.ExerciseLoadPoint> punti = exerciseHistory.points(userId,
                voci.stream().map(app.myono.dto.PlanExerciseView::key).toList(),
                TREND_ROWS);

        Map<UUID, LoadTrendView> trends = new java.util.HashMap<>();
        for (app.myono.dto.PlanExerciseView voce : voci) {
            List<app.myono.dto.ExerciseLoadPoint> suoi =
                    ofTheExercise(punti, voce.key());
            if (suoi.isEmpty()) {
                continue;
            }
            LoadTrendView trend = LoadTrendView.fromMoments(voce.name(), momenti(suoi, zone));
            if (trend.hasTrend()) {
                trends.put(voce.id(), trend);
            }
        }
        return trends;
    }

    /** Quale esercizio è una riga di seduta: un'alternativa scelta per oggi è il suo nome. */
    private static app.myono.dto.ExerciseKey keyOf(WorkoutExerciseLog exercise) {
        return exercise.key();
    }

    /** I punti di un esercizio, uno per seduta: due righe della stessa seduta sono un punto, il più alto. */
    private static List<app.myono.dto.ExerciseLoadPoint> ofTheExercise(List<app.myono.dto.ExerciseLoadPoint> punti,
            app.myono.dto.ExerciseKey key) {
        Map<java.time.Instant, app.myono.dto.ExerciseLoadPoint> perSeduta = new java.util.HashMap<>();
        for (app.myono.dto.ExerciseLoadPoint punto : punti) {
            if (punto.key().equals(key)) {
                perSeduta.merge(punto.when(), punto,
                        (one, other) -> one.kg().compareTo(other.kg()) >= 0 ? one : other);
            }
        }
        return List.copyOf(perSeduta.values());
    }

    /**
     * L'andamento di una voce di scheda, con le ripetizioni: il foglio aperto dalla scheda.
     *
     * <p>Lo stesso di quello aperto dalla seduta, per lo stesso esercizio — è l'esercizio della voce a identificarlo,
     * non la voce — ed è il motivo per cui il conto sta in un posto solo.
     */
    @Transactional(readOnly = true)
    public Optional<LoadTrendView> loadTrendOfPlanExercise(UUID userId, UUID planId,
            UUID planExerciseId) {
        return plans.findByIdAndUserId(planId, userId)
                .flatMap(plan -> plan.getExercises().stream()
                        .filter(exercise -> exercise.getId().equals(planExerciseId))
                        .findFirst())
                .map(exercise -> conStorico(userId, exercise.key(),
                        app.myono.model.ExerciseVariant.named(exercise.getName(), exercise.getVariant())));
    }

    /**
     * Lo stesso andamento per un esercizio solo, con le ripetizioni di ogni serie più pesante: è il
     * foglio che si apre dalla scritta sotto la carta.
     *
     * <p>Qui le ripetizioni servono, quindi il massimo non lo può fare il database: la riga che
     * conta è la serie più pesante <i>con le sue ripetizioni</i>, e quale sia si decide qui. Senza,
     * il grafico racconterebbe salite che non ci sono state — 70 kg per 3 dopo 65 per 8 è un punto
     * più in alto e quasi mai un progresso.
     *
     * <p>Anche un esercizio aggiunto in palestra ha il suo storico, per il suo nome (05/10); solo il nome segnaposto
     * non ne ha, e il foglio si apre lo stesso e lo dice - "falla comparire sempre con quel messaggio".
     */
    @Transactional(readOnly = true)
    public Optional<LoadTrendView> loadTrend(UUID userId, UUID sessionId, UUID exerciseLogId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .flatMap(session -> session.exercise(exerciseLogId))
                .map(exercise -> conStorico(userId, keyOf(exercise),
                        app.myono.model.ExerciseVariant.named(exercise.getExerciseName(), exercise.getVariant())));
    }

    /**
     * «Trend tempi» di un blocco di una seduta a blocchi (09/10): lo stesso blocco della stessa scheda nelle sedute fatte,
     * dalla prima alla piu' recente - la media delle ripetute spuntate e la piu' veloce, o su un blocco a tempo la
     * distanza fatta. Un blocco senza misura, o aggiunto in seduta, o una seduta senza scheda, non ha con chi
     * confrontarsi: il foglio si apre lo stesso e lo dice, come quello dei carichi.
     *
     * @return vuoto quando il blocco non e' di questa seduta, o la seduta non e' dell'atleta
     */
    @Transactional(readOnly = true)
    public Optional<BlockTrendView> blockTrend(UUID userId, UUID sessionId, UUID blockId) {
        return sessions.findByIdAndUserId(sessionId, userId).flatMap(session -> session.block(blockId).map(block -> {
            BlockTrendView.Metric metric = block.getDistanceM() != null ? BlockTrendView.Metric.TIME
                    : BlockTrendView.Metric.DISTANCE;
            if (session.getPlanId() == null || block.isAddedDuringSession()
                    || block.getDistanceM() == null && block.getDurationS() == null) {
                return BlockTrendView.none(metric);
            }
            List<Object[]> rows = metric == BlockTrendView.Metric.TIME
                    ? sessions.timesOfBlock(userId, session.getPlanId(), block.getPosition(), block.getKind().name(),
                            block.getDistanceM(), TREND_SESSIONS)
                    : sessions.distancesOfBlock(userId, session.getPlanId(), block.getPosition(),
                            block.getKind().name(), block.getDurationS(), TREND_SESSIONS);
            return BlockTrendView.of(metric, rows.stream().map(BlockTrendView.Row::of).toList(), clock.zoneOf(userId),
                    TREND_SESSIONS);
        }));
    }


    /**
     * I punti del database in ordine di lettura, tagliati dalla parte vecchia.
     *
     * <p>Erano due copie identiche, una per ciascuna delle due mappe qui sopra: la seconda è nata
     * copiando la prima, e due conti uguali scritti due volte sono due conti che prima o poi
     * divergono — che è esattamente quello che era successo al terzo, il foglio, rimasto a
     * raggruppare per giorno mentre questi due contavano per seduta.
     *
     * <p>Senza ripetizioni: il grafico piccolo non le mostra, e il database qui dà un {@code max}
     * e basta.
     */
    private static List<LoadTrendView.Moment> momenti(List<app.myono.dto.ExerciseLoadPoint> punti,
            java.time.ZoneId zone) {
        return punti.stream()
                // Dal database arrivano dalla piu' recente: il grafico legge dall'inizio, e la
                // finestra si taglia dalla parte vecchia.
                .sorted(java.util.Comparator.comparing(app.myono.dto.ExerciseLoadPoint::when))
                .skip(Math.max(0, punti.size() - TREND_SESSIONS))
                .map(punto -> new LoadTrendView.Moment(
                        java.time.LocalDateTime.ofInstant(punto.when(), zone), punto.kg(), null))
                .toList();
    }

    /**
     * Le sedute di un esercizio, con la serie più pesante di ognuna.
     *
     * <p>Il raggruppamento sta in {@link LoadTrendView#fromSets}, con il perché: qui c'era una
     * mappa per data solare, e due sedute nello stesso giorno diventavano un punto solo.
     */
    private LoadTrendView conStorico(UUID userId, app.myono.dto.ExerciseKey key, String nome) {
        return LoadTrendView.fromSets(nome, exerciseHistory.sets(userId, key, TREND_ROWS), clock.zoneOf(userId),
                TREND_SESSIONS);
    }

    /**
     * The athlete's own words from one workout: the session note, and the note on every exercise.
     *
     * <p>One string rather than one call each. A hard session can carry a note on six exercises,
     * and six extractions of one line apiece would cost six calls to find the one sentence that
     * matters - while also losing the thing that makes it make sense, which is that all six are
     * about the same hour. The exercise name goes in front of each note so "ha cominciato a far
     * male alla terza serie" is attached to what they were doing at the time.
     *
     * <p>Null when they wrote nothing, which is the common case and buys nothing at all.
     */
    private static String everythingWrittenIn(WorkoutSession session) {
        StringBuilder words = new StringBuilder();
        if (session.getNotes() != null && !session.getNotes().isBlank()) {
            words.append(session.getNotes().strip()).append('\n');
        }
        for (WorkoutExerciseLog exercise : session.getExercises()) {
            if (exercise.getNote() != null && !exercise.getNote().isBlank()) {
                words.append(exercise.getExerciseName()).append(": ")
                        .append(exercise.getNote().strip()).append('\n');
            }
        }
        // E le note dei blocchi, su una seduta a blocchi: «il polpaccio tirava alla quarta» vale quanto in palestra.
        for (WorkoutBlockLog block : session.getBlocks()) {
            if (block.getNote() != null && !block.getNote().isBlank()) {
                words.append(block.getPosition()).append(": ").append(block.getNote().strip()).append('\n');
            }
        }
        return words.isEmpty() ? null : words.toString();
    }

    /**
     * "Termina Allenamento": closes the session, and nothing else that makes the athlete wait.
     *
     * <p><b>The coach's summary is not asked here</b> (21/10, Luca, with «Un attimo…» under «Termina allenamento»:
     * <i>«deve passare immediatamente a una schermata di riepilogo»</i>). It was, and the button waited for the model -
     * seconds, or the minute of a slow provider - before the page could change. Now the page arrives at once and asks
     * for it itself ({@link #summarise}), while the athlete reads the cards.
     *
     * <p>Everything the workout teaches is still done before returning, in the one transaction: the schedule learns the
     * loads, the progression is worked out, the workout enters the history - so the trend of each exercise already has
     * today's loads when the recap opens. What was written during the workout goes to the notes reading, which is
     * {@code @Async}.
     *
     * <p>The session note is not a parameter: it is already stored, by its own form, and finishing
     * reads it as it is. It used to be one, the finish form never sent it, and every finished
     * workout lost its note - before the reading below could make it a note for the coach (scan
     * S-146).
     *
     * @return false when the session does not belong to this athlete
     */
    public boolean finish(UUID userId, UUID sessionId) {
        return finish(userId, sessionId, true);
    }

    /**
     * «Termina», dicendo se la scheda della seduta impara da lei.
     *
     * <p>Sempre, tranne con «Salva come scheda nuova» su una scheda cambiata (14/11, Luca: <i>«in modo che l'originale
     * rimanga e ne crei una copia»</i>): la copia nasce con i carichi di oggi, e la scheda di partenza resta com'era - né i
     * carichi, né le serie e gli esercizi segnati da tenere, né il prossimo aumento. Le righe alleggerite per un dolore si
     * segnano lo stesso ({@link WorkoutExerciseLog#closeUnderPain}): quello è lo storico dell'esercizio, non la scheda.
     *
     * @param thePlanLearns false quando la scheda di partenza non deve cambiare per questa seduta
     */
    public boolean finish(UUID userId, UUID sessionId, boolean thePlanLearns) {
        // Everything the athlete typed during this workout, gathered inside the transaction where
        // the entities are still attached and handed over afterwards as one string. See below.
        java.util.concurrent.atomic.AtomicReference<String> written =
                new java.util.concurrent.atomic.AtomicReference<>();
        Boolean found = transactions.execute(status ->
                sessions.findByIdAndUserId(sessionId, userId).map(session -> {
                    if (session.isFinished()) {
                        return true;
                    }
                    session.finish();
                    written.set(everythingWrittenIn(session));
                    // Una seduta a blocchi non riscrive la scheda e non ha l'analisi della palestra (09/10): entra
                    // nello storico con il suo sport, e la seduta programmata di quel giorno e' fatta.
                    if (session.usesBlocks()) {
                        history.record(userId, session);
                        return true;
                    }
                    // The schedule learns from the workout before the transaction commits. It is
                    // deliberately not conditional on the coach answering.
                    writeBackInto(userId, session, thePlanLearns);
                    // And, once the loads are up to date, works out whether the next run should go
                    // heavier - here, on finishing, so the suggestion is ready and the next "Esegui"
                    // does not wait for it. Asked for exactly this way. Not for a schedule that must stay
                    // as it was (14/11, «Salva come scheda nuova»).
                    if (thePlanLearns) {
                        refreshProgression(userId, session);
                    }
                    // Into the one history before any network call. The workout must reach the
                    // dashboard whether or not the provider answers.
                    history.record(userId, session);
                    return true;
                }).orElse(false));

        // What they wrote while training, read once for anything worth keeping. The most useful
        // sentences an athlete ever writes about their body are in here - "il ginocchio ha
        // cominciato a far male alla terza serie" is an injury reported at the moment it happened -
        // and until now these notes reached the coach's cards as context and never became a note,
        // so a week later nothing in the application knew.
        //
        // Once per finished workout, not once per note saved. A note is saved on every edit while
        // the workout is open, and reading each one would buy a call per keystroke-worth of typing
        // for the same sentence. Finishing is the moment all of it exists and none of it will
        // change again.
        //
        // After the commit, with a string gathered inside it. Built in the transaction because the
        // exercise logs are lazy and another thread cannot load them; called out here because a
        // transaction that rolls back must not leave a note behind about a workout nobody finished.
        if (written.get() != null) {
            selfReports.readAndRemember(userId, written.get(), "workout");
        }
        return Boolean.TRUE.equals(found);
    }

    /**
     * Quello che c'è dentro a una seduta di palestra, serie per serie, come lo legge il commento di fine seduta
     * ({@link GymCoachService#sessionContext}): le serie previste e fatte, quelle non fatte, il carico contro l'ultima
     * volta di ogni esercizio, gli esercizi tolti, sostituiti o alleggeriti per un dolore, le note. Per «Valuta questo
     * allenamento» sulla Home (02/12, Luca: <i>«Già il commento alla fine della sessione in palestra vede nello specifico
     * cosa hai fatto dentro le serie. Quindi la logica per fargliele leggere c'è»</i>), in una transazione sua e breve.
     *
     * @return il testo, o vuoto se la seduta non è dell'atleta o è a blocchi (il suo allenamento lo dicono i giri e le serie
     *         secondo per secondo, come gli altri sport)
     */
    public Optional<String> whatWasDone(UUID userId, UUID sessionId) {
        if (userId == null || sessionId == null) {
            return Optional.empty();
        }
        Done done = transactions.execute(status ->
                sessions.findByIdAndUserId(sessionId, userId)
                        .filter(session -> !session.usesBlocks())
                        .map(session -> new Done(coach.sessionContext(session), session.getExercises().stream()
                                .filter(exercise -> !exercise.isLeftOut())
                                .map(WorkoutExerciseLog::key)
                                .distinct().toList()))
                        .orElse(null));
        if (done == null) {
            return Optional.empty();
        }
        // L'andamento di ogni esercizio sulle ultime sedute (Luca, 02/12: «per la palestra devi anche analizzare il trend
        // [...] confrontare lo storico e ricavarne un trend»): i conti di ExerciseTrends, quelli del coach, in una lettura.
        StringBuilder text = new StringBuilder(done.context());
        Map<app.myono.dto.ExerciseKey, ExerciseTrends.Trend> trends =
                exerciseTrends.of(userId, done.keys(), clock.zoneOf(userId));
        if (!trends.isEmpty()) {
            text.append("\nTREND OF EACH EXERCISE over its last ").append(ExerciseTrends.SESSIONS)
                    .append(" sessions, this one included, computed by the app (top set, volume, sets left undone,")
                    .append(" rests; the verdict is the app's own rule):\n");
            trends.values().forEach(trend -> {
                text.append("- ").append(trend.line()).append('\n');
                trend.notes().forEach(note -> text.append("  note: ").append(note).append('\n'));
            });
        }
        return Optional.of(text.toString());
    }

    /** Quello che {@link #whatWasDone} legge nella sua transazione: il testo della seduta e i suoi esercizi. */
    private record Done(String context, List<app.myono.dto.ExerciseKey> keys) {
        Done {
            keys = keys == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(keys));
        }
    }

    /**
     * The coach's closing analysis of a finished gym workout, asked by the recap page once it is on screen.
     *
     * <p>Once: a summary already written is given back as it is, and costs nothing. The workout state is read in a
     * transaction of its own and the provider is contacted outside it, so a slow coach holds no database connection;
     * the summary is stored afterwards only if the session still matches the snapshot the model actually saw.
     *
     * @return the summary, or why there is none (a busy provider, a reached cap); empty when the session is not this
     *         athlete's, is still open, or is a block workout, which has no gym analysis
     */
    public Optional<GymCoachReply> summarise(UUID userId, UUID sessionId) {
        SummarySnapshot snapshot = transactions.execute(status ->
                sessions.findByIdAndUserId(sessionId, userId)
                        .filter(WorkoutSession::isFinished)
                        .filter(session -> !session.usesBlocks())
                        .map(session -> new SummarySnapshot(session.getAiSummary(),
                                session.getAiSummary() == null ? coach.sessionContext(session) : null))
                        .orElse(null));
        if (snapshot == null) {
            return Optional.empty();
        }
        if (snapshot.existing() != null) {
            return Optional.of(GymCoachReply.answered(snapshot.existing()));
        }
        GymCoachReply reply = coach.sessionSummary(userId, snapshot.context());
        if (reply.isAnswered()) {
            transactions.executeWithoutResult(status ->
                    sessions.findByIdAndUserId(sessionId, userId)
                            .filter(WorkoutSession::isFinished)
                            .filter(session -> session.getAiSummary() == null)
                            .filter(session -> snapshot.context().equals(coach.sessionContext(session)))
                            .ifPresent(session -> session.recordSummary(reply.safeHtml())));
        }
        return Optional.of(reply);
    }

    /**
     * How long a workout may sit with no set ticked before it closes by itself: Davide, 25/09
     * (S-080). Before, a session forgotten open for 14 hours wrote «Calorie totali 1475».
     */
    static final java.time.Duration FORGOTTEN_AFTER = java.time.Duration.ofHours(2);

    /** Forgotten workouts closed per sweep; the rest wait ten minutes, which costs nobody anything. */
    private static final int SWEEP_BATCH = 100;

    /** The longest a workout closed by itself can last, the same three hours the calories credit. */
    private static final java.time.Duration LONGEST_CLOSED_BY_ITSELF =
            java.time.Duration.ofMinutes(WorkoutEnergyEstimate.MAX_CREDITED_MINUTES);

    /**
     * Closes the workouts left open: every ten minutes, those with no set ticked for two hours.
     *
     * <p>Every ten minutes and not at night, because the rule is «dopo due ore» and a night job
     * would leave a morning session open until the next morning - on the home, in the monitor, in
     * the coach's prompt - which is the defect itself.
     */
    @Scheduled(fixedDelayString = "${app.workout.forgotten-sweep-ms:600000}",
            initialDelayString = "${app.workout.forgotten-sweep-ms:600000}")
    public void closeForgottenWorkouts() {
        Instant now = Instant.now();
        for (ForgottenWorkout forgotten : sessions.findForgotten(now.minus(FORGOTTEN_AFTER),
                PageRequest.of(0, SWEEP_BATCH))) {
            try {
                closeForgotten(forgotten, now);
            } catch (RuntimeException failed) {
                // One workout that cannot be closed must not keep the others open; it is tried again
                // at the next sweep.
                log.warn("Could not close forgotten workout {}: {}", forgotten.id(), failed.toString());
            }
        }
    }

    /**
     * Closes one forgotten workout the way "Termina" does, without the model.
     *
     * <p>Davide's rules: with no set ticked it is deleted - there is nothing in it to keep; otherwise
     * it ends at the last ticked set, or after the duration the athlete wrote. The schedule learns
     * from it, the progression moves and it reaches the history, as on "Termina". What it does
     * <b>not</b> do is call the model - no closing analysis, no reading of the notes - because nobody
     * is waiting for it, and a workout forgotten open is not one to spend the athlete's allowance on.
     *
     * <p>Rechecked on the row just loaded: a set ticked between the sweep's query and this
     * transaction keeps the workout open.
     *
     * <p>Clamped to three hours from the start: a workout whose start was moved back to a past day
     * and then ticked today would otherwise last from that day to now.
     */
    void closeForgotten(ForgottenWorkout forgotten, Instant now) {
        Instant idleSince = now.minus(FORGOTTEN_AFTER);
        transactions.executeWithoutResult(status ->
                sessions.findByIdAndUserId(forgotten.id(), forgotten.userId()).ifPresent(session -> {
                    if (session.isFinished()) {
                        return;
                    }
                    if (session.completedSets() == 0) {
                        if (session.getStartedAt().isBefore(idleSince)) {
                            sessions.delete(session);
                            log.info("Workout session {} deleted: open for two hours with no set ticked",
                                    session.getId());
                        }
                        return;
                    }
                    Instant last = session.lastTicked();
                    Instant end = last == null ? session.getStartedAt() : last;
                    if (end.isAfter(idleSince)) {
                        return;
                    }
                    Instant longest = session.getStartedAt().plus(LONGEST_CLOSED_BY_ITSELF);
                    if (end.isAfter(longest)) {
                        end = longest;
                    }
                    if (end.isBefore(session.getStartedAt())) {
                        end = session.getStartedAt();
                    }
                    session.finishAt(end, now);
                    if (!session.usesBlocks()) {
                        writeBackInto(forgotten.userId(), session, true);
                        refreshProgression(forgotten.userId(), session);
                    }
                    history.record(forgotten.userId(), session);
                    log.info("Workout session {} closed by itself, two hours after its last set",
                            session.getId());
                }));
    }

    /** The widest duration an athlete may write, matching the CHECK in V118. */
    static final int MOST_STATED_MINUTES = 600;

    /**
     * The duration of a workout written up afterwards, in minutes, or null to go back to the clock.
     *
     * <p>Davide, 25/09 (S-080): a workout logged afterwards took the minutes between the first and
     * the last tap - three minutes, 78 kcal instead of about 236. The athlete writes how long it
     * lasted, and "Termina" closes it with that ({@link WorkoutSession#finishAt}).
     *
     * @return false when the workout is not this athlete's, is already closed, or the minutes are
     *         outside 1 to {@value #MOST_STATED_MINUTES}
     */
    @Transactional
    public boolean stateDuration(UUID userId, UUID sessionId, Integer minutes) {
        if (minutes != null && (minutes < 1 || minutes > MOST_STATED_MINUTES)) {
            return false;
        }
        return sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished())
                .map(session -> {
                    session.setStatedMinutes(minutes);
                    return true;
                })
                .orElse(false);
    }

    /** What {@link #summarise} reads before calling the coach: the summary already there, or what the coach is shown. */
    private record SummarySnapshot(String existing, String context) {
    }

    /**
     * Carries what was actually lifted back into the schedule, so next time starts from it.
     *
     * <p>Asked for by Davide: <i>"quando eseguo e modifico carichi, rep o riposi deve salvarli nella
     * scheda e modificarla per le prossime volte"</i>. Progressive overload is the whole point of
     * writing a load down, and a schedule that keeps proposing 40 kg after three weeks of 50 is a
     * schedule the athlete stops reading.
     *
     * <p><b>At the end, not as you go, and the reason is the deviation badge.</b> Rewriting the plan
     * the moment a field is saved would make the plan equal to what was just done — so nothing would
     * ever read as different from the plan again, the "modificato" badge would never appear, and
     * the coach's summary would have nothing to comment on. Those exist because the gap between planned
     * and done is the interesting part. Closing it at the end keeps the gap visible for the whole
     * session and still leaves the schedule updated for next time.
     *
     * <p><b>Only sets that were ticked.</b> A logged set starts as a copy of the planned one, so an
     * untouched set reads back as a perfect execution of the plan — writing those back would be the
     * plan overwriting itself with itself, and worse, a workout abandoned after two sets would push
     * the remaining plan's own values back over themselves as though they had been performed.
     *
     * <p>Matched by position within the exercise, which is what the copy at start used. A set added
     * with «+ Aggiungi serie» is not matched: it goes to the end of the schedule's exercise, and only
     * when «Memorizza per prossime sedute» was ticked. An exercise added during the session has no
     * {@code planExerciseId}; it joins the schedule the same way, in {@link #keepAddedExercises}.
     *
     * <p><b>Una seduta di scarico</b> (V195, 03/11) riscrive ripetizioni e recuperi, mai i carichi: sono quelli più
     * leggeri di una settimana, e la scheda resta la scheda. <b>Un esercizio alleggerito per un dolore</b> non riscrive
     * niente: con «Abbassa», e dal 06/11 anche fatto più leggero a mano sotto l'avviso
     * ({@link WorkoutExerciseLog#closeUnderPain}). <b>Con «Salva come scheda nuova»</b> ({@code thePlanLearns} falso, 14/11)
     * non riscrive niente: la copia ha già i numeri di oggi, e la scheda di partenza resta com'era.
     */
    private void writeBackInto(UUID userId, WorkoutSession session, boolean thePlanLearns) {
        if (session.getPlanId() == null) {
            return;
        }
        plans.findByIdAndUserId(session.getPlanId(), userId).ifPresent(plan -> {
            boolean changed = false;
            // Fatto più leggero per un dolore senza premere «Abbassa» (06/11): vale per oggi, non per la scheda.
            // Un esercizio aggiunto durante la seduta non ha voce di scheda, e il Set immutabile solleva su null.
            java.util.Set<UUID> underPain = gymPain.linesUnderPain(userId, plan.getExercises(), Instant.now());
            session.getExercises().stream()
                    .filter(exercise -> exercise.getPlanExerciseId() != null
                            && underPain.contains(exercise.getPlanExerciseId()))
                    .forEach(WorkoutExerciseLog::closeUnderPain);
            // «Salva come scheda nuova» (14/11): la scheda di partenza resta com'era, e la riga sopra è dello storico.
            if (!thePlanLearns) {
                return;
            }
            for (WorkoutExerciseLog exercise : session.getExercises()) {
                // Un esercizio sostituito per oggi non riscrive la voce: i suoi pesi sono di un
                // altro esercizio; e nemmeno uno alleggerito per un dolore.
                if (!exercise.countsForThePlan()) {
                    continue;
                }
                var planExercise = plan.exercise(exercise.getPlanExerciseId());
                if (planExercise.isEmpty()) {
                    // The schedule was edited since the workout started and this exercise is gone.
                    // Nothing to write back to; the workout keeps its own record either way.
                    continue;
                }
                List<app.myono.model.TrainingPlanSet> planSets = planExercise.get().getSets();
                for (WorkoutSetLog set : exercise.getSets()) {
                    if (!set.isCompleted()) {
                        continue;
                    }
                    if (set.isAddedDuringSession()) {
                        // Una serie aggiunta con «+ Aggiungi serie»: entra in fondo alla voce della
                        // scheda solo se l'atleta ha spuntato «Memorizza per prossime sedute», e
                        // solo fatta. Altrimenti la quarta serie di un esercizio da tre e' affare
                        // di questa seduta.
                        if (exercise.isKeptInPlan()
                                && planSets.size() < MAX_SETS_PER_EXERCISE) {
                            // Nella settimana di scarico con il carico dell'ultima serie della scheda: quello della
                            // seduta è leggero per scelta.
                            BigDecimal kg = session.isLighter() && !planSets.isEmpty()
                                    ? planSets.get(planSets.size() - 1).getWeightKg() : set.getWeightKg();
                            planExercise.get().addSet(ids.newId(), set.getReps(), kg, set.getRestSeconds());
                            changed = true;
                        }
                        continue;
                    }
                    int index = set.getPosition() - 1;
                    if (index < 0 || index >= planSets.size()) {
                        // Past the end of the planned ones without being added here: the schedule
                        // lost sets since the workout started. Nothing to write back to.
                        continue;
                    }
                    // Una seduta di scarico (03/11) riscrive ripetizioni e recuperi, non i carichi: quelli leggeri sono di
                    // questa settimana, e la settimana dopo la scheda torna con i suoi.
                    app.myono.model.TrainingPlanSet planned = planSets.get(index);
                    planned.update(set.getReps(), session.isLighter() ? planned.getWeightKg() : set.getWeightKg(),
                            set.getRestSeconds());
                    changed = true;
                }
            }
            int kept = keepAddedExercises(plan, session);
            if (kept > 0) {
                // Un esercizio nuovo nella scheda, con il nome che aveva in palestra: da leggere.
                events.publishEvent(new PlanExercisesWritten(userId));
            }
            if (changed || kept > 0) {
                plan.touch();
                log.info("Schedule {} updated from workout {} ({} exercise(s) kept)", plan.getId(),
                        session.getId(), kept);
            }
        });
    }

    /**
     * Decide, dalle sedute passate di ogni esercizio della scheda, se alla prossima esecuzione debba salire di carico e di
     * quanto, e lo scrive sulla scheda, così il prossimo «Esegui» è immediato.
     *
     * <p>Runs on finishing rather than on starting — the athlete's own refinement: "analizza sempre
     * la scheda completata alla fine e non quando la rieseguo, in modo che abbia già le modifiche da
     * consigliare pronte e l'utente non debba aspettare". So the cost lands after a workout, not
     * before one.
     *
     * <p><b>La storia è dell'esercizio, da ogni scheda</b> (02/11, Luca: <i>«deve guardare gli incrementi passati e
     * consigliare lo stesso range più o meno»</i>): la panca fatta in due schede ha un passo solo e un ritmo solo. Prima
     * leggeva le sedute di questa scheda e basta. Con la storia, l'attrezzo dal catalogo ({@link LoadProgression#kitOf}) e
     * l'andamento che legge il coach ({@link ExerciseTrends}), la regola sta tutta in {@link LoadProgression}.
     *
     * <p><b>Una seduta di scarico non decide</b> (03/11): né il verdetto, né la storia da cui le altre lo imparano
     * ({@link #pastRuns}).
     */
    private void refreshProgression(UUID userId, WorkoutSession finished) {
        // Una seduta di scarico non decide niente (03/11): i suoi carichi sono leggeri per scelta, e il verdetto di prima
        // resta sulla scheda per la settimana dopo.
        if (finished.getPlanId() == null || finished.isLighter()) {
            return;
        }
        plans.findByIdAndUserId(finished.getPlanId(), userId).ifPresent(plan -> {
            // Quale esercizio e' ogni riga adesso: dopo «Sostituisci» la riga e' la stessa, l'esercizio no.
            Map<UUID, app.myono.dto.ExerciseKey> esercizi = new java.util.HashMap<>();
            Map<app.myono.dto.ExerciseKey, LoadProgression.Kit> attrezzi = new java.util.HashMap<>();
            plan.getExercises().forEach(line -> {
                app.myono.dto.ExerciseKey key = line.key();
                esercizi.put(line.getId(), key);
                attrezzi.putIfAbsent(key, LoadProgression.kitOf(links.valid(line.getCatalogId())
                        .map(app.myono.dto.CatalogExercise::equipment).orElse(null), line.getName()));
            });
            // Le ultime sedute con questi esercizi, non tutte quelle mai fatte, dalla piu' vecchia, senza quelle di scarico.
            List<Map<app.myono.dto.ExerciseKey, LoadProgression.Run>> storia = pastRuns(userId, attrezzi.keySet());
            Map<app.myono.dto.ExerciseKey, ExerciseTrends.Trend> andamenti =
                    exerciseTrends.of(userId, attrezzi.keySet(), clock.zoneOf(userId));
            Map<app.myono.dto.ExerciseKey, LoadProgression.Exercise> perEsercizio = new java.util.HashMap<>();
            attrezzi.forEach((key, kit) -> perEsercizio.put(key, new LoadProgression.Exercise(
                    storia.stream().map(seduta -> seduta.get(key)).filter(java.util.Objects::nonNull).toList(),
                    kit, andamenti.containsKey(key) && andamenti.get(key).isFalling())));
            // Il veto del check-up: il consiglio si trattiene quando l'atleta ha dichiarato di
            // essere stanco o indolenzito. Il piu' recente entro due giorni, che e' la lettura
            // vicina a questo allenamento - piu' vecchia di cosi' parla di un'altra settimana.
            boolean trattenuto = checkIns.recent(userId)
                    .map(oggi -> LoadProgression.tooTiredToProgress(
                            oggi.fatigueLevel(), oggi.sorenessLevel()))
                    // Nessun check-up recente non e' un veto: non sapere come sta l'atleta non e'
                    // la stessa cosa che saperlo stanco, e trattenere per assenza vorrebbe dire
                    // non consigliare mai a chi il check-up non lo compila.
                    .orElse(false);
            Map<app.myono.dto.ExerciseKey, BigDecimal> perChiave = progression.suggestions(perEsercizio, trattenuto);
            Map<UUID, BigDecimal> due = new java.util.HashMap<>();
            esercizi.forEach((line, key) -> {
                if (perChiave.containsKey(key)) {
                    due.put(line, perChiave.get(key));
                }
            });
            // Un esercizio alleggerito per un dolore in questa seduta non sale la volta dopo: il consiglio
            // verrebbe dall'ultima seduta prima del dolore (lotto 2, 06/10).
            finished.getExercises().stream().filter(e -> Boolean.TRUE.equals(e.getPainEased()))
                    .map(WorkoutExerciseLog::getPlanExerciseId).filter(java.util.Objects::nonNull)
                    .forEach(due::remove);
            // Every exercise gets the current verdict: a fresh step where one is due, and a cleared
            // step where the athlete has just caught up, so a stale "go heavier" never lingers.
            plan.getExercises().forEach(exercise ->
                    exercise.setCoachRaiseStep(due.get(exercise.getId())));
        });
    }

    /**
     * Com'è andato ogni esercizio in una seduta, per esercizio: il carico portato, e se le ripetizioni previste sono
     * state chiuse tutte.
     *
     * <p>Contano solo le righe che contano per una scheda ({@link WorkoutExerciseLog#countsForThePlan}): non quelle
     * aggiunte in palestra, che non hanno una voce e quindi nemmeno ripetizioni previste da centrare; non un'alternativa
     * per oggi, che è più leggera per scelta; non un esercizio alleggerito per un dolore. E non uno lasciato fuori, che
     * quel giorno non è stato fatto. Quale esercizio è lo dice {@link app.myono.dto.ExerciseKey}: dopo «Sostituisci» la
     * voce della panca inclinata è quella che era della piana, e i salti della piana le insegnavano di quanto salire
     * (Luca, 05/10: le sedute restano dell'esercizio con cui sono state fatte).
     *
     * <p>Il carico è la serie più pesante <b>spuntata</b>, o la più pesante prevista quando non è
     * stato spuntato niente: serve solo a misurare i salti passati, e una seduta non eseguita non
     * porta comunque nessun consiglio, perché le ripetizioni non sono state chiuse.
     */
    private static Map<app.myono.dto.ExerciseKey, LoadProgression.Run> comeEAndata(WorkoutSession session,
            java.util.Set<app.myono.dto.ExerciseKey> esercizi) {
        Map<app.myono.dto.ExerciseKey, LoadProgression.Run> runs = new java.util.HashMap<>();
        for (WorkoutExerciseLog exercise : session.getExercises()) {
            if (!exercise.countsForThePlan() || exercise.isLeftOut()) {
                continue;
            }
            app.myono.dto.ExerciseKey key = exercise.key();
            if (!esercizi.contains(key)) {
                continue;
            }
            BigDecimal done = heaviest(exercise, true);
            BigDecimal load = done != null ? done : heaviest(exercise, false);
            if (load == null) {
                continue;
            }
            LoadProgression.Run run =
                    new LoadProgression.Run(load, tutteLeRipetizioniChiuse(exercise));
            runs.merge(key, run, (a, b) ->
                    new LoadProgression.Run(a.load().max(b.load()),
                            a.allPlannedRepsDone() && b.allPlannedRepsDone()));
        }
        return runs;
    }

    /**
     * Se ogni serie prevista è stata spuntata e ha raggiunto le ripetizioni che la scheda chiedeva.
     *
     * <p>È la domanda della doppia progressione, e le risposte sono tre: sì, no, e «la scheda non
     * lo chiede». Le ultime due valgono uguale — <b>falso</b> — perché senza un bersaglio scritto
     * non si può dire di averlo centrato, e dopo la voce (100) non c'è più nessun ripiego che
     * decida al posto suo.
     *
     * <p>Un esercizio senza nemmeno una serie non è una seduta chiusa bene: è una carta vuota.
     */
    static boolean tutteLeRipetizioniChiuse(WorkoutExerciseLog exercise) {
        if (exercise.getSets().isEmpty()) {
            return false;
        }
        for (WorkoutSetLog set : exercise.getSets()) {
            if (!set.isCompleted()) {
                return false;
            }
            Integer previste = numeroIn(set.getPlannedReps());
            // Delle fatte il più basso: una forbice «8-10» spuntata senza toccarla dice che ne sono
            // state fatte almeno otto, non dieci, e la progressione sale solo quando la cima è stata
            // chiusa davvero (S-074).
            Integer fatte = piuBassoIn(set.getReps());
            if (previste == null || fatte == null || fatte < previste) {
                return false;
            }
        }
        return true;
    }

    /**
     * Il numero più alto scritto in un campo di ripetizioni, o null se non ce n'è nessuno.
     *
     * <p>Le ripetizioni sono testo libero e non un numero, perché la scheda può dire «8-10», «8+»
     * o «max»: il più alto è il bersaglio giusto in tutti e tre i casi, perché la doppia
     * progressione sale quando si chiude <b>la cima</b> della forbice. Dove non c'è nessuna cifra
     * — «max», un campo vuoto — non c'è niente da confrontare, e si resta fermi.
     */
    private static Integer numeroIn(String value) {
        java.util.OptionalInt piuAlto = numeriIn(value).max();
        return piuAlto.isPresent() ? piuAlto.getAsInt() : null;
    }

    /** Il numero più basso scritto in un campo di ripetizioni, o null se non ce n'è nessuno. */
    private static Integer piuBassoIn(String value) {
        java.util.OptionalInt piuBasso = numeriIn(value).min();
        return piuBasso.isPresent() ? piuBasso.getAsInt() : null;
    }

    /** Le cifre scritte in un campo di ripetizioni, come numeri: «8-10» sono 8 e 10. */
    private static java.util.stream.IntStream numeriIn(String value) {
        if (value == null) {
            return java.util.stream.IntStream.empty();
        }
        return java.util.regex.Pattern.compile("\\d+").matcher(value).results()
                .mapToInt(match -> Integer.parseInt(match.group()));
    }

    /** The heaviest weight among a exercise's sets — completed ones when {@code done}, else planned. */
    private static BigDecimal heaviest(WorkoutExerciseLog exercise, boolean done) {
        return exercise.getSets().stream()
                .filter(set -> !done || set.isCompleted())
                .map(set -> done ? set.getWeightKg() : set.getPlannedWeightKg())
                .filter(java.util.Objects::nonNull)
                .max(BigDecimal::compareTo)
                .orElse(null);
    }

    // ---------- «Come si esegue» nell'esecuzione ----------

    /**
     * La spiegazione di ogni esercizio della seduta. Prima quella della scheda, sotto «Come si esegue» (Luca, 12/10: <i>«la
     * stessa identica spiegazione anche nella sezione per l'esecuzione»</i>), letta e non copiata: una correzione sulla scheda
     * arriva anche alla seduta aperta. Poi, dal 10/12,
     * quella del catalogo per l'esercizio che la riga è, collegata o riconosciuta per nome (Davide: «è sparito "come si
     * esegue" ovunque. Come si esegue è importante, perché nella versione B2B ci sarà quello che gli ha scritto il PT»).
     *
     * <p>La scheda solo per un esercizio che oggi è ancora lui: uno sostituito per oggi si fa in un altro modo, e la
     * spiegazione dello squat sopra al goblet squat sarebbe sbagliata. Seduta e scheda dell'atleta: la proprietà sta nelle
     * due query.
     *
     * @return per id della riga della seduta, solo le spiegazioni non vuote
     */
    @Transactional(readOnly = true)
    public Map<UUID, String> howTo(UUID userId, UUID sessionId) {
        String language = org.springframework.context.i18n.LocaleContextHolder.getLocale().getLanguage();
        return sessions.findByIdAndUserId(sessionId, userId).map(session -> {
            Optional<TrainingPlan> plan = session.getPlanId() == null ? Optional.empty()
                    : plans.findByIdAndUserId(session.getPlanId(), userId);
            Map<UUID, String> how = new java.util.HashMap<>();
            for (WorkoutExerciseLog exercise : session.getExercises()) {
                Optional<String> fromThePlan = exercise.getPlanExerciseId() == null || exercise.getReplacedFrom() != null
                        ? Optional.empty()
                        : plan.flatMap(found -> found.exercise(exercise.getPlanExerciseId()))
                                .map(app.myono.model.TrainingPlanExercise::getNotes);
                fromThePlan.filter(notes -> !notes.isBlank())
                        .or(() -> catalog == null ? Optional.empty()
                                : catalog.find(exercise.getCatalogId())
                                        .or(() -> catalog.recognised(exercise.getExerciseName()))
                                        .map(found -> found.cue(language)))
                        .ifPresent(text -> how.put(exercise.getId(), text));
            }
            return Map.copyOf(how);
        }).orElseGet(Map::of);
    }

    /**
     * How hard each exercise of the session is pushed, from its card (21/12, «RIR 2» or «CED» beside the sets): read and not
     * copied, like «Come si esegue», and only for an exercise that is still the card's one today.
     *
     * @return by id of the session's row, only the exercises with a target
     */
    @Transactional(readOnly = true)
    public Map<UUID, Short> efforts(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> session.getPlanId() != null)
                .flatMap(session -> plans.findByIdAndUserId(session.getPlanId(), userId).map(plan -> {
                    Map<UUID, Short> efforts = new java.util.HashMap<>();
                    for (WorkoutExerciseLog exercise : session.getExercises()) {
                        if (exercise.getPlanExerciseId() != null && exercise.getReplacedFrom() == null) {
                            plan.exercise(exercise.getPlanExerciseId())
                                    .map(app.myono.model.TrainingPlanExercise::getEffort)
                                    .ifPresent(effort -> efforts.put(exercise.getId(), effort));
                        }
                    }
                    return Map.copyOf(efforts);
                }))
                .orElseGet(Map::of);
    }

    // ---------- gambe pesanti prima di una corsa dura ----------

    /**
     * Il riquadro in cima alla seduta: gli esercizi di gambe pesanti, con cosa si può fare di
     * ciascuno oggi, e sotto quelli che l'atleta ha cambiato o tolto per conto suo. Vuoto quando non
     * c'è niente da dire.
     *
     * <p>Le gambe pesanti sono gli esercizi che l'avviso di oggi dice pesanti, comunque siano adesso.
     * Gli altri tolti o sostituiti - con «Sostituisci per oggi», o tolti per una corsa che nel
     * frattempo si è spostata - stanno nella sezione dell'atleta, dove restano rimettibili. Fino al
     * 12/10 stavano tutti sotto «Gambe pesanti», e un «Pec fly al posto di Chest» scelto dall'atleta
     * sembrava un alleggerimento deciso da Myono (Luca: <i>«metti sezione sotto "cambiati o tolti da
     * te"»</i>).
     */
    @Transactional(readOnly = true)
    public Optional<HeavyLegsBrief> heavyLegsBrief(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished() && session.getPlanId() != null)
                .filter(session -> !isTheTest(userId, session.getId()))
                .flatMap(session -> {
                    Optional<HeavyLegs.Warning> warning =
                            heavyLegs.forSession(userId, session.getPlanId(), clock.today(userId));
                    Map<UUID, String> lighter = new java.util.HashMap<>();
                    warning.ifPresent(w -> w.heavy().forEach(h ->
                            lighter.put(h.planExerciseId(), h.lighter())));
                    java.util.Set<String> kept = keptIn(userId, session);
                    List<HeavyLegsBrief.Row> rows = new java.util.ArrayList<>();
                    List<HeavyLegsBrief.Row> own = new java.util.ArrayList<>();
                    session.getExercises().stream()
                            .filter(e -> e.getPlanExerciseId() != null)
                            .forEach(e -> {
                                HeavyLegsBrief.Row row = new HeavyLegsBrief.Row(e.getId(), e.getExerciseName(),
                                        lighter.get(e.getPlanExerciseId()), e.isLeftOut(), e.getReplacedFrom(),
                                        kept.contains(keptSubject(e.getId())));
                                if (lighter.containsKey(e.getPlanExerciseId())) {
                                    rows.add(row);
                                } else if (e.isLeftOut() || e.getReplacedFrom() != null) {
                                    own.add(row);
                                }
                            });
                    return rows.isEmpty() && own.isEmpty() ? Optional.empty()
                            : Optional.of(new HeavyLegsBrief(
                                    warning.map(HeavyLegs.Warning::keySuffix).orElse(null), List.copyOf(rows),
                                    List.copyOf(own)));
                });
    }

    /**
     * Cosa fare di un esercizio di gambe pesanti in questa seduta.
     *
     * <p><b>Solo per questa seduta</b>: <i>«proporre di eliminare esercizi di gambe pesanti da quella
     * scheda solo per quella seduta»</i>. La scheda non cambia mai (dal 20/11 nemmeno per «non carica le
     * gambe», che è stato tolto: le condizioni cambiano, e la proposta deve tornare ogni volta).
     *
     * <p>L'alternativa la prende il server dalla scheda, non dal modulo: un nome arrivato dal
     * browser sarebbe un nome qualunque scritto nello storico.
     */
    public enum HeavyLegsAction { LEAVE_OUT, PUT_BACK, LIGHTEN, UNDO_LIGHTEN, KEEP }

    @Transactional
    public void heavyLegs(UUID userId, UUID sessionId, UUID exerciseLogId, HeavyLegsAction action) {
        if (action == null) {
            return;
        }
        sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished() && session.getPlanId() != null)
                .ifPresent(session -> session.getExercises().stream()
                        .filter(e -> e.getId().equals(exerciseLogId) && e.getPlanExerciseId() != null)
                        .filter(e -> !e.isConcluded())
                        .findFirst()
                        .ifPresent(exercise -> {
                            switch (action) {
                                case LEAVE_OUT -> {
                                    undoSwap(userId, exercise);
                                    exercise.leaveOut();
                                }
                                case PUT_BACK -> exercise.putBack();
                                case UNDO_LIGHTEN -> undoSwap(userId, exercise);
                                case LIGHTEN -> planExercise(userId, session, exercise)
                                        .map(app.myono.model.TrainingPlanExercise::getLighterAlternative)
                                        .ifPresent(lighter -> putInPlace(exercise, lighter,
                                                links.of(lighter, null).catalogId()));
                                // «Lascialo così» (20/11): solo per oggi, e la scheda non cambia mai: la proposta torna ogni volta, perché le
                                // condizioni cambiano. L'elenco in cima tiene la riga, con lo stato.
                                case KEEP -> {
                                    if (changesSeen != null) {
                                        changesSeen.claim(userId, CoachNudges.Kind.CHANGES_SEEN.name(),
                                                keptSubject(exercise.getId()));
                                    }
                                }
                            }
                        }));
    }

    /**
     * Mette un esercizio al posto di quello della riga, <b>con la sua identità</b>: il suo id del catalogo, o nessuno se è
     * scritto a mano (08/10). La riga diventa quell'esercizio, e il suo storico - trend, chili dell'ultima volta, record - è
     * quello dell'esercizio che ha preso il posto, ritrovato quando l'atleta lo rifà; mai quello dell'esercizio sostituito,
     * di cui non porta più né l'id né il nome. Non entra nella scheda ({@link WorkoutExerciseLog#countsForThePlan}).
     */
    private void putInPlace(WorkoutExerciseLog exercise, String name, String catalogId) {
        exercise.replaceWith(name);
        exercise.linkToCatalog(catalogId);
        if (oneLimb(catalogId)) {
            exercise.singleLimb(true);
        }
    }

    /** How the schedule does an exercise: its group, one arm or one leg, its variant. After the sets, which follow the box. */
    private void doneAsInTheSchedule(WorkoutExerciseLog exercise, app.myono.model.TrainingPlanExercise planned) {
        exercise.muscle(planned.getMuscle());
        exercise.singleLimb(planned.isSingleLimb() || oneLimb(planned.getCatalogId()));
        exercise.variant(planned.getVariant());
    }

    /** An exercise whose name says one arm or one leg starts with its box ticked, or its kg count for one side only (29/12). */
    private boolean oneLimb(String catalogId) {
        return catalog != null && catalog.find(catalogId).filter(app.myono.dto.CatalogExercise::oneLimb).isPresent();
    }

    /**
     * Rimette l'esercizio della scheda, con il suo nome e il suo id del catalogo: quello della voce della scheda, o per
     * un esercizio aggiunto in palestra quello che il suo nome di prima dice.
     */
    private void undoSwap(UUID userId, WorkoutExerciseLog exercise) {
        if (exercise.getReplacedFrom() == null) {
            return;
        }
        String original = originalCatalogId(userId, exercise);
        if (oneLimb(exercise.getCatalogId())) {
            exercise.singleLimb(oneLimb(original) || planExercise(userId, exercise.getSession(), exercise)
                    .filter(app.myono.model.TrainingPlanExercise::isSingleLimb).isPresent());
        }
        exercise.undoReplace();
        exercise.linkToCatalog(original);
    }

    /** L'id del catalogo dell'esercizio di prima di una riga sostituita, o null se era scritto a mano. */
    private String originalCatalogId(UUID userId, WorkoutExerciseLog exercise) {
        if (exercise.getReplacedFrom() == null) {
            return exercise.getCatalogId();
        }
        WorkoutSession session = exercise.getSession();
        if (exercise.getPlanExerciseId() != null && session.getPlanId() != null) {
            Optional<String> fromPlan = plans.findByIdAndUserId(session.getPlanId(), userId)
                    .flatMap(plan -> plan.exercise(exercise.getPlanExerciseId()))
                    .map(app.myono.model.TrainingPlanExercise::getCatalogId);
            if (fromPlan.isPresent()) {
                return fromPlan.get();
            }
        }
        return links.of(exercise.getReplacedFrom(), null).catalogId();
    }

    private Optional<app.myono.model.TrainingPlanExercise> planExercise(UUID userId,
            WorkoutSession session, WorkoutExerciseLog exercise) {
        return plans.findByIdAndUserId(session.getPlanId(), userId)
                .flatMap(plan -> plan.exercise(exercise.getPlanExerciseId()));
    }

    /**
     * Il riquadro delle gambe pesanti.
     *
     * @param keySuffix {@code tomorrow.quality} e simili, o null quando oggi non c'è una corsa che
     *                  chieda gambe fresche
     * @param rows      gli esercizi che l'avviso di oggi dice pesanti; vuoto senza avviso
     * @param own       quelli che l'atleta ha cambiato o tolto per conto suo, fuori dalle gambe pesanti
     */
    public record HeavyLegsBrief(String keySuffix, List<Row> rows, List<Row> own) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public HeavyLegsBrief {
            own = own == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(own));
            rows = rows == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(rows));
        }

        /** Un esercizio: com'è adesso, e l'alternativa della scheda quando ce n'è una. */
        public record Row(UUID exerciseLogId, String name, String lighter, boolean leftOut,
                String replacedFrom, boolean kept) {

            /** Una riga con la proposta ancora da decidere (20/11): come fino ad allora. */
            public Row(UUID exerciseLogId, String name, String lighter, boolean leftOut, String replacedFrom) {
                this(exerciseLogId, name, lighter, leftOut, replacedFrom, false);
            }

            public boolean replaced() {
                return replacedFrom != null;
            }
        }

        /** La riga di questo esercizio fra le gambe pesanti, o null: l'esercizio mostra da sé le sue proposte (20/11). */
        public Row rowOf(UUID exerciseLogId) {
            return rows.stream().filter(row -> row.exerciseLogId().equals(exerciseLogId)).findFirst().orElse(null);
        }
    }

    /**
     * L'elenco «Cosa ti consiglio di cambiare» in cima alla scheda (20/11, Davide: <i>«sopra al primo esercizio e sotto il nome
     * della scheda voglio un elenco degli esercizi che il coach consiglia di modificare, uguale all'elenco presente in chat
     * quando mostra l'anteprima delle modifiche, e un tasto "ho capito" che lo chiude»</i>): le gambe pesanti prima di una corsa
     * dura e gli avvisi del dolore, dei DOMS e della stanchezza, in una lista sola, con le zone che caricano.
     *
     * @param zones le zone dette a parole, senza doppioni: «le gambe, ginocchio destro»
     * @param rows  una riga per esercizio, nell'ordine della scheda
     */
    public record ChangesBrief(List<String> zones, List<Row> rows, String zonesText) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public ChangesBrief {
            zones = zones == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(zones));
            rows = rows == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(rows));
        }

        /** Con le zone unite da virgole: le prove che non passano da {@link GymPain#inWords}. */
        public ChangesBrief(List<String> zones, List<Row> rows) {
            this(zones, rows, zones == null ? "" : String.join(", ", zones));
        }

        /**
         * Una riga come quelle della carta di una proposta in chat: l'esercizio, la zona che carica, a destra l'alternativa e «sostituisci»
         * o la parola ({@code wordKey}, una chiave dei messaggi).
         */
        public record Row(UUID exerciseLogId, String name, String zone, String before, String after, String wordKey) {
        }

        /**
         * Le righe, dagli esercizi della seduta nell'ordine della scheda: uno con una proposta delle gambe pesanti o un avviso
         * del dolore ancora da decidere. Con un'alternativa più leggera quella e «sostituisci»; senza, la parola - «evita» per le
         * gambe pesanti, «alleggerisci» per il dolore; già tolto o sostituito, com'è adesso.
         *
         * @return vuoto quando non c'è niente da consigliare
         */
        public static Optional<ChangesBrief> of(List<app.myono.dto.WorkoutExerciseLogView> exercises, HeavyLegsBrief legs,
                Map<UUID, GymPain.Advice> advice, String legsWord, java.util.function.Function<List<String>, String> inWords) {
            Map<UUID, Row> rows = new java.util.LinkedHashMap<>();
            java.util.LinkedHashSet<String> zones = new java.util.LinkedHashSet<>();
            for (app.myono.dto.WorkoutExerciseLogView exercise : exercises) {
                HeavyLegsBrief.Row heavy = legs == null ? null : legs.rowOf(exercise.id());
                GymPain.Advice pain = advice == null ? null : advice.get(exercise.id());
                if (heavy == null && pain == null) {
                    // Una proposta del dolore già decisa resta nell'elenco con il suo stato, finché non si dice «Ho capito»
                    // (20/11): «abbassato» o «lasciato com'è». Senza zona: l'avviso non c'è più per dirla.
                    if (exercise.painEased() != null) {
                        rows.put(exercise.id(), new Row(exercise.id(), exercise.exerciseName(), "", null, null,
                                exercise.painEased() ? "session.changes.word.eased" : "session.changes.word.kept"));
                    }
                    continue;
                }
                List<String> here = new java.util.ArrayList<>();
                if (heavy != null) {
                    here.add(legsWord);
                }
                if (pain != null) {
                    here.addAll(pain.zones());
                }
                zones.addAll(here);
                String name = exercise.exerciseName();
                String before = null;
                String after = null;
                String word = null;
                if (heavy != null && heavy.kept()) {
                    word = "session.changes.word.kept";
                } else if (heavy != null && heavy.leftOut()) {
                    word = "session.changes.word.leftOut";
                } else if (heavy != null && heavy.replaced()) {
                    before = heavy.replacedFrom();
                    after = heavy.name();
                    word = "session.changes.word.replaced";
                } else if (heavy == null && pain.leavesOut()) {
                    // Un dolore forte (01/12): la proposta è toglierlo, e l'elenco dice «evita».
                    word = "session.changes.word.avoid";
                } else {
                    String lighter = heavy != null && heavy.lighter() != null ? heavy.lighter()
                            : pain != null ? pain.lighter() : null;
                    if (lighter != null) {
                        // Il nome dell'esercizio è già a sinistra: a destra solo quello che prende il suo posto.
                        after = lighter;
                        word = "session.changes.word.swap";
                    } else {
                        // Un dolore medio (01/12): la proposta è sostituirlo, anche senza un'alternativa nella scheda.
                        word = heavy != null ? "session.changes.word.avoid"
                                : pain.swapFirst() ? "session.changes.word.swap" : "session.changes.word.lighten";
                    }
                }
                rows.put(exercise.id(), new Row(exercise.id(), name, inWords.apply(here), before, after, word));
            }
            return rows.isEmpty() ? Optional.empty()
                    : Optional.of(new ChangesBrief(List.copyOf(zones), List.copyOf(rows.values()), inWords.apply(List.copyOf(zones))));
        }


    }

    /** Il segno «Lascia com'è» su un esercizio di una seduta (20/11): una riga per atleta ed esercizio, come i «Ho capito» (V240). */
    private static String keptSubject(UUID exerciseLogId) {
        return "kept:" + exerciseLogId;
    }

    /** Gli esercizi di questa seduta che l'atleta ha lasciato com'erano, come soggetti ({@link #keptSubject}). */
    private java.util.Set<String> keptIn(UUID userId, WorkoutSession session) {
        if (changesSeen == null) {
            return java.util.Set.of();
        }
        return changesSeen.takenAmong(userId, CoachNudges.Kind.CHANGES_SEEN.name(),
                session.getExercises().stream().map(e -> keptSubject(e.getId())).toList());
    }

    /** I «Ho capito» dati: una riga per atleta e seduta (V240). */
    private app.myono.repository.CoachNudgeRepository changesSeen;


    private static String changesSubject(UUID sessionId) {
        return "session:" + sessionId;
    }

    /**
     * L'elenco da mostrare in cima alla scheda, o vuoto: nessuna seduta finita, niente da cambiare, o «Ho capito» già detto per
     * questa seduta. Le righe dei dolori sono quelle con un avviso ancora da decidere; quelle delle gambe pesanti restano con il
     * loro stato (tolto, al posto di…). Le proposte per esercizio e i comandi restano nella carta di ogni esercizio.
     */
    @Transactional(readOnly = true)
    public Optional<ChangesBrief> changesBrief(UUID userId, WorkoutSessionView workout, HeavyLegsBrief legs,
            Map<UUID, GymPain.Advice> advice, java.util.Locale locale) {
        if (workout == null || workout.isFinished() || workout.usesBlocks()) {
            return Optional.empty();
        }
        if (changesSeen != null && changesSeen.taken(userId, CoachNudges.Kind.CHANGES_SEEN.name(),
                changesSubject(workout.id()))) {
            return Optional.empty();
        }
        return ChangesBrief.of(workout.exercises(), legs, advice, gymPain.legsWord(locale), items -> gymPain.inWords(items, locale));
    }

    /**
     * La proposta dello scarico in cima alla seduta (01/12, Luca: «Scarico deve essere una proposta»): una seduta aperta di una
     * scheda, che oggi nel piano è di scarico, non ancora alleggerita e su cui l'atleta non ha ancora deciso.
     */
    @Transactional(readOnly = true)
    public boolean deloadOffer(UUID userId, WorkoutSessionView workout) {
        if (workout == null || workout.isFinished() || workout.usesBlocks() || workout.lighter()) {
            return false;
        }
        return sessions.findByIdAndUserId(workout.id(), userId)
                .filter(session -> session.getPlanId() != null
                        && sessions.lighterToday(userId, session.getPlanId(), clock.today(userId)))
                .isPresent()
                && (changesSeen == null || !changesSeen.taken(userId, CoachNudges.Kind.CHANGES_SEEN.name(),
                        deloadSubject(workout.id())));
    }

    /**
     * «Abbassa» o «Lascia così» sotto la proposta dello scarico (01/12). Con «Abbassa» ogni serie da fare con il carico previsto
     * scende come scendeva all'avvio fino ad allora ({@link LoadProgression#lighter}), e la seduta diventa di scarico: non
     * riscrive i carichi della scheda e non decide il consiglio di salire. Con «Lascia così» niente cambia, e la proposta non
     * torna. Solo una seduta aperta dell'atleta, e solo se oggi è davvero di scarico: un modulo vecchio non alleggerisce niente.
     */
    @Transactional
    public void decideDeload(UUID userId, UUID sessionId, boolean lower) {
        WorkoutSession session = sessions.findByIdAndUserId(sessionId, userId).orElse(null);
        if (session == null || session.isFinished() || session.isLighter() || session.getPlanId() == null
                || !sessions.lighterToday(userId, session.getPlanId(), clock.today(userId))) {
            return;
        }
        if (lower) {
            plans.findByIdAndUserId(session.getPlanId(), userId).ifPresent(plan -> {
                Map<UUID, Lighter> lighter = lighterLoads(userId, plan);
                session.getExercises().stream()
                        .filter(exercise -> exercise.getPlanExerciseId() != null && !exercise.isConcluded()
                                && lighter.containsKey(exercise.getPlanExerciseId()))
                        .forEach(exercise -> exercise.lightenForTheDeload(lighter.get(exercise.getPlanExerciseId())::of));
                session.startLighter();
            });
        }
        if (changesSeen != null) {
            changesSeen.claim(userId, CoachNudges.Kind.CHANGES_SEEN.name(), deloadSubject(sessionId));
        }
    }

    /** Il segno della decisione sullo scarico di una seduta: nella stessa tabella dei «Ho capito», senza migrazione. */
    private static String deloadSubject(UUID sessionId) {
        return "deload:" + sessionId;
    }

    /** «Ho capito» sull'elenco di questa seduta: la chiude, e non torna. La seduta dev'essere dell'atleta. */
    @Transactional
    public void seeChanges(UUID userId, UUID sessionId) {
        if (changesSeen != null && sessions.findByIdAndUserId(sessionId, userId).isPresent()) {
            changesSeen.claim(userId, CoachNudges.Kind.CHANGES_SEEN.name(), changesSubject(sessionId));
        }
    }

    // ---------- «Sostituisci per oggi con un altro esercizio» ----------

    /**
     * Le alternative per oggi di un esercizio della seduta aperta: fino a quattro dello stesso movimento
     * ({@link GymCandidates#similarTo}), senza modello. Luca, 08/10: <i>«sostituisci per oggi con un altro esercizio»</i>,
     * una macchina o un esercizio con carichi e profili di resistenza diversi ma lo stesso bersaglio muscolare.
     *
     * <p>Si parte dall'esercizio <b>della scheda</b>, anche quando oggi ne porta già un altro ({@link #originalCatalogId}):
     * le alternative restano quelle e se ne può scegliere un'altra; quella che c'è già in questo momento non si propone. Senza alternative per una riga senza
     * collegamento (un esercizio scritto a mano non ha un movimento noto: il foglio lo dice), e niente del tutto per una
     * seduta finita o non dell'atleta: la proprietà sta nella query, come ovunque.
     */
    @Transactional(readOnly = true)
    public Optional<TodaySwap> todaySwapsFor(UUID userId, UUID sessionId, UUID exerciseLogId) {
        return openExercise(userId, sessionId, exerciseLogId)
                .map(exercise -> new TodaySwap(exercise.getExerciseName(), exercise.getReplacedFrom(),
                        exercise.getSets().size(),
                        exercise.getSets().stream().map(WorkoutSetLog::getReps).filter(java.util.Objects::nonNull)
                                .findFirst().orElse(null),
                        exercise.getSets().stream().map(WorkoutSetLog::getRestSeconds)
                                .filter(java.util.Objects::nonNull).findFirst().orElse(null),
                        originalCatalogId(userId, exercise) == null ? List.of()
                                : candidates.similarTo(originalCatalogId(userId, exercise)).stream()
                                        .filter(option -> !option.name("it").equalsIgnoreCase(exercise.getExerciseName())
                                                && !option.name("en").equalsIgnoreCase(exercise.getExerciseName()))
                                        .toList(),
                        originalCatalogId(userId, exercise)));
    }

    /**
     * Mette per oggi un'alternativa al posto dell'esercizio, o rimette quello della scheda.
     *
     * <p>Solo questa seduta: la scheda non cambia, e i carichi li scrive l'atleta (quelli di prima erano di un'altra
     * macchina - {@link WorkoutExerciseLog#replaceWith}). L'id non lo crede nessuno: deve essere fra le alternative, o dal 25/11
     * uno qualunque contato allo stesso modo ({@link GymCandidates#countedAlike}), o non si scrive niente. Con {@code catalogId} nullo si torna all'esercizio di
     * prima. I numeri di oggi ({@code figures}) valgono per questa seduta e basta: la riga sostituita non entra nei trend,
     * nelle prossime sedute né nella scheda.
     *
     * @param language «it» o «en», la lingua della pagina: il nome si scrive in quella
     * @return false quando non c'era niente da cambiare
     */
    @Transactional
    public boolean swapToday(UUID userId, UUID sessionId, UUID exerciseLogId, String catalogId, String language,
            TodayFigures figures) {
        WorkoutExerciseLog exercise = openExercise(userId, sessionId, exerciseLogId).orElse(null);
        if (exercise == null || (figures != null && figures.unreadable())) {
            return false;
        }
        if (catalogId == null) {
            boolean was = exercise.getReplacedFrom() != null;
            undoSwap(userId, exercise);
            return was;
        }
        String original = originalCatalogId(userId, exercise);
        if (original == null) {
            return false;
        }
        // Uno dei simili, o dal 25/11 uno qualunque contato allo stesso modo («O cerca fra tutti»).
        app.myono.dto.CatalogExercise chosen = candidates.countedAlike(original).stream()
                .filter(option -> option.id().equals(catalogId))
                .findFirst().orElse(null);
        if (chosen == null) {
            return false;
        }
        putInPlace(exercise, chosen.name(language), chosen.id());
        shape(exercise, figures);
        return true;
    }

    /**
     * Mette per oggi un esercizio scritto dall'atleta, che nel catalogo può non esserci (Luca, 08/10: <i>«qualsiasi momento
     * devo poter inserire esercizi che non hai in archivio, inserendo il nome con box di testo»</i>).
     *
     * <p>Come ogni nome scritto qui: se il catalogo lo riconosce (un nome, un sinonimo, o l'id scelto dal menu a tendina)
     * si salva con il nome standard nella lingua dell'atleta; altrimenti resta com'è scritto, un esercizio a sé
     * ({@link CatalogLink}). Il resto è come per un'alternativa del catalogo: serie, ripetizioni e recuperi restano, i
     * carichi no, la riga non si riscrive sulla scheda, e «Rimetti» torna all'esercizio di prima. Un nome vuoto, o uguale a
     * quello che c'è già, non scrive niente.
     *
     * @param pickedId l'id scelto dal menu a tendina, o null: lo controlla {@link CatalogLink}
     * @param figures  serie, ripetizioni, carico e recupero di oggi ({@link TodayFigures}); illeggibili, non si scrive niente
     * @return false quando non c'era niente da cambiare
     */
    @Transactional
    public boolean swapTodayToName(UUID userId, UUID sessionId, UUID exerciseLogId, String name, String pickedId,
            TodayFigures figures) {
        WorkoutExerciseLog exercise = openExercise(userId, sessionId, exerciseLogId).orElse(null);
        if (exercise == null || name == null || name.isBlank() || (figures != null && figures.unreadable())) {
            return false;
        }
        String written = TrainingPlanService.exerciseName(name);
        CatalogLink.Link link = links.of(written, pickedId);
        String standard = links.standardName(written, link, userId);
        if (standard.equalsIgnoreCase(exercise.getExerciseName())) {
            return false;
        }
        putInPlace(exercise, standard, link.catalogId());
        shape(exercise, figures);
        return true;
    }

    // ---------- La sostituzione dell'ultima volta (19/10) ----------

    /**
     * Quante serie di sostituzioni passate si leggono al più, per tutta la seduta: le prime sono le più recenti, e una voce ne
     * propone poche. Un tetto, non una finestra: una scheda fatta per anni con le stesse sostituzioni non si legge intera.
     */
    static final int PAST_SWAP_WINDOW = 400;

    /**
     * Le domande sopra gli esercizi della seduta aperta (Luca, 19/10: «se sostituisco un esercizio, la volta successiva [...]
     * deve ricordarmi che lo avevo sostituito, e con quale esercizio [...] se più di uno mostrarli tutti»), per id della riga.
     *
     * <p>Una riga della scheda, non tolta, non ancora sostituita, senza serie spuntate e senza una risposta, chiede se rifarla
     * con uno degli esercizi che con questa scheda ne hanno preso il posto, dal più recente; quello che la voce è già oggi non
     * si propone (dopo «per sempre» l'esercizio di ieri è la voce). Una riga ripresa così ({@code TAKEN}) chiede se metterla
     * nella scheda. Una lettura sola per la seduta, e niente per una seduta finita o di un'altra persona.
     */
    @Transactional(readOnly = true)
    public Map<UUID, app.myono.dto.PastSwapOffer> pastSwaps(UUID userId, UUID sessionId) {
        WorkoutSession session = sessions.findByIdAndUserId(sessionId, userId).filter(open -> !open.isFinished())
                .orElse(null);
        if (session == null || session.getPlanId() == null) {
            return Map.of();
        }
        Map<UUID, app.myono.dto.PastSwapOffer> offers = new java.util.LinkedHashMap<>();
        Map<UUID, WorkoutExerciseLog> asking = new java.util.LinkedHashMap<>();
        for (WorkoutExerciseLog exercise : session.getExercises()) {
            if (exercise.getPlanExerciseId() == null || exercise.isLeftOut()) {
                continue;
            }
            if (exercise.getPastSwapAnswer() == WorkoutExerciseLog.PastSwapAnswer.TAKEN
                    && exercise.getReplacedFrom() != null) {
                offers.put(exercise.getId(), new app.myono.dto.PastSwapOffer(exercise.getReplacedFrom(), List.of(),
                        exercise.getExerciseName()));
            } else if (exercise.getPastSwapAnswer() == null && exercise.getReplacedFrom() == null
                    && exercise.getSets().stream().noneMatch(WorkoutSetLog::isCompleted)) {
                asking.put(exercise.getPlanExerciseId(), exercise);
            }
        }
        if (!asking.isEmpty()) {
            Map<UUID, List<app.myono.dto.PastSwapOffer.Option>> past =
                    pastSwapOptions(userId, session.getPlanId(), asking.keySet());
            asking.forEach((planExerciseId, exercise) -> {
                String today = app.myono.dto.ExerciseKey.ofLine(exercise.getCatalogId(), exercise.getExerciseName(), null).value();
                List<app.myono.dto.PastSwapOffer.Option> mine = past.getOrDefault(planExerciseId, List.of()).stream()
                        .filter(option -> !option.key().equals(today)).toList();
                if (!mine.isEmpty()) {
                    offers.put(exercise.getId(), new app.myono.dto.PastSwapOffer(exercise.getExerciseName(), mine, null));
                }
            });
        }
        return offers;
    }

    /**
     * Gli esercizi fatti al posto di queste voci in sedute finite della scheda, per voce: uno per esercizio, com'era l'ultima
     * volta, il più recente prima. Le serie sono le spuntate di quella volta, o tutte se nessuna lo era.
     */
    private Map<UUID, List<app.myono.dto.PastSwapOffer.Option>> pastSwapOptions(UUID userId, UUID planId,
            java.util.Collection<UUID> planExerciseIds) {
        Map<UUID, List<app.myono.dto.PastSwapSet>> byRow = new java.util.LinkedHashMap<>();
        for (app.myono.dto.PastSwapSet set : sessions.pastSwapsOfPlan(userId, planId, planExerciseIds,
                PageRequest.of(0, PAST_SWAP_WINDOW))) {
            byRow.computeIfAbsent(set.exerciseLogId(), row -> new ArrayList<>()).add(set);
        }
        java.time.ZoneId zone = clock.zoneOf(userId);
        Map<UUID, Map<String, app.myono.dto.PastSwapOffer.Option>> found = new java.util.LinkedHashMap<>();
        for (List<app.myono.dto.PastSwapSet> row : byRow.values()) {
            app.myono.dto.PastSwapSet first = row.get(0);
            String key = app.myono.dto.ExerciseKey.ofLine(first.catalogId(), first.exerciseName(), null).value();
            Map<String, app.myono.dto.PastSwapOffer.Option> mine =
                    found.computeIfAbsent(first.planExerciseId(), voice -> new java.util.LinkedHashMap<>());
            if (mine.containsKey(key)) {
                continue;
            }
            List<app.myono.dto.PastSwapSet> done = row.stream().filter(app.myono.dto.PastSwapSet::completed).toList();
            mine.put(key, new app.myono.dto.PastSwapOffer.Option(key, first.exerciseName(), first.catalogId(),
                    first.startedAt().atZone(zone).toLocalDate(), (done.isEmpty() ? row : done).stream()
                            .map(set -> new WorkoutExerciseLog.SetFigures(set.reps(), set.weightKg(), set.restSeconds()))
                            .toList()));
        }
        Map<UUID, List<app.myono.dto.PastSwapOffer.Option>> options = new java.util.LinkedHashMap<>();
        found.forEach((voice, byKey) -> options.put(voice, List.copyOf(byKey.values())));
        return options;
    }

    /**
     * «Sì, con …»: l'esercizio di allora prende il posto di quello della scheda, con le serie e i chili di allora, e la
     * domanda passa a «per sempre nella scheda?». La chiave la controlla il server fra le sue proposte, su una riga che
     * stava ancora chiedendo: altrimenti non si scrive niente.
     */
    @Transactional
    public boolean takePastSwap(UUID userId, UUID sessionId, UUID exerciseLogId, String key) {
        WorkoutExerciseLog exercise = openExercise(userId, sessionId, exerciseLogId).orElse(null);
        if (exercise == null || key == null || exercise.getPastSwapAnswer() != null
                || exercise.getReplacedFrom() != null || exercise.getPlanExerciseId() == null) {
            return false;
        }
        app.myono.dto.PastSwapOffer.Option chosen = pastSwapOptions(userId, exercise.getSession().getPlanId(),
                List.of(exercise.getPlanExerciseId())).getOrDefault(exercise.getPlanExerciseId(), List.of()).stream()
                .filter(option -> option.key().equals(key)).findFirst().orElse(null);
        if (chosen == null) {
            return false;
        }
        putInPlace(exercise, chosen.name(), chosen.catalogId());
        exercise.shapeSetsLike(ids::newId, chosen.sets());
        exercise.answerPastSwap(WorkoutExerciseLog.PastSwapAnswer.TAKEN);
        return true;
    }

    /** «No, faccio …»: la scheda com'è, e la domanda non torna in questa seduta. */
    @Transactional
    public void declinePastSwap(UUID userId, UUID sessionId, UUID exerciseLogId) {
        openExercise(userId, sessionId, exerciseLogId)
                .filter(exercise -> exercise.getPastSwapAnswer() == null && exercise.getReplacedFrom() == null)
                .ifPresent(exercise -> exercise.answerPastSwap(WorkoutExerciseLog.PastSwapAnswer.NO));
    }

    /** «Solo oggi»: la sostituzione resta per questa seduta, la scheda non cambia. */
    @Transactional
    public void keepPastSwapToday(UUID userId, UUID sessionId, UUID exerciseLogId) {
        openExercise(userId, sessionId, exerciseLogId)
                .filter(exercise -> exercise.getPastSwapAnswer() == WorkoutExerciseLog.PastSwapAnswer.TAKEN)
                .ifPresent(exercise -> exercise.answerPastSwap(WorkoutExerciseLog.PastSwapAnswer.TODAY));
    }

    /**
     * Quello che «per sempre nella scheda» deve scrivere sulla scheda, per una riga ripresa e ancora in attesa: la voce, e
     * l'esercizio di oggi con il suo id del catalogo. La scheda la cambia {@code TrainingPlanService#replaceForGood}, poi
     * {@link #keptInThePlan} chiude la domanda.
     */
    @Transactional(readOnly = true)
    public Optional<ForGood> pastSwapForGood(UUID userId, UUID sessionId, UUID exerciseLogId) {
        return openExercise(userId, sessionId, exerciseLogId)
                .filter(exercise -> exercise.getPastSwapAnswer() == WorkoutExerciseLog.PastSwapAnswer.TAKEN
                        && exercise.getReplacedFrom() != null && exercise.getPlanExerciseId() != null)
                .map(exercise -> new ForGood(exercise.getSession().getPlanId(), exercise.getPlanExerciseId(),
                        exercise.getExerciseName(), exercise.getCatalogId()));
    }

    /** La voce della scheda e l'esercizio che la prende, per sempre. */
    public record ForGood(UUID planId, UUID planExerciseId, String name, String catalogId) {
    }

    /**
     * La scheda ha preso l'esercizio: la riga non è più una sostituzione e conta per la voce ({@link
     * WorkoutExerciseLog#becomesThePlanEntry}), e la domanda è chiusa.
     *
     * <p>Da due strade (14/11): «per sempre nella scheda» sopra la carta, su una riga ripresa ({@link #pastSwapForGood} l'ha
     * già controllato), e «Aggiorna» alla fine ({@link #keepChangesInThePlan}), su ogni riga sostituita - anche conclusa,
     * perché a «Termina» le carte sono quasi sempre tutte spuntate. Su una seduta aperta, e su una riga che è davvero una
     * sostituzione di una voce: un'altra riga non ha niente da diventare.
     */
    @Transactional
    public void keptInThePlan(UUID userId, UUID sessionId, UUID exerciseLogId) {
        sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished())
                .flatMap(session -> session.exercise(exerciseLogId))
                .filter(exercise -> exercise.getReplacedFrom() != null && exercise.getPlanExerciseId() != null)
                .ifPresent(exercise -> {
                    exercise.becomesThePlanEntry();
                    exercise.answerPastSwap(WorkoutExerciseLog.PastSwapAnswer.FOREVER);
                });
    }

    /**
     * Quello che il foglio «Sostituisci per oggi» mostra.
     *
     * @param exerciseName il nome com'è oggi sulla riga
     * @param replacedFrom l'esercizio della scheda quando oggi ne porta già un altro, altrimenti null
     * @param options      le alternative, la più adatta prima
     * @param catalogId    l'esercizio della scheda nel catalogo: da lui il foglio cerca fra tutti (25/11), o null
     */
    public record TodaySwap(String exerciseName, String replacedFrom, int sets, String reps, Short restSeconds,
            List<app.myono.dto.CatalogExercise> options, String catalogId) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public TodaySwap {
            options = options == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(options));
        }

        /** Senza l'esercizio della scheda nel catalogo: il foglio ha solo i simili. */
        public TodaySwap(String exerciseName, String replacedFrom, int sets, String reps, Short restSeconds,
                List<app.myono.dto.CatalogExercise> options) {
            this(exerciseName, replacedFrom, sets, reps, restSeconds, options, null);
        }
    }

    /**
     * I numeri di oggi per l'esercizio messo al posto di un altro, come arrivano dal modulo: serie, ripetizioni, carico,
     * recupero. Il browser li manda come testo e il server li legge con le regole di sempre ({@link SetFields}); un campo
     * vuoto non cambia quello che c'era (il carico no: lo svuota). {@link #NONE} lascia le serie com'erano.
     */
    public record TodayFigures(String sets, String reps, String kg, String rest) {

        public static final TodayFigures NONE = new TodayFigures(null, null, null, null);

        /** Qualcosa è scritto e il server non lo prende: un carico fuori misura, un recupero che non sono secondi, serie non da 1 a 20. */
        boolean unreadable() {
            return SetFields.unreadableWeight(kg) || SetFields.unreadableRest(rest)
                    || (sets != null && !sets.isBlank() && count() == null);
        }

        /** Quante serie, da 1 al tetto, o null se vuoto o illeggibile. */
        Integer count() {
            if (sets == null || sets.isBlank() || !sets.strip().matches("[0-9]{1," + TextLimits.SET_COUNT + "}")) {
                return null;
            }
            int parsed = Integer.parseInt(sets.strip());
            return parsed >= 1 && parsed <= MAX_SETS_PER_EXERCISE ? parsed : null;
        }

        String repsText() {
            if (reps == null || reps.isBlank()) {
                return null;
            }
            String trimmed = reps.strip();
            return trimmed.length() <= TextLimits.SET_REPS ? trimmed : trimmed.substring(0, TextLimits.SET_REPS);
        }
    }

    private void shape(WorkoutExerciseLog exercise, TodayFigures figures) {
        if (figures != null && figures != TodayFigures.NONE) {
            exercise.shapeSets(ids::newId, figures.count(), figures.repsText(), SetFields.weightKg(figures.kg()),
                    SetFields.restSeconds(figures.rest()));
        }
    }

    /**
     * The athlete keeps the coach's heavier load for one exercise. The badge stays; the prompt goes.
     * Only on an open workout, like every other write of the tracker.
     */
    @Transactional
    public void confirmRaise(UUID userId, UUID sessionId, UUID exerciseId) {
        withOpenExercise(userId, sessionId, exerciseId, WorkoutExerciseLog::confirmRaise);
    }

    /**
     * The athlete keeps the previous load: every set of the exercise drops back by the step and the
     * badge is cleared, because no increase happened.
     *
     * <p>Only on an open workout: from a page left open on a closed one it brought down the loads of
     * sets that «Termina» had already written back into the schedule.
     */
    @Transactional
    public void declineRaise(UUID userId, UUID sessionId, UUID exerciseId) {
        withOpenExercise(userId, sessionId, exerciseId, WorkoutExerciseLog::declineRaise);
    }

    /**
     * Gli avvisi del dolore sopra gli esercizi di un allenamento aperto, per id della riga (lotto 2, 06/10; dal 02/11 anche
     * la stanchezza dei giorni prima e gli infortuni scritti per nome, {@link GymPain#forWorkout}). Vuoto per uno finito:
     * lo storico non consiglia niente, e il segno «Alleggerito» lo porta la riga.
     */
    public Map<UUID, GymPain.Advice> painAdvice(UUID userId, WorkoutSessionView workout, java.util.Locale locale) {
        // Il test di forza non si adatta (02/12, DA-FARE §118 B): è il metro di paragone, e un test cambiato non si confronta.
        return workout.isFinished() || isTheTest(userId, workout.id()) ? Map.of()
                : gymPain.forWorkout(userId, workout.exercises(), Instant.now(), locale,
                        without -> lastLoads(userId, without, workout.startedAt()));
    }

    /**
     * Il carico dell'ultima volta di un esercizio senza chili nella scheda, per «Abbassa» (06/11): lo stesso dell'avviso, e
     * nessuna lettura quando la scheda i chili li ha.
     */
    private BigDecimal lastLoadOf(UUID userId, WorkoutExerciseLog exercise) {
        if (exercise.getSets().stream().anyMatch(set -> set.getPlannedWeightKg() != null)) {
            return null;
        }
        app.myono.dto.ExerciseKey key = exercise.key();
        Instant before = exercise.getSession() == null ? null : exercise.getSession().getStartedAt();
        return latest(exerciseHistory.points(userId, List.of(key), TREND_ROWS), key, before);
    }

    /** Il carico più alto della seduta più recente di questo esercizio prima di {@code before}, o null. */
    private static BigDecimal latest(List<app.myono.dto.ExerciseLoadPoint> points, app.myono.dto.ExerciseKey key,
            Instant before) {
        return points.stream().filter(point -> point.key().equals(key) && point.kg() != null
                        && (before == null || point.when().isBefore(before)))
                .max(java.util.Comparator.comparing(app.myono.dto.ExerciseLoadPoint::when))
                .map(app.myono.dto.ExerciseLoadPoint::kg).orElse(null);
    }

    /**
     * Il carico più alto dell'ultima volta di questi esercizi, prima di questo allenamento (06/11): l'avviso del dolore di
     * un esercizio senza chili nella scheda lo usa per dire i chili («invece dei 60 dell'ultima volta»). Le sedute
     * alleggerite per un dolore non contano, come negli andamenti ({@code ExerciseHistory.points}).
     */
    private Map<UUID, BigDecimal> lastLoads(UUID userId, List<app.myono.dto.WorkoutExerciseLogView> exercises,
            Instant before) {
        List<app.myono.dto.ExerciseLoadPoint> points = exerciseHistory.points(userId, exercises.stream()
                .map(app.myono.dto.WorkoutExerciseLogView::key).toList(), TREND_ROWS);
        Map<UUID, BigDecimal> last = new java.util.HashMap<>();
        for (app.myono.dto.WorkoutExerciseLogView exercise : exercises) {
            BigDecimal kg = latest(points, exercise.key(),
                    before);
            if (kg != null) {
                last.put(exercise.id(), kg);
            }
        }
        return last;
    }

    /**
     * I dolori aperti che questa scheda carica, e con quali esercizi (lotto 2, 06/10): la riga della pagina della scheda.
     * Vuoto quando nessun dolore c'entra. Quella della home nel giorno di palestra non c'è più dal 09/12.
     */
    public Optional<GymPain.PlanUnderPain> painOfPlan(UUID userId, UUID planId, java.util.Locale locale) {
        return gymPain.forPlan(userId, planId, locale);
    }

    /**
     * La scelta davanti all'avviso del dolore (lotto 2, 06/10): «Abbassa» alleggerisce le serie non spuntate, «Decido io» lo
     * ricorda, e dal 01/12 «Toglilo per oggi» lo toglie (la proposta di un dolore forte). Solo su un allenamento aperto, e il carico di «Abbassa» si ricalcola qui
     * dalle cause aperte ({@link GymPain#keepsNow}: il dolore, l'infortunio, i DOMS, la stanchezza dei giorni prima): dal
     * modulo arriva solo l'azione. Una causa passata nel frattempo non alleggerisce niente.
     */
    @Transactional
    public void painChoice(UUID userId, UUID sessionId, UUID exerciseId, GymPain.Choice choice) {
        if (choice == null) {
            return;
        }
        withOpenExercise(userId, sessionId, exerciseId, exercise -> {
            switch (choice) {
                case EASE -> gymPain.keepsNow(userId, exercise.getCatalogId(), exercise.getPlanExerciseId(),
                        Instant.now()).ifPresent(keeps -> exercise.easeForPain(keeps,
                                lastLoadOf(userId, exercise), gymPain.isBodyweight(exercise.getCatalogId())));
                case KEEP -> exercise.keepForPain();
                // Un dolore forte (01/12): tolto per oggi, come «Toglilo» delle gambe pesanti; si rimette dalla riga.
                case LEAVE_OUT -> {
                    undoSwap(userId, exercise);
                    exercise.leaveOut();
                }
                case PUT_BACK -> exercise.putBack();
            }
        });
    }

    /**
     * Gli esercizi aggiunti in palestra con «Memorizza per prossime sedute» spuntata entrano nella
     * scheda, con le serie fatte come serie della scheda.
     *
     * <p>Era una domanda alla fine dell'allenamento - «Li tieni nella scheda?», con una spunta per
     * esercizio - e dal 29/09 e' la spunta sotto l'esercizio: <i>«memorizza la serie o l'esercizio
     * (come con gli incrementi di carico) e inserisce nella scheda da quel momento in poi»</i>. Quindi
     * alla chiusura, come i carichi, e non subito: un esercizio lasciato a meta' si puo' ancora
     * togliere.
     *
     * <p>Solo le serie fatte, come per le serie in piu' di un esercizio della scheda: una riga
     * aggiunta e lasciata vuota non diventa una serie della scheda. Un esercizio senza nessuna serie
     * fatta non entra. Collegato alla voce nuova, cosi' la scrittura dei carichi della prossima
     * seduta la trova.
     *
     * @return how many exercises were added to the schedule
     */
    private int keepAddedExercises(TrainingPlan plan, WorkoutSession session) {
        int added = 0;
        for (WorkoutExerciseLog exercise : session.getExercises()) {
            if (exercise.getPlanExerciseId() != null || !exercise.isAddedDuringSession()
                    || exercise.getReplacedFrom() != null || !exercise.isKeptInPlan()
                    || exercise.getSets().stream().noneMatch(WorkoutSetLog::isCompleted)) {
                continue;
            }
            var planExercise = plan.addExercise(ids.newId(), exercise.getExerciseName(), null);
            // Il collegamento della seduta, ricontrollato con la regola di sempre: la scelta dalla lista resta una
            // scelta, un nome che e' un sinonimo resta collegato.
            CatalogLink.Link link = links.of(planExercise.getName(), exercise.getCatalogId());
            planExercise.linkToCatalog(link.catalogId(), link.by());
            planExercise.muscle(exercise.getMuscle());
            planExercise.singleLimb(exercise.isSingleLimb());
            planExercise.variant(exercise.getVariant());
            exercise.getSets().stream().filter(WorkoutSetLog::isCompleted).forEach(set ->
                    planExercise.addSet(ids.newId(), set.getReps(), set.getWeightKg(), set.getRestSeconds()));
            exercise.linkToPlanExercise(planExercise.getId());
            added++;
        }
        return added;
    }

    /**
     * Salva la nota dell'atleta su un esercizio. Non fa niente su una seduta finita.
     *
     * <p>Il limite è la colonna: cinquecento caratteri, tagliati qui e non lasciati arrivare al
     * database, dove sforare vorrebbe dire una transazione che esplode invece di una nota accorciata.
     */
    @Transactional
    public void updateExerciseNote(UUID userId, UUID sessionId, UUID exerciseLogId, String note) {
        updateExerciseNote(userId, sessionId, exerciseLogId, note, null);
    }

    /**
     * The note, and «Memorizza appunto» when the form showed it (10/12, Davide: «spunta "memorizza appunto" che lo mantiene
     * memorizzato per prossime volte che si fa la scheda»). Ticked, the note is written on the exercise of the schedule at
     * once, and again at every change; unticked, the schedule forgets it. Only for an exercise that comes from the
     * schedule: one added at the gym has nowhere to keep it.
     *
     * @param keep the box, or null when the form did not show it
     */
    @Transactional
    public void updateExerciseNote(UUID userId, UUID sessionId, UUID exerciseLogId, String note, Boolean keep) {
        withOpenExercise(userId, sessionId, exerciseLogId, exercise -> {
            exercise.updateNote(clean(note, TextLimits.EXERCISE_NOTE));
            if (keep != null) {
                exercise.noteKept(keep);
            }
            if (keep == null && !exercise.isNoteKept()) {
                return;
            }
            UUID planId = exercise.getSession().getPlanId();
            if (planId == null || exercise.getPlanExerciseId() == null) {
                return;
            }
            plans.findByIdAndUserId(planId, userId)
                    .flatMap(plan -> plan.exercise(exercise.getPlanExerciseId()))
                    .ifPresent(line -> line.keepNote(exercise.isNoteKept() ? exercise.getNote() : null));
        });
    }

    private void withOpenExercise(UUID userId, UUID sessionId, UUID exerciseLogId,
            Consumer<WorkoutExerciseLog> action) {
        openExercise(userId, sessionId, exerciseLogId).ifPresent(action);
    }

    /**
     * Un esercizio su cui si può scrivere: della seduta dell'atleta finché è aperta, e non concluso (21/10, «tutti i valori
     * dell'esercizio chiuso diventano non modificabili»). Ogni scrittura su un esercizio passa da qui.
     */
    private Optional<WorkoutExerciseLog> openExercise(UUID userId, UUID sessionId, UUID exerciseLogId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished())
                .flatMap(session -> session.exercise(exerciseLogId))
                .filter(exercise -> !exercise.isConcluded());
    }

    private static String clean(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }

    private static WorkoutSessionSummary toSummary(WorkoutSession session) {
        return new WorkoutSessionSummary(session.getId(), session.getPlanName(),
                session.getStartedAt(), session.getFinishedAt(),
                session.completedSets(), session.totalSets(), session.deviatedExerciseCount(),
                session.getNotes() != null && !session.getNotes().isBlank());
    }

    private static WorkoutSessionView toView(WorkoutSession session) {
        List<WorkoutBlockLogView> blocks = session.usesBlocks()
                ? session.getBlocks().stream().map(block -> toView(block, session.getSport())).toList()
                : List.of();
        WorkoutSessionView.LiveTotals live = session.isRecordedLive()
                ? new WorkoutSessionView.LiveTotals(session.getDistanceM(), session.getMovingS(), session.getPauses(),
                        session.isDistanceTyped())
                : null;
        return new WorkoutSessionView(session.getId(), session.getPlanName(),
                session.getStartedAt(), session.getFinishedAt(), session.getNotes(), session.getAiSummary(),
                session.getExercises().stream().map(WorkoutSessionService::toView).toList(), session.getStatedMinutes(),
                session.getSport(), blocks, live, session.isLighter(),
                session.getPlanId() == null && !session.usesBlocks() && !session.isRecordedLive());
    }

    /** Un blocco come il tracker lo disegna; lo legge anche {@link WatchLaps}, che ci appoggia i giri. */
    static WorkoutBlockLogView toView(WorkoutBlockLog block, SportType sport) {
        return new WorkoutBlockLogView(block.getId(), block.getPosition(), block.getKind(), block.getDistanceM(),
                block.getDurationS(), block.getTarget(), block.getRecoveryS(), block.getStation(), block.getNote(),
                block.isAddedDuringSession(), sport,
                block.getReps().stream().map(rep -> new WorkoutBlockRepView(rep.getId(), rep.getPosition(),
                        rep.getTimeS(), rep.getDistanceM(), rep.getRecoveryS(), rep.isCompleted(),
                        rep.isAddedDuringSession(), rep.getFromLap() == null ? null : rep.getFromLap().intValue(),
                        rep.getPlan(), rep.getRounds()))
                        .toList(), block.getRecoveryMode(), block.getRecoveryM(), block.getCatalogId(), block.getTitle(),
                block.getHow());
    }

    private static WorkoutExerciseLogView toView(WorkoutExerciseLog exercise) {
        return new WorkoutExerciseLogView(exercise.getId(), exercise.getExerciseName(),
                exercise.getNote(), exercise.isAddedDuringSession(),
                exercise.getCoachRaiseStepKg(), exercise.isRaisePending(),
                exercise.getSets().stream()
                        .map(set -> toView(set, exercise.getReplacedFrom() != null)).toList(),
                exercise.isLeftOut(), exercise.getReplacedFrom(),
                exercise.offersToKeep(), exercise.isKeptInPlan(), exercise.getCatalogId(),
                exercise.getPlanExerciseId(), exercise.getPainEased(), exercise.isConcluded(), exercise.isSingleLimb(),
                exercise.isNoteKept(), exercise.getVariant());
    }

    /**
     * Una serie per il tracker.
     *
     * @param replaced l'esercizio è stato sostituito per oggi: il peso previsto era dell'esercizio
     *                 della scheda, e sopra al campo dell'alternativa si leggeva «100» di squat - con
     *                 la mano di «modificato rispetto al piano» accesa per un piano che non è suo.
     *                 Ripetizioni e recuperi restano, sono il ritmo della seduta.
     */
    private static WorkoutSetLogView toView(WorkoutSetLog set, boolean replaced) {
        return new WorkoutSetLogView(set.getId(),
                set.getPlannedReps(), replaced ? null : set.getPlannedWeightKg(), set.getPlannedRestSeconds(),
                set.getReps(), set.getWeightKg(), set.getRestSeconds(), set.isCompleted(), set.isAddedDuringSession(),
                set.getPlannedRestUpToSeconds(), set.isLeftDone(), set.isRightDone());
    }
}
