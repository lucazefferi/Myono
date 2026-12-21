package app.myono.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.GoalsForm;
import app.myono.dto.GymBrief;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.TextLimits;
import app.myono.model.GymPlace;
import app.myono.dto.NutritionDay;
import app.myono.dto.OpenSessions;
import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.dto.WrittenDiet;
import app.myono.model.BodyArea;
import app.myono.repository.PainReportRepository;
import app.myono.repository.PlannedSessionEaseRepository.ForPain;
import app.myono.model.AthleteInjury;
import app.myono.model.AthleteGoal;
import app.myono.model.ChatConversation;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.repository.ChatRepository;
import app.myono.repository.UserGoalRepository.SelectedGoal;

/**
 * Read and write capabilities used only by the explicit AI tool catalogue.
 *
 * <p>Reads are bounded. Writes are two-phase: a server-generated immutable payload is stored on
 * the current conversation, then a later turn may apply exactly that payload after a strict,
 * server-verified confirmation. No method accepts an athlete id or conversation id from the model.
 */
@Service
public class CoachOperations {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(CoachOperations.class);

    /**
     * Cosa dice il modello quando la settimana non ha posto (02/11): le scelte dell'atleta che la chiudono, e non le regole
     * con cui Myono la calcola. Era «Say which rule stops it», e la riga delle regole che gli arriva ha anche quelle di
     * Myono: le logiche del coach restano dentro (Luca, 02/11; {@link SecureCoachPrompt#HOW_MYONO_DECIDES}).
     */
    static final String NO_ROOM = "Say that their week has no room for it with the choices they made in «Organizza»"
            + " (the days they keep free, running and gym apart, the same activity two days running), naming only those"
            + " the rules line holds, and ask which they would rather change. Never explain how the week is computed."
            + " Do not propose a single move that breaks it.";

    /** Server-only tool context key. It is never a model parameter. */
    public static final String CONVERSATION_ID_KEY = "conversationId";

    private static final String GOALS_UPDATE = "GOALS_UPDATE";
    private static final String GYM_PLAN_CREATE = "GYM_PLAN_CREATE";
    /** One concrete change to a single planned session of THE CURRENT WEEK: cancel, move or add. */
    static final String WEEK_SESSION_EDIT = "WEEK_SESSION_EDIT";
    /** Una data che l'atleta ha nominato parlando: una gara, un test, un rientro, un intervento. */
    private static final String EVENT_CREATE = "EVENT_CREATE";
    /** Quello che resta della settimana, riorganizzato tutto insieme (vedi {@link WeekRearranger}). */
    static final String WEEK_REARRANGE = "WEEK_REARRANGE";

    /**
     * «Quanto fa male adesso, da 0 a 10?»: la domanda del server dopo un dolore detto alla chat (05/10). Non è una
     * proposta da confermare: le risposte sono i numeri, e il numero lo scrive {@link #ratePain}.
     */
    static final String PAIN_RATE = "PAIN_RATE";
    /**
     * Un dolore forte e le sedute dei primi tre giorni: toglierle o ridurle, e niente senza un tocco dell'atleta
     * (Luca, 05/10: <i>«consiglia di toglierle ma non le toglie senza il consenso, o consiglia di ridurle»</i>). Due
     * strade, quindi tre bottoni e non due: {@link #choosePain}.
     */
    static final String PAIN_CHOICE = "PAIN_CHOICE";
    /**
     * Com'è adesso un dolore o un infortunio aperto (16/11, Luca: <i>«Infortuni deve chiedere con colori di aggiornare se è
     * migliorato peggiorato o passato»</i>): tre bottoni colorati e nessuna parola al modello. «Passato» lo chiude, gli altri
     * due chiedono il numero con la scala ({@link #PAIN_RATE}), che rifà la proposta: {@link #answerPainCheck}.
     */
    static final String PAIN_CHECK = "PAIN_CHECK";

    /** Un infortunio nuovo, e quello da segnare guarito quando ne ha già dieci aperti. */
    private static final String INJURY_CREATE = "INJURY_CREATE";
    /**
     * Chiudere una nota dell'atleta che non vale piu'. Fino al 03/10 il coach chiedeva a 56 giorni se un
     * dolore era passato e, al «no, e' passato», poteva solo mandare l'atleta alla pagina delle note: le
     * colonne di V52 non le scriveva nessuno, e la domanda tornava la settimana dopo (lotto B6).
     */
    private static final String NOTE_CLOSE = "NOTE_CLOSE";
    private static final String LOAD_CHANGE = "LOAD_CHANGE";

    // Il coach fa quello che l'atleta fa nell'app (04/11, DA-FARE §54). Luca, 31/10: «Il coach deve poter agire
    // autonomamente per eseguire qualsiasi operazione che è disponibile anche per l'utente nell'app»; la risposta che l'ha
    // fatto chiedere era «Non posso segnare come guarita la voce del ginocchio da qui; chiudila nella sezione Infortuni».
    // Ogni proposta chiama al sì il servizio che chiama la pagina, e niente si cancella.

    /** Un infortunio aperto che l'atleta dice guarito: la spunta di «Segna guarito» in Storico → Infortuni. */
    private static final String INJURY_HEAL = "INJURY_HEAL";
    /** Un dolore che l'atleta dice passato: la X di «Dolori e infortuni», che rimette le sedute ({@link #forgetPain}). */
    private static final String PAIN_GONE = "PAIN_GONE";
    /** Una nota riscritta, con quello che resta vero: «Modifica la nota» della pagina delle note. */
    static final String NOTE_REWRITE = "NOTE_REWRITE";
    /** Il risultato di una gara corsa, o la sua correzione: il foglio del risultato. */
    private static final String RACE_RESULT = "RACE_RESULT";
    /** La pesata di oggi: «Pesati» della pagina del peso. */
    private static final String WEIGH_IN = "WEIGH_IN";

    /**
     * Il sì a una proposta che al momento di scrivere chiama il fornitore (la nota riscritta paga il suo embedding): sotto
     * il lucchetto si chiude la proposta e si ricontrolla, e la scrittura la fa {@link #writeAfterTheYes} dopo il commit.
     * Una chiamata esterna non tiene una transazione (DECISIONI 2026-08-25).
     */
    static final String AFTER_THE_YES = "confirmed_write_after_commit";

    /** Quante lettere delle parole dell'atleta il riepilogo cita al più: una frase, non il messaggio intero. */
    static final int THEIR_WORDS = 200;
    /** Di quanto al più il coach propone di cambiare un carico in una volta: oltre è un'altra scheda, non un passo (31/10). */
    static final int MOST_LOAD_CHANGE_PERCENT = 15;

    /**
     * Un allenamento letto dallo screen di un orologio (10/10): nuovo, o sopra a quello scritto a mano che torna con i suoi
     * numeri. Sì e No, con i numeri letti nel riepilogo ({@link WorkoutFromPhoto}).
     */
    static final String WORKOUT_PHOTO = "WORKOUT_PHOTO";
    /**
     * Lo stesso con un dubbio: uno scritto a mano quel giorno che non torna, o più d'uno. Luca: <i>«se ha un dubbio deve
     * chiedere se associarlo a un allenamento già presente o crearne uno nuovo»</i>. Due strade e il «No», come un dolore
     * forte: {@link #chooseWorkout}.
     */
    static final String WORKOUT_PHOTO_CHOICE = "WORKOUT_PHOTO_CHOICE";

    /** Per quanto si può tornare indietro da una riorganizzazione: la settimana dopo è un'altra. */
    private static final java.time.Duration UNDO_LIFETIME = java.time.Duration.ofDays(7);

    private static final Set<String> AFFIRMATIVE = Set.of(
            "si", "sì", "confermo", "procedi", "approvo", "ok", "okay", "va bene",
            "fallo", "certo", "yes", "sure", "yes please", "do it", "sounds good",
            "si procedi", "sì procedi", "confermo le modifiche", "confirm");
    private static final Set<String> NEGATIVE = Set.of(
            "no", "annulla", "non procedere", "lascia stare", "rifiuto",
            "cancel", "do not proceed", "don't proceed", "no thanks");

    private static final BigDecimal MAX_WEEKLY_KM = new BigDecimal("2000");
    private static final int MAX_WEEKLY_SESSIONS = app.myono.dto.DisciplineChoice.MAX_WEEKLY_SESSIONS;

    private final ChatRepository conversations;
    private final CoachPendingActions pending;
    private final UserService users;
    private final ObjectProvider<NutritionService> nutrition;
    private final DietPlanStore diets;
    private final PlannedSessionService planned;
    private final TrainingPlanService trainingPlans;
    private final ObjectProvider<GymBuilder> gymBuilders;
    private final ObjectMapper json;
    private final AthleteLanguage language;
    private final MessageSource messages;
    private final AthleteClock clock;
    private final AthleteEventService events;
    /** What checks a date the model proposes before the athlete says yes to it. */
    private final CoachTopicPolicy topicPolicy;
    private final HistoryAndRecordsService history;
    private final MemoryService memory;
    private final WeekRearrangementService rearrangements;
    /**
     * Il calcolo di «Riorganizza», che la chat usa dal 30/10 (F1): un provider, perché sotto gli strumenti del coach non
     * si dipende da chi sta sopra (il cerchio fra bean di {@code a3a3f44}).
     */
    private final ObjectProvider<AdaptedWeekService> adaptedWeeks;
    /** Le schede in calendario come le legge il coach (31/10): cosa carica ognuna, e il contenuto per id. */
    private final ObjectProvider<ScheduledSessions> scheduled;
    private final PainReportRepository pains;
    private final WorkoutFromPhoto photos;
    /** La pesata di oggi, come la scrive la pagina del peso (04/11). */
    private final WeightLogService weights;
    /** Il risultato di una gara, come lo scrive il suo foglio (04/11). */
    private final AthleteResultService results;
    /** Il secondo giro dei gesti dell'app (04/11): le proposte di date, sedute, piani e schede, e il loro sì. */
    private final ObjectProvider<CoachGestures> gestures;

    /**
     * AI-backed collaborators are lazy providers to avoid configuration cycles: the tool catalogue
     * constructs the tool-enabled ChatClient, while meal estimation and the gym writer use the
     * no-tools client. They are resolved only after startup, when the corresponding tool is called.
     */
    public CoachOperations(ChatRepository conversations, CoachPendingActions pending,
            UserService users, ObjectProvider<NutritionService> nutrition, DietPlanStore diets,
            PlannedSessionService planned, TrainingPlanService trainingPlans,
            ObjectProvider<GymBuilder> gymBuilders, ObjectMapper json,
            AthleteLanguage language, MessageSource messages, AthleteClock clock,
            AthleteEventService events, WeekRearrangementService rearrangements,
            CoachTopicPolicy topicPolicy, HistoryAndRecordsService history, MemoryService memory,
            PainReportRepository pains, WorkoutFromPhoto photos, ObjectProvider<AdaptedWeekService> adaptedWeeks,
            ObjectProvider<ScheduledSessions> scheduled, WeightLogService weights, AthleteResultService results,
            ObjectProvider<CoachGestures> gestures) {
        this.weights = weights;
        this.results = results;
        this.gestures = gestures;
        this.scheduled = scheduled;
        this.adaptedWeeks = adaptedWeeks;
        this.pains = pains;
        this.photos = photos;
        this.topicPolicy = topicPolicy;
        this.history = history;
        this.memory = memory;
        this.conversations = conversations;
        this.pending = pending;
        this.users = users;
        this.nutrition = nutrition;
        this.diets = diets;
        this.planned = planned;
        this.trainingPlans = trainingPlans;
        this.gymBuilders = gymBuilders;
        this.json = json;
        this.language = language;
        this.messages = messages;
        this.clock = clock;
        this.events = events;
        this.rearrangements = rearrangements;
    }

    /** Today, the previous seven days, and the current written diet, only when requested. */
    public Map<String, Object> getNutritionContext(ToolContext context) {
        UUID userId = userIdFrom(context);
        NutritionService nutritionReader = nutrition.getObject();
        NutritionDay today = nutritionReader.today(userId);
        WrittenDiet diet = diets.current(userId);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("today", Map.of(
                "day", today.day(),
                "meals", today.entries(),
                "totals", Map.of(
                        "kcal", today.totalKcal(),
                        "carbsG", today.totalCarbsG(),
                        "proteinG", today.totalProteinG(),
                        "fatG", today.totalFatG()),
                "targets", today.targets()));
        result.put("previousSevenDays", nutritionReader.recentDays(userId));
        result.put("currentDietPlan", diet == null ? "none" : diet);
        return result;
    }

    /**
     * Le sedute ancora aperte, divise per settimana, e quelle mancate di recente.
     *
     * <p><b>Due chiavi e non una,</b> e il motivo e' un difetto riferito sulla home:
     * {@code weekAhead()} arriva fino alla domenica della settimana <em>prossima</em> - di
     * proposito - e chiamare tutto quanto "upcoming" lascia al modello il compito di stabilire di
     * quale settimana sia ogni data. Sotto l'anello lo ha stabilito male e ha detto all'atleta che
     * le sedute di lunedi' prossimo erano <i>"da coprire entro oggi per completare la settimana"</i>.
     *
     * <p>Qui non era ancora successo, ed e' lo stesso identico elenco. La divisione si fa in Java
     * perche' e' un conto - da che parte della domenica cade una data - e i conti non si chiedono
     * al modello; e il nome della chiave dice quale settimana e', cosi' la risposta non dipende dal
     * fatto che se ne accorga.
     */
    public Map<String, Object> getPlannedTraining(ToolContext context) {
        UUID userId = userIdFrom(context);
        OpenSessions open = planned.weekAhead(userId);
        // Cosa carica la scheda di ogni seduta (31/10): prima arrivavano solo il nome e l'id, e il contenuto stava nelle dieci
        // schede più recenti di getGymPlans. Il contenuto intero di una scheda lo dà getSchedule, per id.
        java.util.Set<UUID> planIds = java.util.stream.Stream.concat(open.thisWeek().stream(), open.nextWeek().stream())
                .map(app.myono.dto.PlannedSessionView::planId).filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        return Map.of(
                "openThisWeek", open.thisWeek(),
                "bookedNextWeekNotOwedYet", open.nextWeek(),
                "recentlyMissed", planned.missed(userId),
                "howTheyOrganiseTheirWeek", howTheyOrganiseTheirWeek(userId),
                "whatEachScheduleLoads", scheduled.getObject().loadsOf(userId, planIds),
                "toReadASchedule", "call getSchedule with its planId: exercises, sets, the notes written under each"
                        + " exercise, and the trend of each, for any schedule");
    }

    /** Una scheda qualunque dell'atleta, letta per intero (31/10): la proprietà è nella query di TrainingPlanService.find. */
    public Map<String, Object> getSchedule(String planId, ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID id;
        try {
            id = UUID.fromString(planId == null ? "" : planId.strip());
        } catch (IllegalArgumentException notAnId) {
            return Map.of("status", "rejected", "reason", "unknown_schedule");
        }
        return scheduled.getObject().schedule(userId, id, clock.zoneOf(userId))
                .<Map<String, Object>>map(found -> found)
                .orElse(Map.of("status", "rejected", "reason", "unknown_schedule"));
    }

    /**
     * Le regole con cui si riorganizza la loro settimana, dette come fatti e non da ricavare.
     *
     * <p>Chiesto così: <i>«dovrebbe sapere che io corro e faccio palestra in giorni diversi»</i>. Il
     * coach lo legge qui, detto o imparato, con il numero che lo giustifica - «in otto settimane mai
     * insieme» - così lo può dire all'atleta invece di indovinarlo. E il giorno che salta spesso
     * arriva con la proposta da fare: è la parte del lotto che impara dalle rinunce.
     */
    Map<String, Object> howTheyOrganiseTheirWeek(UUID userId) {
        UserService.WeekPreferences stated = users.getWeekPreferences(userId);
        WeekHabits.Learned learned = rearrangements.learned(userId);
        Map<String, Object> habits = new LinkedHashMap<>();
        if (stated.separateRunAndGym() != null) {
            habits.put("runAndGym", stated.separateRunAndGym()
                    ? "always on different days - they said so" : "the same day is fine - they said so");
        } else if (learned.apart() != null) {
            habits.put("runAndGym", learned.apart()
                    ? "on different days: in the last 8 weeks they ran on " + learned.runDays()
                            + " days and went to the gym on " + learned.gymDays()
                            + ", never on the same day"
                    : "often on the same day (" + learned.sharedDays() + " days in 8 weeks)");
        } else {
            habits.put("runAndGym", "not known: better on different days");
        }
        // L'altra scelta di «Organizza» (M4, 02/11): il riorganizzatore la teneva, il coach non la sapeva.
        habits.put("sameActivityOnConsecutiveDays", stated.neverAlikeBackToBack()
                ? "never - they said so in Organise" : "allowed - a week can hold seven");
        if (!learned.oftenSkipped().isEmpty()) {
            habits.put("oftenSkipped", learned.oftenSkipped().stream().sorted()
                    .map(day -> day.name().toLowerCase(Locale.ROOT)).toList());
            // I giorni senza allenamento sono i «no» dei piani e i tocchi di «Riorganizza» (13/11): li legge già DaysOff.
            habits.put("offerThem", "They missed at least 3 of the last 6 sessions on those days."
                    + " Offer, once, to mark them as rest days for this week in Rearrange the week"
                    + " (suggestSections HOURS) - and do not plan anything new on them.");
        }
        habits.put("toRearrange", "to move a session onto a day that already has one, or when they"
                + " cannot train on a day, use proposeWeekRearrangement: it rearranges the rest of"
                + " this week, or the whole of next week, by these rules");
        return habits;
    }

    /** At most ten recent cards; weights are athlete-authored values already stored in the app. */
    public Map<String, Object> getGymPlans(ToolContext context) {
        return Map.of("plans", trainingPlans.forCoach(userIdFrom(context)));
    }

    /**
     * Builds the complete future goals snapshot and stores it for confirmation, without writing it.
     *
     * @param goalIds null keeps the current set; otherwise it is the complete desired goal set
     * @param targetWeightKg null/KEEP keeps it, CLEAR removes it, otherwise a decimal kg value
     * @param disciplineChanges only rows to change; selected=false removes one
     */
    public Map<String, Object> proposeGoalChanges(List<String> goalIds, String targetWeightKg,
            List<DisciplineTarget> disciplineChanges, ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        if (goalIds == null && targetWeightKg == null && disciplineChanges == null) {
            return Map.of("status", "rejected", "reason", "no_change_requested");
        }

        GoalsForm current = users.getGoalsForm(userId);
        List<SelectedGoal> selected = desiredGoals(current.selectedWithDetails(), goalIds);
        if (selected == null) {
            return Map.of("status", "rejected", "reason", "unknown_goal");
        }
        BigDecimal target;
        try {
            target = desiredTarget(current.getTargetWeightKg(), targetWeightKg);
        } catch (IllegalArgumentException invalid) {
            return Map.of("status", "rejected", "reason", "invalid_target_weight");
        }
        List<AthleteDiscipline> disciplines =
                desiredDisciplines(current.selectedDisciplines(), disciplineChanges);
        if (disciplines == null) {
            return Map.of("status", "rejected", "reason", "invalid_discipline_target");
        }
        boolean weightGoal = selected.stream().map(SelectedGoal::goal)
                .anyMatch(AthleteGoal::needsTargetWeight);
        if (target != null && !weightGoal) {
            return Map.of("status", "rejected", "reason", "target_weight_requires_weight_goal");
        }

        GoalPayload payload = new GoalPayload(selected, target, disciplines);
        String refusal = users.validateGoals(userId, payload.toForm());
        if (refusal != null) {
            return Map.of("status", "rejected", "reason", refusal);
        }
        String summary = goalSummary(payload, localeFor(userId));
        return storePending(userId, conversationId, GOALS_UPDATE, payload, summary);
    }

    /**
     * Generates exact gym cards as an inert draft, then stores that draft for confirmation.
     *
     * <p>The provider call happens before the short pending-action transaction. No database
     * connection is held while waiting for the model.
     */
    public Map<String, Object> proposeGymPlans(int days, Integer minutes, String place, String request,
            ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Instant now = Instant.now();
        var already = pending.current(userId, conversationId, now);
        if (already.isPresent()) {
            return pendingResult(false, already.get());
        }

        // Quello che l'atleta ha chiesto in chat arriva al coach che progetta, con le sue parole (28/11): fino ad allora
        // passava solo il numero dei giorni, e «a casa», «più glutei», «45 minuti» si perdevano per strada.
        String words = request == null || request.isBlank() ? null
                : request.strip().substring(0, Math.min(request.strip().length(), TextLimits.GYM_PREFERENCES));
        GymBrief brief = GymBrief.fromChat(days, minutes, place == null ? null : GymPlace.fromId(place), words);
        GymDraft draft = gymBuilders.getObject().propose(userId, brief);
        if (draft.failed()) {
            return Map.of("status", "not_created", "reason", draft.errorKey());
        }
        GymDraftPayload payload = new GymDraftPayload(draft.cards());
        return storePending(userId, conversationId, GYM_PLAN_CREATE, payload,
                gymSummary(draft.cards(), localeFor(userId)));
    }

    /**
     * Proposes ONE concrete change to a single planned session of this week or next, for later
     * confirmation. Writes nothing itself.
     *
     * <p>This is the gap the athlete hit: the coach said "ho annullato la sessione di pesi" and
     * nothing changed, because there was a proposal path for goals and gym cards (and, until 09/10,
     * whole weeks) but none for "cancel today's run" or "move it to Thursday". It follows the same propose→confirm
     * contract as the others, so the actual write happens only in {@link #confirmPendingChange}
     * after the athlete's own affirmative message — never on the model's say-so alone.
     *
     * <p>Three fences, none of which depends on the model behaving: the operation is validated
     * against THIS athlete's sessions of this week and next here and again at apply time; the only
     * "cancel" is the reversible skip, never a delete; and the recurring weekly targets in
     * {@code user_disciplines} are not reachable from here at all. Asked for exactly that way:
     * "solo la settimana corrente non gli obiettivi settimanali ricorrenti" - the calendar, not the
     * targets. It said "current week" until 04/10, and on a Sunday evening that left nothing to
     * change ({@link TrainingWeek#lastDayTheCoachChanges}). A MOVE stays inside the session's own
     * Monday-to-Sunday week, so a week's count does not shift into the other one.
     *
     * <p>Dal 14/11 un passo che un test spostato nello stesso giro fa già non entra nella proposta: annullare la seduta di
     * cui il test prende il posto, o aggiungere quel giorno una seduta della sua disciplina, risponde
     * {@code already_in_the_proposal}; spostare quella seduta è rifiutato ({@link CoachGestures#testsMovedThisTurn}).
     *
     * @param action CANCEL (skip a session), MOVE (to another day of its week) or ADD (a new one)
     * @param sessionId the id from getPlannedTraining, for CANCEL and MOVE
     * @param isoDate YYYY-MM-DD from today to the Sunday of next week, for MOVE and ADD
     * @param sport one of SportType.plannable() (RUNNING, TRAIL, WALKING, STRENGTH, HIKING, SWIMMING, HYROX, OCR or CROSSFIT), for ADD
     * @param km distance for ADD of a distance sport, or null
     */
    public Map<String, Object> proposePlannedSessionChange(String action, String sessionId,
            String isoDate, String sport, String km, ToolContext context) {
        return proposePlannedSessionChange(action, sessionId, isoDate, sport, km, null, context);
    }

    /**
     * La stessa, per una modifica che l'atleta ha chiesto (08/12, Luca: «le azioni richieste dall'utente vengono
     * immediatamente eseguite con un bottone per annullarle»): con le sue parole trovate nel messaggio del turno, scritto e
     * non detto a voce ({@link #asked}), la proposta si fa alla fine del turno, con «Annulla» sotto. Senza, aspetta
     * «Confermo» come prima.
     *
     * @param askedWith le parole del messaggio di adesso con cui l'atleta la chiede, o null
     */
    public Map<String, Object> proposePlannedSessionChange(String action, String sessionId,
            String isoDate, String sport, String km, String askedWith, ToolContext context) {
        boolean asked = asked(askedWith, context);
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Locale locale = localeFor(userId);

        String op = action == null ? "" : action.strip().toUpperCase(Locale.ROOT);
        LocalDate today = clock.today(userId);
        LocalDate lastDay = TrainingWeek.lastDayTheCoachChanges(today);
        List<PlannedSessionView> changeable = planned.plannedBetween(userId,
                TrainingWeek.containing(today).monday(), lastDay);

        switch (op) {
            case "CANCEL" -> {
                UUID id = parseId(sessionId);
                PlannedSessionView target = id == null ? null : find(changeable, id);
                if (target == null) {
                    return Map.of("status", "rejected", "reason", "session_not_this_week_or_next");
                }
                // Una seduta di più di tre giorni fa è definitiva (Luca, 04/11), anche per il coach: è com'è andata.
                if (target.isFinal(today)) {
                    return Map.of("status", "rejected", "reason", "session_already_final");
                }
                // La seduta che un test spostato in questo stesso giro toglie già (14/11): annullarla è un secondo passo
                // sulla stessa seduta, che al «Sì» non c'è più - e con «tutti o nessuno» non si applicava nemmeno il test.
                if (testsMovedThisTurn(userId, conversationId).stream().anyMatch(test -> test.replaces().contains(id))) {
                    return alreadyInTheProposal(userId, conversationId, "the_test_takes_this_sessions_place");
                }
                var payload = new WeekSessionEditPayload("CANCEL", id, null, null, null);
                return storePending(userId, conversationId, WEEK_SESSION_EDIT, payload,
                        cancelSummary(target, locale), asked);
            }
            case "MOVE" -> {
                UUID id = parseId(sessionId);
                LocalDate day = parseDate(isoDate);
                PlannedSessionView target = id == null ? null : find(changeable, id);
                if (target == null) {
                    return Map.of("status", "rejected", "reason", "session_not_this_week_or_next");
                }
                // Una seduta di più di tre giorni fa è definitiva (Luca, 04/11), anche per il coach: è com'è andata.
                if (target.isFinal(today)) {
                    return Map.of("status", "rejected", "reason", "session_already_final");
                }
                if (day == null || day.isBefore(today) || day.isAfter(lastDay)) {
                    return Map.of("status", "rejected", "reason", "day_not_this_week_or_next");
                }
                if (!sameWeek(target.plannedOn(), day)) {
                    return Map.of("status", "rejected",
                            "reason", "day_in_another_week",
                            "instead", "a session moves only inside its own Monday-to-Sunday week. If they"
                                    + " cannot train on its day, call proposeWeekRearrangement with that"
                                    + " day among the days they cannot train");
                }
                // Una seduta di cui un test spostato in questo giro prende il posto non si sposta dopo (14/11): al «Sì» il
                // test l'ha già tolta, e la mossa fermerebbe tutto il pacchetto. Detto al modello, con la strada.
                if (testsMovedThisTurn(userId, conversationId).stream().anyMatch(test -> test.replaces().contains(id))) {
                    return Map.of("status", "rejected", "reason", "the_test_takes_this_sessions_place",
                            "instead", "the test move already in this proposal takes this session off the calendar. Say"
                                    + " so; if they want that session on another day, they can ask for it after they"
                                    + " confirm, with ADD");
                }
                // Il giorno ha gia' una seduta: una mossa sola la metterebbe sopra, ed e' il difetto
                // riportato - le ripetute sopra la palestra del giovedi'. Si rimanda allo strumento
                // che riorganizza la settimana intera, con questa seduta fissata su quel giorno.
                // TRANNE LA SEDUTA CHE QUESTO STESSO GIRO ANNULLA (09/11, Luca, in chat: «Sposta la palestra di oggi a
                // domani e annulla la corsa di domani»). La mossa era rifiutata per la corsa che l'atleta stava togliendo,
                // il modello passava al riorganizzatore, che non sa annullare e sul giorno del test della corsa toglieva
                // la palestra: «Forza di lunedì: la tolgo». Con l'annullamento nello stesso pacchetto, prima, il giorno è
                // libero quando la mossa si applica (le parti si applicano nell'ordine in cui sono nate).
                Set<UUID> cancelled = cancelledThisTurn(userId, conversationId);
                // E le sedute che un test spostato in questo giro toglie (revisione del 14/11): la soglia di lunedì, ancora da
                // fare, non occupa il giorno se il test della stessa proposta ne prende il posto. Senza, la mossa era
                // rifiutata con «annulla prima», e l'annullamento rispondeva «è già nella proposta»: nessuna strada.
                testsMovedThisTurn(userId, conversationId).forEach(moved -> cancelled.addAll(moved.replaces()));
                boolean taken = changeable.stream().anyMatch(other -> !other.id().equals(id)
                        && other.isOpen() && other.plannedOn().equals(day) && !cancelled.contains(other.id()));
                if (taken) {
                    return Map.of("status", "rejected",
                            "reason", "day_already_has_a_session",
                            "instead", "if they also asked to cancel the session on that day, propose its CANCEL first,"
                                    + " in this same turn, then this MOVE again. Otherwise call proposeWeekRearrangement"
                                    + " with pinnedSessionId=" + id + " and pinnedDate=" + day
                                    + ", plus the days they cannot train");
                }
                var payload = new WeekSessionEditPayload("MOVE", id, day.toString(), null, null);
                return storePending(userId, conversationId, WEEK_SESSION_EDIT, payload,
                        moveSummary(target, day, locale), asked);
            }
            case "ADD" -> {
                SportType type = plannableSport(sport);
                LocalDate day = parseDate(isoDate);
                if (type == null) {
                    return Map.of("status", "rejected", "reason", "sport_not_plannable");
                }
                if (day == null || day.isBefore(today) || day.isAfter(lastDay)) {
                    return Map.of("status", "rejected", "reason", "day_not_this_week_or_next");
                }
                // Una seduta della disciplina di un test nel giorno in cui questo giro lo sposta (14/11): quel giorno la
                // seduta è il test, e una in più starebbe nascosta dietro alla sua carta (DayPlan#withoutTests).
                if (testsMovedThisTurn(userId, conversationId).stream()
                        .anyMatch(test -> test.sport() == type && day.equals(test.to()))) {
                    return alreadyInTheProposal(userId, conversationId, "the_test_is_that_days_session");
                }
                BigDecimal distance = distanceFor(type, km);
                var payload = new WeekSessionEditPayload("ADD", null, day.toString(), type, distance);
                return storePending(userId, conversationId, WEEK_SESSION_EDIT, payload,
                        addSummary(type, day, distance, locale), asked);
            }
            default -> {
                return Map.of("status", "rejected", "reason", "unknown_action");
            }
        }
    }

    /**
     * Propone di segnare sul calendario una data che l'atleta ha nominato parlando. Non scrive
     * niente.
     *
     * <p><b>Perche' esiste.</b> Chiesto cosi': <i>"se l'utente scrive in chat o da qualsiasi altra
     * parte un evento particolare pianificato, il coach deve proporsi di aggiungerlo al calendario o
     * chiedergli se vuole aggiungerlo lui"</i>. Prima una frase come <i>"domenica ho la mezza di
     * Verona"</i> finiva in una nota e li' restava: giusta il giorno in cui era scritta, sbagliata
     * il giorno dopo. Il coach l'ha letta come ancora vera e ha parlato della <i>"gara in arrivo"</i>
     * il giorno DOPO la gara.
     *
     * <p>Stesso contratto proponi-conferma di tutto il resto: qui si prepara e si mostra il
     * riassunto, e la riga la scrive {@link #confirmPendingChange} dopo un si' dell'atleta. Una data
     * che l'atleta non ha confermato e' una data che il modello ha dedotto, e una gara dedotta
     * cambia la settimana di qualcuno.
     *
     * <p>Il passato non si propone. Una data gia' trascorsa raccontata a voce e' un ricordo, non un
     * appuntamento, e segnarla riempirebbe il calendario di cose da cui l'allenamento non dipende
     * piu'. Il limite in avanti e' lo stesso che vede la home.
     *
     * @param isoDate il giorno, YYYY-MM-DD, da oggi in poi
     * @param kind RACE, TEST, RETURN, SURGERY oppure OTHER
     * @param title come la chiama l'atleta, con le sue parole
     * @param note quello che ha aggiunto, se ha aggiunto qualcosa
     * @param sport lo sport di una gara, come l'ha detto l'atleta (M6, 01/11): obbligatorio per una gara, che senza valeva
     *              come una corsa; ignorato per gli altri tipi che non ne hanno uno
     */
    public Map<String, Object> proposeAthleteEvent(String isoDate, String kind, String title,
            String note, String sport, ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Locale locale = localeFor(userId);

        LocalDate day = isoDate == null ? null : parseDate(isoDate);
        LocalDate today = clock.today(userId);
        if (day == null || day.isBefore(today)) {
            return Map.of("status", "rejected", "reason", "day_not_in_the_future");
        }
        if (day.isAfter(today.plusDays(AthleteEventService.DAYS_AHEAD))) {
            return Map.of("status", "rejected", "reason", "day_too_far_ahead");
        }
        if (title == null || title.isBlank()) {
            return Map.of("status", "rejected", "reason", "title_required");
        }

        EventKind what = EventKind.from(kind);
        // Una gara dice il suo sport (M6, 01/11): senza, il coach chiede quale invece di indovinarlo. Il riassunto a cui
        // l'atleta dice sì lo mostra, quindi quello che si salva è quello che ha visto.
        SportType discipline = declarableSport(sport);
        if (what == EventKind.RACE && discipline == null) {
            return Map.of("status", "rejected", "reason", "sport_required",
                    "instruction", "Ask the athlete which sport the race is, then propose it again with that sport.");
        }
        if (what != EventKind.RACE && what != EventKind.TEST && what != EventKind.RETURN) {
            discipline = null;
        }
        String name = title.strip();
        String theirNote = note == null || note.isBlank() ? null : note.strip();
        // The model writes both, and the note goes onto the calendar and into every prompt as
        // "their note": «Sera prima pasta in bianco, al mattino un Oki» would have been saved with a
        // yes to a summary that showed the title alone (scan S-127). So what the check would not
        // show is not proposed, and the summary the athlete says yes to shows the note too.
        if (!topicPolicy.passes(theirNote == null ? name : name + "\n" + theirNote, "marked date")) {
            return Map.of("status", "rejected", "reason", "not_allowed");
        }
        var payload = new AthleteEventPayload(day.toString(), what, name, theirNote, discipline);
        return storePending(userId, conversationId, EVENT_CREATE, payload,
                eventSummary(what, day, name, theirNote, discipline, locale));
    }

    /**
     * Propone di segnare un infortunio fra quelli dell'atleta, da confermare con un sì.
     *
     * <p>Deciso il 25/09: il coach che sente di un dolore che dura propone l'infortunio, con la
     * conferma dell'atleta come ogni altra cosa che scrive. E al più dieci aperti (<i>«se la persona
     * ha già 10 deve chiedere quale cancellare tramite chat»</i>): senza {@code healInjuryId} e con
     * dieci aperti non si propone niente, lo strumento restituisce l'elenco e il coach chiede quale è
     * guarito. Con l'id di uno dei suoi aperti la proposta è una sola - quello guarito da oggi, questo
     * nuovo - e una conferma sola le applica tutte e due. Segnato guarito e non cancellato, deciso lo
     * stesso giorno: resta nello storico, e il coach lo ritrova.
     *
     * @param name come lo chiama l'atleta
     * @param isoStartedOn da quando, YYYY-MM-DD, oggi o prima
     * @param note quello che ha aggiunto, o null
     * @param healInjuryId uno dei suoi infortuni aperti da segnare guarito, o null
     */
    public Map<String, Object> proposeInjury(String name, String isoStartedOn, String note,
            String healInjuryId, ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Locale locale = localeFor(userId);

        LocalDate since = isoStartedOn == null ? null : parseDate(isoStartedOn);
        if (since == null) {
            return Map.of("status", "rejected", "reason", "start_day_required");
        }
        if (since.isAfter(clock.today(userId))) {
            return Map.of("status", "rejected", "reason", "day_in_the_future");
        }
        if (name == null || name.isBlank()) {
            return Map.of("status", "rejected", "reason", "name_required");
        }
        String what = name.strip();
        String theirNote = note == null || note.isBlank() ? null : note.strip();
        // Come per le date segnate: nome e nota li scrive il modello e vanno in ogni prompt, quindi
        // quello che il controllo non mostrerebbe non si propone (S-127).
        if (!topicPolicy.passes(theirNote == null ? what : what + "\n" + theirNote, "injury")) {
            return Map.of("status", "rejected", "reason", "not_allowed");
        }

        AthleteInjury toHeal = null;
        if (healInjuryId != null && !healInjuryId.isBlank()) {
            toHeal = history.openInjuries(userId).stream()
                    .filter(open -> open.getId().toString().equals(healInjuryId.strip()))
                    .findFirst().orElse(null);
            if (toHeal == null) {
                return Map.of("status", "rejected", "reason", "injury_not_open");
            }
        } else if (!history.hasRoomForAnOpenInjury(userId)) {
            return Map.of("status", "rejected", "reason", "too_many_open_injuries",
                    "most", HistoryAndRecordsService.MOST_OPEN_INJURIES,
                    "openInjuries", history.openInjuries(userId).stream()
                            .map(open -> Map.of("injuryId", open.getId().toString(),
                                    "name", open.getName(), "since", open.getStartedOn().toString()))
                            .toList(),
                    "whatToDo", "Tell the athlete they already have the most open injuries, list "
                            + "these by name, and ask which one has healed. Then propose again with "
                            + "its injuryId as healInjuryId. Never choose one yourself.");
        }

        var payload = new InjuryPayload(what, since.toString(), theirNote,
                toHeal == null ? null : toHeal.getId());
        String summary = message(locale, "chat.action.summary.injuryCreate", what, fullDay(since, locale));
        if (theirNote != null) {
            summary += " " + message(locale, "chat.action.summary.eventNote", theirNote);
        }
        if (toHeal != null) {
            summary = message(locale, "chat.action.summary.injuryHeal", toHeal.getName()) + " " + summary;
        }
        return storePending(userId, conversationId, INJURY_CREATE, payload, summary);
    }

    /** «Passato», scritto invece dello 0. */
    private static final Set<String> GONE = Set.of("passato", "passata", "è passato", "è passata",
            "e passato", "e passata", "gone", "it's gone", "it is gone");
    /** «6», «6/10», «6 / 10». */
    private static final java.util.regex.Pattern A_RATING = java.util.regex.Pattern.compile("(10|[0-9])(\\s*/\\s*10)?");
    private static final Set<String> DROP_WORDS = Set.of("toglile", "togli", "toglierle", "take them off",
            "drop them", "drop");
    private static final Set<String> REDUCE_WORDS = Set.of("riducile", "riduci", "ridurle", "shorten them",
            "reduce them", "reduce");

    /**
     * Un numero da 0 a 10 scritto come risposta alla domanda del dolore («6», «6/10», «passato»), o null. Conta
     * solo mentre la domanda è viva: un «6» in un altro momento è una domanda qualunque.
     */
    static Integer typedRating(String message) {
        String normalized = normalizeDecision(message);
        if (GONE.contains(normalized)) {
            return 0;
        }
        java.util.regex.Matcher number = A_RATING.matcher(normalized);
        return number.matches() ? Integer.parseInt(number.group(1)) : null;
    }

    private static final Set<String> ATTACH_WORDS = Set.of("aggiungili a quello", "aggiungili", "aggiungi", "associa",
            "associali", "add them to that one", "add them", "attach");
    private static final Set<String> NEW_WORDS = Set.of("è un altro allenamento", "e un altro allenamento",
            "un altro allenamento", "nuovo", "crealo nuovo", "it's another workout", "another workout", "new one", "new");

    /** «Aggiungili a quello» (true) o «È un altro allenamento» (false), scritti invece di toccati; null per il resto. */
    static Boolean typedWorkoutWay(String message) {
        String normalized = normalizeDecision(message);
        return ATTACH_WORDS.contains(normalized) ? Boolean.TRUE
                : NEW_WORDS.contains(normalized) ? Boolean.FALSE : null;
    }

    /** «Toglile» (true) o «Riducile» (false), scritti invece di toccati; null per tutto il resto. */
    static Boolean typedWay(String message) {
        String normalized = normalizeDecision(message);
        return DROP_WORDS.contains(normalized) ? Boolean.TRUE
                : REDUCE_WORDS.contains(normalized) ? Boolean.FALSE : null;
    }

    /** Classifies only a complete, unambiguous decision; everything else remains conversation. */
    PendingDecision pendingDecision(String currentMessage) {
        return decisionOf(currentMessage);
    }

    /** The same reading, without an instance: a spoken turn asks it before anything is resolved (21/12). */
    static PendingDecision decisionOf(String currentMessage) {
        String normalized = normalizeDecision(currentMessage);
        if (AFFIRMATIVE.contains(normalized)) {
            return PendingDecision.CONFIRM;
        }
        if (NEGATIVE.contains(normalized)) {
            return PendingDecision.CANCEL;
        }
        return PendingDecision.NONE;
    }

    /**
     * Applies the one pending action only when this turn is an unambiguous confirmation.
     *
     * <p>The model supplies no type, id or payload. A pessimistic lock and clearing inside the same
     * transaction make two simultaneous confirmations exactly-once.
     *
     * <p>Una nota riscritta (04/11) qui si ricontrolla e si chiude soltanto, e torna {@link #AFTER_THE_YES}: la scrive
     * {@link #writeAfterTheYes} dopo il commit, perché scriverla chiama il fornitore dell'embedding.
     */
    @Transactional
    public Map<String, Object> confirmPendingChange(ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        if (pendingDecision(currentMessageFrom(context)) != PendingDecision.CONFIRM) {
            return Map.of("status", "not_applied", "reason", "explicit_confirmation_required");
        }

        Instant now = Instant.now();
        ChatConversation conversation = conversations.lockByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Coach confirmation executed outside its athlete conversation"));
        if (!conversation.hasActivePendingAction(now, CoachPendingActions.LIFETIME)) {
            conversation.clearPendingAction();
            return Map.of("status", "not_applied", "reason", "no_live_proposal");
        }

        String summary = conversation.getPendingActionSummary();
        Map<String, Object> result;
        try {
            result = CoachPendingActions.TOGETHER.equals(conversation.getPendingActionType())
                    ? applyTogether(userId, conversation, conversation.getPendingActionPayload(), now)
                    : applyOne(conversation.getPendingActionType(), userId, conversation,
                            conversation.getPendingActionPayload(), now);
        } catch (JacksonException corrupt) {
            result = Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
        conversation.clearPendingAction();
        if (!"applied".equals(result.get("status")) && !AFTER_THE_YES.equals(result.get("status"))) {
            return result;
        }
        Map<String, Object> answer = new LinkedHashMap<>(result);
        answer.put("summary", summary);
        return answer;
    }

    /** Una proposta, applicata con il suo tipo: la strada di sempre, da sola o dentro a un pacchetto. */
    private Map<String, Object> applyOne(String type, UUID userId, ChatConversation conversation, String payload,
            Instant now) throws JacksonException {
        return switch (type) {
            case GOALS_UPDATE -> applyGoals(userId, payload);
            case GYM_PLAN_CREATE -> applyGymPlans(userId, payload);
            case WEEK_SESSION_EDIT ->
                applyWeekSessionEdit(userId, payload);
            case EVENT_CREATE ->
                applyAthleteEvent(userId, payload);
            case INJURY_CREATE -> applyInjury(userId, payload);
            case NOTE_CLOSE -> applyNoteClose(userId, payload);
            case LOAD_CHANGE -> applyLoadChange(userId, payload);
            case INJURY_HEAL -> applyInjuryHeal(userId, payload);
            case PAIN_GONE -> applyPainGone(userId, payload);
            case NOTE_REWRITE -> checkNoteRewrite(userId, payload);
            case RACE_RESULT -> applyRaceResult(userId, payload);
            case WEIGH_IN -> applyWeighIn(userId, payload);
            case WORKOUT_PHOTO -> applyWorkoutPhoto(userId,
                    json.readValue(payload, WorkoutPhotoPayload.class));
            case WEEK_REARRANGE ->
                applyRearrangement(userId, conversation, payload,
                        now);
            // Il secondo giro (04/11): date, sedute, piani, allenamenti scritti, esercizi di una scheda.
            case String gesture when CoachGestures.TYPES.contains(gesture) ->
                gestures.getObject().apply(gesture, userId, payload);
            default -> Map.of("status", "not_applied", "reason", "unknown_action");
        };
    }

    /**
     * Un pacchetto di proposte dette insieme (09/11, {@link CoachPendingActions#TOGETHER}): tutte, nell'ordine in cui sono
     * nate, o nessuna. Ognuna si ricontrolla come da sola; la prima che non si può applicare fa tornare indietro la
     * transazione intera - anche quello che le altre avevano già scritto - e la risposta la nomina. Luca: «Deve poter
     * eseguire doppie azioni assieme».
     */
    private Map<String, Object> applyTogether(UUID userId, ChatConversation conversation, String payload, Instant now)
            throws JacksonException {
        List<CoachPendingActions.Part> parts = CoachPendingActions.partsOf(payload);
        // L'«Annulla» di un pacchetto (08/12): gli inversi delle parti, applicati al contrario; uno che manca lo toglie.
        List<String> inverses = new ArrayList<>();
        for (CoachPendingActions.Part part : parts) {
            Map<String, Object> one = applyOne(part.type(), userId, conversation, part.payload(), now);
            if (one.get(CoachUndo.RESULT_KEY) instanceof String inverse) {
                inverses.add(inverse);
            }
            if (!"applied".equals(one.get("status"))) {
                if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
                    org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus()
                            .setRollbackOnly();
                }
                Map<String, Object> refused = new LinkedHashMap<>(one);
                refused.put("step", part.summary());
                return refused;
            }
        }
        Map<String, Object> result = applied("actions_together",
                inverses.size() == parts.size() ? CoachUndo.together(json, inverses) : null);
        result.put("count", parts.size());
        return result;
    }

    /**
     * La modifica che l'atleta ha chiesto, fatta alla fine del turno del coach senza chiedere «Confermo» (08/12, Luca: «le
     * azioni richieste dall'utente vengono immediatamente eseguite con un bottone per annullarle»): la proposta in attesa,
     * sotto il lucchetto, solo se è segnata come chiesta ({@link ChatConversation#isPendingActionAsked}) ed è di un tipo che si
     * fa subito ({@link CoachUndo#DONE_WHEN_ASKED}: un pacchetto no). Si ricontrolla come al «Confermo»; non applicata, resta una
     * proposta e chiede «Confermo».
     */
    @Transactional
    public Map<String, Object> applyAsked(UUID userId, UUID conversationId) {
        Instant now = Instant.now();
        ChatConversation conversation = conversations.lockByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Coach action executed outside its athlete conversation"));
        if (!conversation.hasActivePendingAction(now, CoachPendingActions.LIFETIME)
                || !conversation.isPendingActionAsked()
                || !CoachUndo.DONE_WHEN_ASKED.contains(conversation.getPendingActionType())) {
            return Map.of("status", "not_applied", "reason", "no_live_proposal");
        }
        Map<String, Object> result;
        try {
            result = applyOne(conversation.getPendingActionType(), userId, conversation,
                    conversation.getPendingActionPayload(), now);
        } catch (JacksonException corrupt) {
            return Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
        if ("applied".equals(result.get("status"))) {
            conversation.clearPendingAction();
        }
        return result;
    }

    /** Cancels only when the athlete's current message is an explicit refusal. */
    @Transactional
    public Map<String, Object> cancelPendingChange(ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        if (pendingDecision(currentMessageFrom(context)) != PendingDecision.CANCEL) {
            return Map.of("status", "not_cancelled", "reason", "explicit_cancellation_required");
        }
        ChatConversation conversation = conversations.lockByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Coach cancellation executed outside its athlete conversation"));
        boolean existed = conversation.getPendingActionType() != null;
        List<UUID> kept = cancelsIn(conversation);
        conversation.clearPendingAction();
        // «No» a una proposta di annullare: la seduta è tenuta, e un messaggio dopo non la ripropone se non cambia niente (27/11).
        if (!kept.isEmpty() && publisher != null) {
            publisher.publishEvent(new CancelRefused(userId, kept));
        }
        return Map.of("status", existed ? "cancelled" : "nothing_to_cancel");
    }

    /**
     * Un «No» alla proposta di annullare queste sedute (27/11): le tiene {@link SessionVerdicts#onCancelRefused}, con il numero
     * che le regole davano allora. Solo le parti {@code CANCEL} della proposta, sola o in un pacchetto.
     */
    public record CancelRefused(UUID userId, List<UUID> sessionIds) {

        public CancelRefused {
            sessionIds = sessionIds == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(sessionIds));
        }
    }

    /** Le sedute che la proposta aperta vuole annullare, o nessuna. Una proposta illeggibile non ne ha. */
    private List<UUID> cancelsIn(ChatConversation conversation) {
        List<UUID> ids = new ArrayList<>();
        if (conversation.getPendingActionType() == null) {
            return ids;
        }
        try {
            for (CoachPendingActions.Part part : CoachPendingActions.partsOf(CoachPendingActions.Pending.of(conversation))) {
                if (WEEK_SESSION_EDIT.equals(part.type())) {
                    WeekSessionEditPayload edit = json.readValue(part.payload(), WeekSessionEditPayload.class);
                    if ("CANCEL".equals(edit.op()) && edit.sessionId() != null) {
                        ids.add(edit.sessionId());
                    }
                }
            }
        } catch (JacksonException | IllegalArgumentException unreadable) {
            return List.of();
        }
        return ids;
    }

    /** Chi riceve «No» a un annullamento (27/11); null nelle prove che costruiscono la classe a mano. */
    private org.springframework.context.ApplicationEventPublisher publisher;

    @org.springframework.beans.factory.annotation.Autowired
    public void setEventPublisher(org.springframework.context.ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    private Map<String, Object> applyGoals(UUID userId, String document)
            throws JacksonException {
        GoalPayload payload = json.readValue(document, GoalPayload.class);
        String refusal = users.validateGoals(userId, payload.toForm());
        if (refusal != null) {
            return Map.of("status", "not_applied", "reason", refusal);
        }
        // Il coach non chiede né abbinamenti né livelli: quelli salvati restano (scan S-148).
        String writeRefusal = users.updateGoals(userId, payload.toForm(),
                app.myono.dto.AthleteDiscipline.Asked.NOTHING);
        return writeRefusal == null
                ? Map.of("status", "applied", "action", "goals_updated")
                : Map.of("status", "not_applied", "reason", writeRefusal);
    }

    private Map<String, Object> applyGymPlans(UUID userId, String document)
            throws JacksonException {
        GymDraftPayload payload = json.readValue(document, GymDraftPayload.class);
        GymBuilder.Created created = gymBuilders.getObject().createAll(userId, payload.days());
        return created.failed()
                ? Map.of("status", "not_applied", "reason", created.errorKey())
                : Map.of("status", "applied", "action", "gym_plans_created", "plans", created.cards(),
                        "exercises", payload.days().stream().mapToInt(card -> card.exercises().size()).sum());
    }

    /**
     * Le sedute che una proposta di questo stesso giro annulla (09/11): la proposta in attesa non ancora detta, da sola o in
     * un pacchetto, e solo le sue parti CANCEL. Una proposta di un giro prima non conta: l'atleta non l'ha confermata, e la
     * seduta che annullerebbe è ancora lì.
     */
    private Set<UUID> cancelledThisTurn(UUID userId, UUID conversationId) {
        Set<UUID> ids = new java.util.HashSet<>();
        for (CoachPendingActions.Part part : pending.unsaidParts(userId, conversationId)) {
            WeekSessionEditPayload edit = sessionEditOf(part, json);
            if (edit != null && "CANCEL".equals(edit.op()) && edit.sessionId() != null) {
                ids.add(edit.sessionId());
            }
        }
        return ids;
    }

    /**
     * La seduta che una parte di una proposta annulla, sposta o aggiunge, o null se la parte è un'altra cosa. Una parte che
     * non si legge non cambia niente: il giorno resta occupato, e nessun'altra proposta la considera.
     */
    static WeekSessionEditPayload sessionEditOf(CoachPendingActions.Part part, ObjectMapper json) {
        if (part == null || !WEEK_SESSION_EDIT.equals(part.type())) {
            return null;
        }
        try {
            return json.readValue(part.payload(), WeekSessionEditPayload.class);
        } catch (JacksonException unreadable) {
            return null;
        }
    }

    /** I test che una proposta di questo stesso giro sposta ({@link CoachGestures#testsMovedThisTurn}); nessuno senza i gesti. */
    private List<CoachGestures.TestMoved> testsMovedThisTurn(UUID userId, UUID conversationId) {
        CoachGestures available = gestures == null ? null : gestures.getIfAvailable();
        return available == null ? List.of() : available.testsMovedThisTurn(userId, conversationId);
    }

    /**
     * La risposta a una proposta che un'altra dello stesso giro fa già (14/11): non entra nel pacchetto, e il modello legge
     * il riepilogo che l'atleta vedrà. Non è un rifiuto - quello che il modello voleva succede - e non è una proposta in
     * più: Luca aveva davanti «spostare il test» (che toglie la seduta), «annullare la seduta» e «aggiungere una corsa», e
     * il «Sì» non applicava niente.
     */
    private Map<String, Object> alreadyInTheProposal(UUID userId, UUID conversationId, String why) {
        String summary = pending.current(userId, conversationId, Instant.now())
                .map(CoachPendingActions.Pending::summary).orElse("");
        return Map.of("status", "already_in_the_proposal", "reason", why, "summary", summary,
                "instruction", "Nothing to add: moving the test, already in this proposal, does this. The test is that"
                        + " day's session of its discipline. Do not propose it again or in another way.");
    }

    /**
     * «Applicata», con come tornare indietro quando si sa (08/12, {@link CoachUndo}): il messaggio «Fatto» lo porta, e sotto
     * c'è «Annulla». Senza un inverso la risposta è quella di sempre.
     */
    static Map<String, Object> applied(String action, String undo) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "applied");
        result.put("action", action);
        if (undo != null) {
            result.put(CoachUndo.RESULT_KEY, undo);
        }
        return result;
    }

    /**
     * Applies the one pending single-session edit, re-checking the window at the last moment.
     *
     * <p>The week can have rolled over between the proposal and the confirmation, and a session can
     * have been touched elsewhere. So CANCEL and MOVE are re-validated against the athlete's live
     * sessions of this week and next here, not trusted from the stored payload. CANCEL is the
     * reversible skip; MOVE reports the service's own refusal key if the day no longer fits; ADD
     * writes a fresh session through {@code adopt}, which takes values already parsed and bounded, and since 04/11
     * refuses past the open-sessions cap of the page.
     */
    private Map<String, Object> applyWeekSessionEdit(UUID userId, String document)
            throws JacksonException {
        WeekSessionEditPayload payload = json.readValue(document, WeekSessionEditPayload.class);
        LocalDate today = clock.today(userId);
        LocalDate lastDay = TrainingWeek.lastDayTheCoachChanges(today);
        List<PlannedSessionView> changeable = planned.plannedBetween(userId,
                TrainingWeek.containing(today).monday(), lastDay);

        switch (payload.op() == null ? "" : payload.op()) {
            case "CANCEL" -> {
                PlannedSessionView cancelled = payload.sessionId() == null ? null : find(changeable, payload.sessionId());
                if (cancelled == null) {
                    return Map.of("status", "not_applied", "reason", "session_no_longer_available");
                }
                PlannedSession.Before before = planned.before(userId, payload.sessionId()).orElse(null);
                String refused = planned.skip(userId, payload.sessionId());
                if (refused == null) {
                    // Annullata in chat: del test di quel giorno il coach non chiede più «come mai?» (10/11).
                    events.calledOffInChat(userId, cancelled.sport(), cancelled.plannedOn());
                }
                return refused == null ? applied("session_cancelled", before == null ? null
                        : CoachUndo.sessionBack(json, before, before.day(), PlannedStatus.SKIPPED))
                        : Map.of("status", "not_applied", "reason", refused);
            }
            case "MOVE" -> {
                PlannedSessionView target = payload.sessionId() == null ? null
                        : find(changeable, payload.sessionId());
                if (target == null) {
                    return Map.of("status", "not_applied", "reason", "session_no_longer_available");
                }
                LocalDate day = payload.day();
                if (day == null || day.isBefore(today) || day.isAfter(lastDay)) {
                    return Map.of("status", "not_applied", "reason", "day_not_this_week_or_next");
                }
                if (!sameWeek(target.plannedOn(), day)) {
                    return Map.of("status", "not_applied", "reason", "day_in_another_week");
                }
                PlannedSession.Before before = planned.before(userId, payload.sessionId()).orElse(null);
                String error = planned.moveTo(userId, payload.sessionId(), day);
                return error == null
                        ? applied("session_moved", before == null ? null
                                : CoachUndo.sessionBack(json, before, day, before.status()))
                        : Map.of("status", "not_applied", "reason", error);
            }
            case "ADD" -> {
                LocalDate day = payload.day();
                if (payload.sport() == null || day == null
                        || day.isBefore(today) || day.isAfter(lastDay)) {
                    return Map.of("status", "not_applied", "reason", "day_not_this_week_or_next");
                }
                // Il tetto delle sedute aperte della pagina vale anche per il coach (04/11).
                PlannedSessionService.Adoption added = planned.adoptNew(userId, payload.sport(), day, null, payload.km(),
                        null, null);
                return added.refused() == null
                        ? applied("session_added", CoachUndo.sessionAdded(json, added.id(), day))
                        : Map.of("status", "not_applied", "reason", added.refused());
            }
            default -> {
                return Map.of("status", "not_applied", "reason", "unknown_action");
            }
        }
    }

    // ---------- la settimana riorganizzata tutta insieme ----------

    /**
     * Propone quello che resta della settimana riorganizzato - o la settimana dopo, intera - per una
     * conferma sola.
     *
     * <p>Chiesto così: <i>«dovrebbe sapere che io corro e faccio palestra in giorni diversi e
     * riadattare tutta la settimana, non semplicemente spostare corsa allo stesso giorno di
     * palestra»</i>. Il modello passa solo cosa è successo - i giorni in cui l'atleta non può, la
     * seduta che vuole in un giorno preciso - e il calendario lo calcola {@link WeekRearranger}.
     * Niente viene scritto qui: come ogni proposta del coach, si scrive solo alla conferma.
     *
     * @param unavailableDates i giorni in cui non può, YYYY-MM-DD, di questa settimana o della prossima
     * @param pinnedSessionId  la seduta che ha chiesto di mettere in un giorno preciso, o null
     * @param pinnedDate       quel giorno, YYYY-MM-DD
     */
    public Map<String, Object> proposeWeekRearrangement(List<String> unavailableDates,
            String pinnedSessionId, String pinnedDate, ToolContext context) {
        return proposeWeekRearrangement(unavailableDates, pinnedSessionId, pinnedDate, null, context);
    }

    /**
     * Come sopra, con la risposta a «due attività uguali di fila, stavolta?» (05/11, Luca: «La domanda, sì, di fila deve
     * arrivare anche dal controllo del mattino della chat»): per chi ha scelto «Quando approvo io» in «Organizza», quando
     * tenerle separate farebbe saltare delle sedute la risposta è {@code asks_first} e il coach lo chiede; poi richiama con
     * {@code alikeInARow}, vero o falso. Come nell'anteprima di «Riorganizza», vale per questa proposta.
     *
     * @param alikeInARow la risposta dell'atleta, o null quando non gliel'ha ancora chiesto
     */
    public Map<String, Object> proposeWeekRearrangement(List<String> unavailableDates,
            String pinnedSessionId, String pinnedDate, Boolean alikeInARow, ToolContext context) {
        return proposeWeekRearrangement(unavailableDates, pinnedSessionId, pinnedDate, alikeInARow, null, context);
    }

    /**
     * Come sopra, con i giorni in cui l'atleta non vuole una disciplina (08/11: «domenica niente palestra», che «Riorganizza»
     * e «Sistema la settimana» leggono dalla stessa mattina, DECISIONI 2026-11-08 (2)): ognuno «YYYY-MM-DD:sport», lo sport
     * fra i nomi di {@link SportType}. Le sedute di quello sport lasciano quel giorno e nessuna ci arriva; le altre restano.
     *
     * @param disciplineOffDays i giorni senza una disciplina, o null
     */
    public Map<String, Object> proposeWeekRearrangement(List<String> unavailableDates,
            String pinnedSessionId, String pinnedDate, Boolean alikeInARow, List<String> disciplineOffDays,
            ToolContext context) {
        UUID userId = userIdFrom(context);
        // Riorganizzare parlando con il coach è da Pro in su (22/11, lotto 6; DECISIONI 2026-11-21 (7)): lo strumento rifiuta
        // con la frase di Java, che il coach ripete, e niente si calcola. «Riorganizza la settimana» a mano resta a tutti.
        if (!features.allows(userId, PlanFeatures.Feature.COACH_REARRANGES)) {
            return notInThePlan(userId, PlanFeatures.Feature.COACH_REARRANGES);
        }
        Map<LocalDate, Set<SportType>> off = new java.util.HashMap<>();
        for (String raw : disciplineOffDays == null ? List.<String>of() : disciplineOffDays) {
            int colon = raw == null ? -1 : raw.indexOf(':');
            LocalDate day = colon < 0 ? null : parseDate(raw.substring(0, colon).strip());
            SportType sport = null;
            if (colon >= 0) {
                try {
                    sport = SportType.valueOf(raw.substring(colon + 1).strip().toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException unknown) {
                    sport = null;
                }
            }
            if (day == null || sport == null) {
                return Map.of("status", "rejected", "reason", "invalid_discipline_off_day",
                        "instead", "write each as YYYY-MM-DD:sport, the sport one of " + WeekRequestReader.SPORTS
                                + " The gym is strength.");
            }
            off.computeIfAbsent(day, d -> new java.util.HashSet<>()).add(sport);
        }
        UUID conversationId = conversationIdFrom(context);
        Set<LocalDate> unavailable = new java.util.HashSet<>();
        for (String raw : unavailableDates == null ? List.<String>of() : unavailableDates) {
            LocalDate day = raw == null ? null : parseDate(raw);
            if (day == null) {
                return Map.of("status", "rejected", "reason", "invalid_date");
            }
            unavailable.add(day);
        }
        UUID pinned = pinnedSessionId == null || pinnedSessionId.isBlank() ? null
                : parseId(pinnedSessionId);
        LocalDate pinnedDay = pinnedDate == null || pinnedDate.isBlank() ? null : parseDate(pinnedDate);
        if ((pinnedSessionId != null && !pinnedSessionId.isBlank() && pinned == null)
                || (pinned == null) != (pinnedDay == null)) {
            return Map.of("status", "rejected", "reason", "pinned_session_needs_id_and_date");
        }
        if (unavailable.isEmpty() && pinned == null && off.isEmpty()) {
            return Map.of("status", "rejected", "reason", "nothing_to_rearrange");
        }

        WeekRearrangementService.Proposal proposal =
                rearrangements.propose(userId, unavailable, pinned, pinnedDay, off.keySet());
        if (proposal.refusal() != null) {
            return WeekRearrangementService.ONE_WEEK_AT_A_TIME.equals(proposal.refusal())
                    ? Map.of("status", "rejected", "reason", proposal.refusal(),
                            "instead", "every session stays in its own Monday-to-Sunday week: propose"
                                    + " this week first, then next week once they have answered")
                    : Map.of("status", "rejected", "reason", proposal.refusal());
        }
        Locale locale = localeFor(userId);
        if (!proposal.plan().found()) {
            return Map.of("status", "not_possible",
                    "reason", "their rules leave no room for it",
                    "rules", rulesLine(proposal, locale),
                    "tell them", NO_ROOM);
        }
        // Il calcolo è quello di «Riorganizza» (F1, 30/10): la proposta sopra controlla i giorni e dice le regole, i passi
        // vengono dalla stessa anteprima del foglio, con il piano riconciliato.
        LocalDate monday = proposal.nextWeek() != null ? proposal.nextWeek()
                : TrainingWeek.containing(clock.today(userId)).monday();
        AdaptedWeekService.ForChat week = adaptedWeeks.getObject().forChat(userId, monday, new app.myono.dto.WeekRequest(
                unavailable, pinned == null ? Map.of() : Map.of(pinned, pinnedDay), Map.of()).allowingAlike(alikeInARow)
                .keepingOff(off));
        // «Quando approvo io» (05/11): tenerle separate farebbe saltare delle sedute, e prima si chiede.
        if (week.alikeWouldKeep() > 0) {
            return Map.of("status", "asks_first",
                    "sessions_it_would_keep", week.alikeWouldKeep(),
                    "tell them", ALIKE_QUESTION);
        }
        if (!week.plan().found()) {
            return Map.of("status", "not_possible",
                    "reason", "their rules leave no room for it",
                    "rules", rulesLine(proposal, locale),
                    "tell them", NO_ROOM);
        }
        if (week.planDoesNotFit()) {
            return Map.of("status", "plan_does_not_fit",
                    "reason", "a key session of their long-term plan (the long run or the intervals) finds no day",
                    "tell them", "Say that the plan does not fit this week and that «Riorganizza la settimana», on the"
                            + " home, shows the solutions to choose from: moving it, shortening it, a lighter week, or"
                            + " rewriting the rest of the block. Do not propose moves yourself.");
        }
        // LA SEDUTA FISSATA DALL'ATLETA NON SI TOGLIE IN SILENZIO (09/11): «sposta la palestra a domani», con domani il giorno
        // del test della corsa, dava «Forza di lunedì: la tolgo» - il riorganizzatore non la mette sul giorno di un test di
        // un'altra disciplina, e fra le scelte che restavano vinceva toglierla. L'atleta aveva chiesto quel giorno: si dice
        // che lì non va, e cosa si può fare, invece di proporre il contrario di quello che ha chiesto.
        if (pinned != null && !honours(week.steps(), pinned, pinnedDay, userId)) {
            return Map.of("status", "pin_not_possible",
                    "reason", "the session cannot go on that day: a test or a race of another discipline is there, or a"
                            + " choice they made keeps it off",
                    "tell them", "Say in one sentence that it cannot go on that day, without the rules, and ask what they"
                            + " prefer: another day, or - if they want - cancel what is on that day first. If they ask to"
                            + " cancel it, propose its CANCEL and then the MOVE with proposePlannedSessionChange, both in"
                            + " the same turn. Propose nothing now.");
        }
        if (week.steps().isEmpty()) {
            return Map.of("status", "nothing_to_change",
                    "reason", "the rest of the week already fits these constraints");
        }
        WeekRearrangementService.Proposal same = new WeekRearrangementService.Proposal(week.plan(), proposal.habits(),
                proposal.statedApart(), null, proposal.nextWeek());
        var payload = new RearrangePayload(false, week.steps());
        return storePending(userId, conversationId, WEEK_REARRANGE, payload,
                rearrangementSummary(same, week.extensions(), week.handMoved(), locale));
    }

    /**
     * Se i passi mettono la seduta fissata sul giorno chiesto (09/11): uno spostamento su quel giorno, o nessun passo che la
     * tocchi quando ci sta già. Tolta, spostata altrove o lasciata su un altro giorno: no.
     */
    private boolean honours(List<WeekRearrangementService.Step> steps, UUID pinned, LocalDate pinnedDay, UUID userId) {
        List<WeekRearrangementService.Step> mine = steps.stream().filter(step -> pinned.equals(step.sessionId())).toList();
        if (mine.stream().anyMatch(step -> "DROP".equals(step.op()))) {
            return false;
        }
        if (mine.stream().anyMatch(step -> pinnedDay.toString().equals(step.toDay()))) {
            return true;
        }
        if (mine.stream().anyMatch(step -> step.toDay() != null)) {
            return false;
        }
        LocalDate today = clock.today(userId);
        return planned.plannedBetween(userId, TrainingWeek.containing(today).monday(),
                        TrainingWeek.lastDayTheCoachChanges(today)).stream()
                .anyMatch(session -> session.id().equals(pinned) && session.plannedOn().equals(pinnedDay));
    }

    /**
     * Cosa dire quando la proposta chiede prima delle attività uguali di fila: la domanda, e come richiamare. Nessuna regola
     * del calcolo, come per ogni proposta ({@code SecureCoachPrompt.HOW_MYONO_DECIDES}).
     */
    static final String ALIKE_QUESTION = "In 'Organizza' they chose to approve two sessions of the same kind on consecutive"
            + " days themselves. Keeping them apart this week would drop sessions_it_would_keep session(s). Ask them, in"
            + " their language and in one short question, whether two of the same kind on consecutive days are fine this"
            + " time. Propose nothing yet. When they answer, call this tool again with the same days and alikeInARow true"
            + " for yes, false for no.";

    /**
     * Propone di rimettere la settimana com'era prima dell'ultima riorganizzazione confermata qui.
     *
     * <p>Una riorganizzazione cambia quattro sedute in un colpo, e rimetterle a mano una per una è il
     * lavoro che l'atleta non vuole fare. L'inverso è stato scritto dal server alla conferma; anche
     * lui si conferma, e anche lui si applica tutto o niente.
     */
    public Map<String, Object> proposeUndoRearrangement(ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        ChatConversation conversation = conversations.findByIdAndUserId(conversationId, userId)
                .orElse(null);
        if (conversation == null || conversation.getRearrangementUndo() == null
                || conversation.getRearrangementUndoAt() == null
                || conversation.getRearrangementUndoAt().plus(UNDO_LIFETIME).isBefore(Instant.now())) {
            return Map.of("status", "nothing_to_undo");
        }
        RearrangePayload undo;
        try {
            undo = json.readValue(conversation.getRearrangementUndo(), RearrangePayload.class);
        } catch (JacksonException corrupt) {
            return Map.of("status", "nothing_to_undo");
        }
        // Solo da oggi in avanti: un giorno passato non si riapre (06/10).
        List<WeekRearrangementService.Step> fromToday =
                WeekRearrangementService.fromToday(undo.steps(), clock.today(userId));
        if (fromToday.isEmpty()) {
            return Map.of("status", "nothing_to_undo", "reason", "the changed days are past");
        }
        return storePending(userId, conversationId, WEEK_REARRANGE, new RearrangePayload(true, fromToday, undo.pain()),
                message(localeFor(userId), "chat.action.summary.rearrangeUndo"));
    }

    /**
     * Applica i passi conservati, tutti o nessuno, e ricorda come tornare indietro.
     *
     * <p>L'inverso sta sulla conversazione e non come proposta in attesa: se lo fosse, il prossimo
     * «sì» dell'atleta - a qualunque domanda - disferebbe la settimana appena sistemata.
     */
    private Map<String, Object> applyRearrangement(UUID userId, ChatConversation conversation,
            String document, Instant now) throws JacksonException {
        RearrangePayload payload = json.readValue(document, RearrangePayload.class);
        return applySteps(userId, conversation, payload.steps(), payload.undo(), payload.pain(), now);
    }

    /**
     * I passi, tutti o nessuno, e l'inverso sulla conversazione: la settimana riorganizzata e le due strade di un dolore.
     *
     * @param pain il dolore della proposta, o null: le sedute accorciate lo ricordano, e l'inverso lo porta (V194)
     */
    private Map<String, Object> applySteps(UUID userId, ChatConversation conversation,
            List<WeekRearrangementService.Step> steps, boolean undo, ForPain pain, Instant now) throws JacksonException {
        // Un annulla proposto ieri e confermato oggi: ieri è passato anche per lui.
        if (undo) {
            steps = WeekRearrangementService.fromToday(steps, clock.today(userId));
        }
        WeekRearrangementService.Applied applied = pain == null ? rearrangements.apply(userId, steps)
                : rearrangements.apply(userId, steps, pain);
        if (applied.problem() != null) {
            return Map.of("status", "not_applied", "reason", applied.problem());
        }
        String inverse = json.writeValueAsString(new RearrangePayload(true, applied.inverse(), pain));
        if (undo) {
            conversation.rememberUndo(null, now);
        } else {
            conversation.rememberUndo(inverse, now);
        }
        // E l'«Annulla» sotto il «Fatto» (08/12): lo stesso inverso, anche per la settimana rimessa com'era.
        Map<String, Object> result = applied(undo ? "week_restored" : "week_rearranged",
                CoachUndo.week(json, inverse));
        result.put("canBeUndone", !undo);
        return result;
    }

    // ---------- un dolore (05/10) ----------

    /**
     * I DOMS detti in chat (30/11, V267, DA-FARE §115 E): una zona del check-up e il livello da 1 a 5 detto dall'atleta, che da
     * oggi scende di un punto al giorno. Non è un dolore: non apre una riga in {@code pain_reports}, non chiede la scala da 1 a
     * 10, e le sedute le alleggerisce Java come per i DOMS del check-up (il 5% da 3 a 4, il 10% a 5). Roberto, trainer della
     * prova: per un DOMS al petto il coach diceva «riprendi quando stai meglio». Senza un numero detto, si chiede a parole.
     * Con un setter il repository ({@link #setDoms}): le prove che costruiscono le operazioni a mano restano com'erano.
     */
    public Map<String, Object> reportDoms(String area, Integer level, ToolContext context) {
        UUID userId = userIdFrom(context);
        app.myono.model.SorenessArea where;
        try {
            where = area == null ? null : app.myono.model.SorenessArea.valueOf(area.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            where = null;
        }
        if (where == null) {
            return Map.of("status", "rejected", "reason", "unknown_area",
                    "areas", java.util.Arrays.stream(app.myono.model.SorenessArea.values()).map(Enum::name).toList());
        }
        if (level == null || level < 1 || level > 5) {
            return Map.of("status", "needs_level", "say", "Ask them once, in words, how sore it is from 1 to 5; then call"
                    + " reportDoms again with the number they say.");
        }
        app.myono.repository.DomsRepository repository = doms == null ? null : doms.getIfAvailable();
        if (repository != null) {
            repository.set(userId, where, level, clock.today(userId));
        }
        return Map.of("status", "recorded", "area", where.name(), "level", level,
                "say", "It is muscle soreness, not a pain: never tell them to stop or to wait until it is better. The"
                        + " server lightens a little what loads it while it lasts, and it eases by a point a day. Say what it"
                        + " means for today's training in a sentence.");
    }

    private org.springframework.beans.factory.ObjectProvider<app.myono.repository.DomsRepository> doms;

    /**
     * Un infortunio con cui l'atleta convive (30/11, V268, DA-FARE §115 F). Roberto, trainer della prova: <i>«con ernia L5 S1 e
     * dolore alle spalle e collo, addio»</i>. Lo dice l'atleta, nel messaggio di adesso, e si scrive subito: non toglie niente
     * all'atleta - toglie solo le cautele - e un dolore nuovo nella zona riapre la regola di sempre. Un id che non c'è
     * risponde con gli infortuni aperti e i loro id. Le parole in cui lo dice ({@code because}) devono stare nel messaggio di
     * adesso. Si torna indietro chiudendolo o riscrivendolo in «Dolori e infortuni».
     */
    public Map<String, Object> markLivesWithInjury(String injuryId, String because, ToolContext context) {
        UUID userId = userIdFrom(context);
        // Le parole devono stare nel messaggio di adesso (dalla revisione del 30/11): è l'atleta a dirlo, non il modello a
        // dedurlo, perché da qui le cautele se ne vanno.
        if (theirWords(because, currentMessageOrNull(context)) == null) {
            return Map.of("status", "rejected", "reason", "their_words_required", "instruction", THEIR_WORDS_INSTRUCTION);
        }
        List<AthleteInjury> open = history.openInjuries(userId);
        UUID id = injuryId == null ? null : parseId(injuryId);
        if (id == null || !history.liveWith(userId, id)) {
            return Map.of("status", "rejected", "reason", "injury_not_open",
                    "openInjuries", open.stream().map(one -> Map.of("injuryId", one.getId().toString(),
                            "name", one.getName())).toList());
        }
        return Map.of("status", "recorded", "say", "From now on train them normally around it: only heavy loads on that area"
                + " stay out of the gym. Do not repeat cautions about it.");
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDoms(org.springframework.beans.factory.ObjectProvider<app.myono.repository.DomsRepository> doms) {
        this.doms = doms;
    }

    /**
     * Un dolore detto alla chat: la domanda «quanto, da 0 a 10?», con le pillole sotto. La zona e il lato li ha
     * capiti il modello dalle parole dell'atleta; il numero lo dà l'atleta, con un tocco, e non lo indovina il modello.
     *
     * @param swellingOrPainAtRest gonfio, fa male da fermo, o dopo un colpo: il messaggio dirà di farlo vedere
     */
    public Map<String, Object> reportPain(String area, String side, Boolean swellingOrPainAtRest, Boolean changed,
            ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        BodyArea where = BodyArea.from(area).orElse(null);
        BodyArea.Side which = BodyArea.Side.from(side).orElse(null);
        if (where == null || which == null) {
            return Map.of("status", "rejected", "reason", "unknown_area_or_side",
                    "areas", java.util.Arrays.stream(BodyArea.values()).map(Enum::name).toList(),
                    "sides", java.util.Arrays.stream(BodyArea.Side.values()).map(Enum::name).toList());
        }
        // Un dolore che ha già il numero di oggi non si richiede a ogni domanda (16/10, Luca, con la scala sotto la seconda
        // domanda della sera dopo l'«1» di un quarto d'ora prima: «Non deve chiedere sempre di inserire valore a ogni
        // domanda»). Solo se l'atleta dice adesso che è cambiato; altrimenti il numero lo richiede domani «Come va?».
        if (!Boolean.TRUE.equals(changed) && !Boolean.TRUE.equals(swellingOrPainAtRest)) {
            java.time.ZoneId zone = clock.zoneOf(userId);
            LocalDate today = clock.today(userId);
            var ratedToday = pains.openFor(userId).stream()
                    .filter(pain -> pain.area() == where && pain.side() == which)
                    .filter(pain -> pain.ratedAt() != null && pain.ratedAt().atZone(zone).toLocalDate().equals(today))
                    .findFirst();
            if (ratedToday.isPresent()) {
                return Map.of("status", "already_rated_today", "intensity", ratedToday.get().intensity(),
                        "note", ALREADY_RATED_NOTE);
            }
        }
        Locale locale = localeFor(userId);
        Map<String, Object> result = new LinkedHashMap<>(storePending(userId, conversationId, PAIN_RATE,
                new PainRatePayload(where.name(), which.name(), Boolean.TRUE.equals(swellingOrPainAtRest)),
                message(locale, "pain.rate.ask", capitalized(painLabel(where, which, locale), locale))));
        // La risposta resta sopra alla scala (16/10, CoachPendingActions.Pending.keepsTheReading): il modello lo sa, e
        // risponde alla domanda invece di fermarsi al dolore.
        result.put("note", PAIN_NOTE);
        return result;
    }

    /**
     * «Com'è adesso?» chiesto dal coach in chat (16/11, la strada (b) di Luca): l'atleta parla di un dolore o di un infortunio
     * già aperto senza dire un numero e senza dire che è passato, e il modello chiede la carta con i tre bottoni. La domanda e
     * la carta le scrive Java ({@link #proposePainCheck}); il modello sceglie solo di chiederla. Mai due volte nello stesso
     * giro (la domanda è una proposta sola, {@link CoachPendingActions}), e mai quando il numero c'è: detto in questo messaggio
     * («6», «6/10», «a 6 su 10») o già dato oggi - allora il numero è un dato della risposta, e per un cambiamento c'è
     * {@code reportPain} con {@code changed}.
     *
     * @param area     la zona di un dolore di «Dolori e infortuni», un nome di {@link BodyArea}; null per un infortunio
     * @param side     il lato, o null
     * @param injuryId l'id di un infortunio aperto, o null per un dolore
     */
    public Map<String, Object> askHowItIsNow(String area, String side, String injuryId, ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        String said = currentMessageOrNull(context);
        if (said != null && (typedRating(said) != null || A_NUMBER_OUT_OF_TEN.matcher(said).find())) {
            return Map.of("status", "rejected", "reason", "they_gave_a_number", "note", NUMBER_GIVEN_NOTE);
        }
        UUID injury = injuryId == null || injuryId.isBlank() ? null : parseId(injuryId);
        BodyArea where = injury != null ? null : BodyArea.from(area).orElse(null);
        BodyArea.Side which = injury != null ? null : BodyArea.Side.from(side).orElse(BodyArea.Side.NONE);
        List<PainReportRepository.PainReport> open = pains.openFor(userId);
        List<AthleteInjury> injuries = history.openInjuries(userId);
        AthleteInjury named = injury == null ? null
                : injuries.stream().filter(one -> one.getId().equals(injury)).findFirst().orElse(null);
        // Il numero di oggi, anche per un infortunio con una zona sola: la sua carta, con Migliorato o Peggiorato, l'ha già
        // chiesto sul dolore della stessa zona e lato.
        BodyArea ratedArea = named != null ? onlyZoneOf(named) : where;
        BodyArea.Side ratedSide = named != null ? named.side() : which;
        if (ratedArea != null) {
            java.time.ZoneId zone = clock.zoneOf(userId);
            LocalDate today = clock.today(userId);
            boolean ratedToday = open.stream()
                    .anyMatch(pain -> pain.area() == ratedArea && pain.side() == ratedSide && pain.ratedAt() != null
                            && pain.ratedAt().atZone(zone).toLocalDate().equals(today));
            if (ratedToday) {
                return Map.of("status", "already_rated_today", "note", ALREADY_RATED_NOTE);
            }
        }
        // Una zona con il lato sbagliato («femorale» per «femorale, lato sinistro») torna con l'elenco degli aperti, come
        // uno sconosciuto: fino alla revisione rispondeva «not_asked», e il modello non sapeva perché.
        boolean knownPain = where != null && open.stream().anyMatch(pain -> pain.area() == where && pain.side() == which);
        if (injury == null && !knownPain || injury != null && named == null) {
            return Map.of("status", "rejected", "reason", "nothing_open_named", "openPains", openPainNames(open),
                    "openInjuries", injuries.stream()
                            .map(one -> Map.of("injuryId", one.getId().toString(), "name", one.getName())).toList());
        }
        return proposePainCheck(userId, conversationId, where, which, injury)
                .<Map<String, Object>>map(question -> Map.of("status", "asked", "note", CHECK_NOTE))
                .orElseGet(() -> Map.of("status", "not_asked", "reason", "nothing_open_or_another_question_is_open",
                        "note", "Do not ask how it is yourself: answer in words what they said."));
    }

    /** I dolori aperti, come lo strumento li accetta: «HAMSTRINGS LEFT». */
    private static List<String> openPainNames(List<PainReportRepository.PainReport> open) {
        return open.stream().map(pain -> pain.area().name() + " " + pain.side().name()).toList();
    }

    /** Un numero su dieci detto dentro a una frase: «a 6 su 10», «6/10», «7 out of 10». */
    static final java.util.regex.Pattern A_NUMBER_OUT_OF_TEN = java.util.regex.Pattern.compile(
            "\\b(?:10|[0-9])\\s*(?:/|su|di|out of)\\s*10\\b", java.util.regex.Pattern.CASE_INSENSITIVE);

    /** Cosa dice al modello «com'è adesso?» chiesto: la carta la mette il server sotto, la risposta resta sua. */
    static final String CHECK_NOTE = "The server shows the question «how is it now?» with three buttons UNDER your reply"
            + " (better, worse, gone): do not ask it yourself and do not repeat it. Answer EVERYTHING ELSE they said, in full.";

    /** Cosa dice al modello un numero già detto: niente carta, il numero è un dato. */
    static final String NUMBER_GIVEN_NOTE = "They gave the number in this message: do not ask how it is. If it is a new"
            + " number for an open pain, call reportPain with changed=true; otherwise answer in words.";

    /** Cosa dice al modello un dolore che ha già il numero di oggi: niente scala, e il numero è un dato della risposta. */
    static final String ALREADY_RATED_NOTE = "They already gave this pain its number today (intensity, out of 10): the"
            + " server does not ask again, and you do not either. Take the number into account and answer everything"
            + " they asked, in full. Only if they say in this message that it got worse, better or different, call"
            + " reportPain again with changed=true.";

    /** Cosa dice al modello lo strumento del dolore: la scala la mette il server sotto, la domanda resta sua. */
    static final String PAIN_NOTE = "The server shows the 1-10 question with buttons UNDER your reply: do not ask the"
            + " number and do not repeat that question. Now answer EVERYTHING ELSE the athlete asked or described in"
            + " this message, in full and with the depth of a consultation - the pain is part of the picture, not the"
            + " end of the answer. Do not change their sessions yourself.";

    /**
     * Un dolore aggiunto dalla pagina «Dolori e infortuni» (06/10, Luca: «fai possibilità di inserire anche dolore»): la
     * domanda del numero in attesa, anche per un dolore che non c'è ancora, così il numero toccato passa da
     * {@link #ratePain} con le regole di sempre - la proposta per le sedute compresa - come dopo un «mi fa male» detto
     * al coach. Per un dolore che c'è già è il suo numero nuovo.
     */
    @Transactional
    public java.util.Optional<AskedAgain> askNew(UUID userId, UUID conversationId, BodyArea area, BodyArea.Side side) {
        return ask(userId, conversationId, area, side);
    }

    /** La domanda del numero in attesa sulla conversazione, o la proposta aperta che la ferma. */
    private java.util.Optional<AskedAgain> ask(UUID userId, UUID conversationId, BodyArea area, BodyArea.Side side) {
        Locale locale = localeFor(userId);
        String where = capitalized(painLabel(area, side, locale), locale);
        String question = message(locale, "pain.rate.ask", where);
        CoachPendingActions.Proposed proposed;
        try {
            proposed = pending.propose(userId, conversationId, PAIN_RATE, json.writeValueAsString(
                    new PainRatePayload(area.name(), side.name(), false)), question, Instant.now());
        } catch (JacksonException impossible) {
            return java.util.Optional.empty();
        }
        boolean asked = proposed.stored()
                || PAIN_RATE.equals(proposed.pending().type()) && question.equals(proposed.pending().summary());
        return java.util.Optional.of(new AskedAgain(where, asked ? null : openProposal(proposed, locale)));
    }

    /**
     * «Come va?» rimessa in attesa: la zona come la legge l'atleta («Ginocchio, lato destro»), per la sua riga nella
     * conversazione, e la risposta del coach quando un'altra proposta aperta l'ha fermata, o null.
     */
    public record AskedAgain(String where, String blocked) {
    }

    /**
     * Una proposta da un tocco sulla home (06/10): salvata, la domanda sotto il riepilogo. Con un'altra proposta ancora
     * aperta nella conversazione - l'ultima dell'atleta, dove va ogni tocco della home - {@link CoachPendingActions}
     * non la sostituisce, e la risposta la ripete e chiede di chiuderla. Fino al 06/10 i DOMS e «Segnalo fra gli
     * infortuni» scrivevano «Confermi?» lo stesso, e i bottoni - e il «sì» - confermavano l'altra.
     */
    private FromHome proposedFromHome(UUID userId, UUID conversationId, String type, String payload, String summary,
            String question, Locale locale) {
        CoachPendingActions.Proposed proposed = pending.propose(userId, conversationId, type, payload, summary,
                Instant.now());
        return new FromHome(proposed.stored() ? question : openProposal(proposed, locale), proposed.stored());
    }

    /** La risposta del coach a un tocco sulla home, e se la proposta è entrata. */
    private record FromHome(String answered, boolean stored) {
    }

    /** «Prima c'è da chiudere la proposta ancora aperta», con il suo riepilogo. */
    private String openProposal(CoachPendingActions.Proposed proposed, Locale locale) {
        return message(locale, "chat.action.pendingFirst", proposed.pending().summary());
    }

    /** Due righe che il server scrive nella conversazione per un tocco sulla home: dell'atleta e del coach. */
    public record HomeTurn(String said, String answered) {
    }

    /**
     * I DOMS del check-up sulle altre discipline, dalla home (lotto 3, 06/10; Luca: «tutta questa logica deve funzionare
     * per tutti gli sport»): la proposta di fare più leggere (dal 30/11 il 5% o il 10%, secondo il livello di quel giorno)
     * le sedute dei giorni in cui i DOMS contano ancora che caricano quei muscoli, da confermare in chat (L2) come una
     * settimana riorganizzata, con «annulla». Vuoto quando
     * non c'è niente da proporre.
     */
    @Transactional
    public java.util.Optional<HomeTurn> proposeDoms(UUID userId, UUID conversationId) {
        if (!adapts(userId)) {
            return java.util.Optional.empty();
        }
        Locale locale = localeFor(userId);
        WeekRearrangementService.DomsWeek week = rearrangements.forDoms(userId, clock.today(userId), Instant.now())
                .orElse(null);
        if (week == null || week.rows().isEmpty()) {
            return java.util.Optional.empty();
        }
        String areas = PainAdaptation.soreLabel(messages, week.sore(), locale);
        LocalDate today = clock.today(userId);
        List<String> left = leftAsTheyAre(week.tooShort(), week.eased(), today, locale);
        String summary = message(locale, "pain.doms.head", dayWord(week.sore().day(), today, locale), areas,
                rowsText(week.rows(), today, locale)) + (left.isEmpty() ? "" : "\n\n" + String.join(" ", left));
        List<WeekRearrangementService.Step> steps = week.rows().stream().map(PainAdaptation.Row::reduce).toList();
        String answered;
        try {
            answered = proposedFromHome(userId, conversationId, WEEK_REARRANGE,
                    json.writeValueAsString(new RearrangePayload(false, steps, null,
                            PainCard.of("doms", week.rows(), List.of()))), summary,
                    message(locale, "pain.confirm", summary), locale).answered();
        } catch (JacksonException impossible) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new HomeTurn(message(locale, "pain.doms.said", areas), answered));
    }

    /**
     * Le sedute aggiunte dopo l'ultimo numero di un dolore, dalla home (06/10, Luca: «la home propone le sedute
     * nuove»): la proposta per quelle sole, con le regole e le parole della risposta al numero, da confermare in chat.
     * Vuoto quando il dolore non c'è più, è sceso sotto 3, o le sedute non si possono più alleggerire. Una proposta
     * entrata si segna sul dolore (V147): quelle sedute non si ripropongono, nemmeno dopo un No.
     *
     * <p>Una proposta ancora aperta nella conversazione non si sostituisce: {@link #proposedFromHome}.
     */
    @Transactional
    public java.util.Optional<HomeTurn> proposeAddedSessions(UUID userId, UUID conversationId, BodyArea area,
            BodyArea.Side side) {
        PainReportRepository.PainReport pain = pains.openFor(userId).stream()
                .filter(open -> open.area() == area && open.side() == side).findFirst().orElse(null);
        if (pain == null || PainAdaptation.Band.of(pain.intensity()) == PainAdaptation.Band.MILD || !adapts(userId)) {
            return java.util.Optional.empty();
        }
        PainAdaptation.Week week = rearrangements.forPainSince(userId, area, pain.intensity(), clock.today(userId),
                pain.addedSince());
        if (week.rows().isEmpty()) {
            return java.util.Optional.empty();
        }
        Locale locale = localeFor(userId);
        String where = painLabel(area, side, locale);
        String doctor = PainAdaptation.seeSomeone(pain.intensity(), false) ? "\n\n" + message(locale, "pain.seeSomeone")
                : "";
        LocalDate today = clock.today(userId);
        String summary = message(locale, "pain.added.head", where, rowsText(week.rows(), today, locale))
                + aroundThePain(week, today, locale) + doctor;
        PainProposal proposal;
        try {
            proposal = painProposal(week.rows(), summary, new ForPain(area, side),
                    PainCard.of("pain", week.rows(), week.gymDays()), locale);
        } catch (JacksonException impossible) {
            return java.util.Optional.empty();
        }
        FromHome answer = proposedFromHome(userId, conversationId, proposal.type(), proposal.payload(), summary,
                proposal.question(), locale);
        if (answer.stored()) {
            // Proposte: la riga della home non le ripropone, nemmeno dopo un No (V147, Luca: «risolvi»).
            pains.addedProposed(userId, area, side, Instant.now());
        }
        return java.util.Optional.of(new HomeTurn(message(locale, "pain.added.said", capitalized(where, locale)),
                answer.answered()));
    }

    /**
     * Al settimo giorno, «Segnalo fra gli infortuni» dalla home (lotto 3, 06/10): la proposta di segnare il dolore fra gli
     * infortuni, con la sua zona e il suo lato e il giorno in cui è cominciato, da confermare in chat con Sì e No (Luca:
     * conferma in chat). Con dieci infortuni aperti non si propone: la frase dice di segnarne uno guarito.
     *
     * @return quello che il coach scrive nella conversazione, o vuoto quando il dolore non c'è (più)
     */
    @Transactional
    public java.util.Optional<String> proposeInjuryFromPain(UUID userId, UUID conversationId, BodyArea area,
            BodyArea.Side side) {
        PainReportRepository.PainReport pain = pains.openFor(userId).stream()
                .filter(open -> open.area() == area && open.side() == side).findFirst().orElse(null);
        if (pain == null) {
            return java.util.Optional.empty();
        }
        Locale locale = localeFor(userId);
        if (!history.hasRoomForAnOpenInjury(userId)) {
            return java.util.Optional.of(message(locale, "pain.injury.tooMany"));
        }
        String name = capitalized(painLabel(area, side, locale), locale);
        String summary = message(locale, "chat.action.summary.injuryCreate", name, fullDay(pain.startedOn(), locale))
                + " " + message(locale, "pain.injury.keeps");
        try {
            return java.util.Optional.of(proposedFromHome(userId, conversationId, INJURY_CREATE,
                    json.writeValueAsString(new InjuryPayload(name, pain.startedOn().toString(), null, null,
                            area.name(), side.name())), summary, message(locale, "chat.action.confirmation", summary),
                    locale).answered());
        } catch (JacksonException impossible) {
            return java.util.Optional.empty();
        }
    }

    /**
     * Il numero toccato sotto la domanda: lo scrive, e se la zona c'entra con le sedute dei prossimi sette giorni
     * propone cosa cambiare, con il perché su ogni riga. Nessuna chiamata al modello: le frasi sono del pacchetto.
     *
     * <p><b>Lo 0 è «passato»</b>, e la riga se ne va. <b>Passato, o sceso a 1 o 2, le sedute alleggerite per lui tornano
     * com'erano</b> (03/11, V194), e la risposta lo dice dopo la sua frase. <b>Una seduta già alleggerita non si propone
     * di nuovo</b>: il taglio si conta da com'era prima del primo alleggerimento (V146), e una seduta già lì si nomina e resta com'è. Fino al
     * 06/10 il freno era il numero di prima nella stessa fascia, e non bastava: un dolore sceso a 2 e risalito a 5
     * riduceva di nuovo le sedute già ridotte, e una proposta rifiutata bloccava la successiva.
     *
     * @return {@code rated} con la risposta del server, o {@code not_applied} quando la domanda non c'è più
     */
    @Transactional
    public Map<String, Object> ratePain(UUID userId, UUID conversationId, int rating) {
        if (rating < 0 || rating > 10) {
            return Map.of("status", "not_applied", "reason", "invalid_rating");
        }
        Instant now = Instant.now();
        ChatConversation conversation = lockedWithLive(userId, conversationId, PAIN_RATE, now);
        if (conversation == null) {
            return Map.of("status", "not_applied", "reason", "no_live_proposal");
        }
        PainRatePayload asked;
        BodyArea area;
        BodyArea.Side side;
        try {
            String payload = conversation.getPendingActionPayload();
            asked = payload == null ? null : json.readValue(payload, PainRatePayload.class);
            // Una proposta salvata a metà si dice, non si prende come NullPointerException (13/11, SpotBugs): un catch
            // così avrebbe nascosto anche un errore vero di questo blocco.
            if (asked == null || asked.area() == null || asked.side() == null) {
                throw new IllegalArgumentException("incomplete stored proposal");
            }
            area = BodyArea.valueOf(asked.area());
            side = BodyArea.Side.valueOf(asked.side());
        } catch (JacksonException | IllegalArgumentException corrupt) {
            conversation.clearPendingAction();
            return Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
        conversation.clearPendingAction();

        Locale locale = localeFor(userId);
        String where = painLabel(area, side, locale);
        LocalDate today = clock.today(userId);
        if (rating == 0) {
            pains.passed(userId, area, side);
            memory.closeNotesAboutAPainGone(userId, area, side);
            return rated(message(locale, "pain.passed", where) + back(userId, area, side, 0, today, locale));
        }
        pains.save(userId, area, side, rating, today);
        String doctor = PainAdaptation.seeSomeone(rating, asked.seeSomeone())
                ? "\n\n" + message(locale, "pain.seeSomeone") : "";
        PainAdaptation.Band band = PainAdaptation.Band.of(rating);
        if (band == PainAdaptation.Band.MILD) {
            return rated(message(locale, "pain.mild", where, rating) + back(userId, area, side, rating, today, locale)
                    + doctor);
        }
        if (!adapts(userId)) {
            // Il Gratuito (22/11, lotto 6): il numero è segnato, le sedute non si alleggeriscono da sole, e la frase lo dice.
            return rated(message(locale, NOTED_WITHOUT_ADAPTING, where, rating) + doctor);
        }
        PainAdaptation.Week week = rearrangements.forPain(userId, area, rating, today);
        List<PainAdaptation.Row> rows = week.rows();
        String around = aroundThePain(week, today, locale);
        if (rows.isEmpty()) {
            // «Nessuna seduta carica questa zona» solo quando è vero: non con una gara, una palestra o un corso.
            return rated(message(locale, around.isEmpty() ? "pain.nothingLoads" : "pain.noted", where, rating)
                    + around + doctor);
        }

        String summary = painSummary(where, rows, today, locale) + around + doctor;
        try {
            PainProposal proposal = painProposal(rows, summary, new ForPain(area, side),
                    PainCard.of("pain", rows, week.gymDays()), locale);
            conversation.proposeAction(proposal.type(), proposal.payload(), summary, now);
            return rated(proposal.question());
        } catch (JacksonException impossible) {
            return Map.of("status", "not_applied", "reason", "proposal_serialization_failed");
        }
    }

    /**
     * Il numero di un dolore toccato sulla home, che resta sulla home (15/10). Luca: <i>«deve prima chiedere tutti
     * dolori memorizzati, prima polpaccio e dopo aver inserito quello appare scala per ginocchio e così via finché non ho
     * risposto a tutti i dolori memorizzati, e solo alla fine aprire la chat e rispondere in merito al quadro
     * generale»</i>. Qui si segna e basta - il numero, o «è passato» - senza righe in chat e senza proposte: le scrive
     * {@link #painRound} quando i dolori del giorno sono tutti detti. Vuoto quando il dolore non c'è più o non è suo.
     *
     * <p>Passato, o sceso a 1 o 2 (03/11), le sedute alleggerite per lui tornano com'erano qui, al tocco: il quadro della
     * fine può non arrivare mai (un giro lasciato a metà), e le sedute non aspettano lui. La frase che lo dice viaggia con
     * il numero, e la scrive il quadro.
     */
    @Transactional
    public java.util.Optional<PainNumber> recordPainNumber(UUID userId, BodyArea area, BodyArea.Side side,
            int rating) {
        if (rating < 0 || rating > 10 || pains.intensityOf(userId, area, side).isEmpty()) {
            return java.util.Optional.empty();
        }
        LocalDate today = clock.today(userId);
        if (rating == 0) {
            pains.passed(userId, area, side);
            memory.closeNotesAboutAPainGone(userId, area, side);
        } else {
            pains.save(userId, area, side, rating, today);
        }
        String back = back(userId, area, side, rating, today, localeFor(userId));
        return java.util.Optional.of(new PainNumber(area.name(), side.name(), rating, back.isEmpty() ? null : back));
    }

    /**
     * Un numero detto sulla home, per il quadro della fine: la zona, il lato e il numero (0 è «è passato»), e la frase
     * delle sedute tornate com'erano quando il numero le ha rimesse (03/11), o null.
     */
    public record PainNumber(String area, String side, int rating, String back) implements java.io.Serializable {

        /** Un numero che non ha rimesso niente. */
        public PainNumber(String area, String side, int rating) {
            this(area, side, rating, null);
        }
    }

    /**
     * Le sedute alleggerite per questo dolore che tornano com'erano, ora che è passato o sceso a 1 o 2 (03/11), e la frase
     * che lo dice, con un a capo davanti; vuota quando non torna niente. Senza la regola: il dolore che sta meglio, e le
     * sedute come sono di nuovo ({@code SecureCoachPrompt.HOW_MYONO_DECIDES}).
     */
    private String back(UUID userId, BodyArea area, BodyArea.Side side, int rating, LocalDate today, Locale locale) {
        return sessionsBack(userId, area, side, rating, today, locale, "pain.back.head")
                .map(CoachOperations::asLines)
                .orElse("");
    }

    /** La frase delle sedute che tornano come la scrive la chat: un a capo davanti, la testa e una riga per seduta. */
    private static String asLines(SessionsBack back) {
        return "\n\n" + back.head() + back.rows().stream().map(row -> "\n- " + row)
                .collect(java.util.stream.Collectors.joining());
    }

    /**
     * Le sedute che il dolore aveva cambiato e che tornano, ora che è passato o sceso a 1 o 2 (03/11), con la testa della
     * frase e una riga per seduta: quelle alleggerite con i km o i minuti di prima, quelle tolte «di nuovo in programma»
     * (V196). Vuoto quando non torna niente. Senza la regola: il dolore, e le sedute come sono di nuovo.
     *
     * @param head la chiave della testa: «sta meglio» dal numero, «l'hai tolto» dalla X
     */
    private java.util.Optional<SessionsBack> sessionsBack(UUID userId, BodyArea area, BodyArea.Side side, int rating,
            LocalDate today, Locale locale, String head) {
        WeekRearrangementService.Restored restored = rearrangements.restoreAfterPain(userId, new ForPain(area, side),
                rating, today, pains.openFor(userId));
        if (restored.isEmpty()) {
            return java.util.Optional.empty();
        }
        List<PainAdaptation.Planned> all = new ArrayList<>(restored.resized());
        all.addAll(restored.reopened());
        all.sort(java.util.Comparator.comparing(PainAdaptation.Planned::day));
        List<String> rows = new ArrayList<>();
        for (PainAdaptation.Planned session : all) {
            String what = changeLabel(new WeekRearranger.Session(session.id(), session.sport(), session.kind(),
                    session.day(), null, true), locale);
            if (restored.reopened().contains(session)) {
                rows.add(message(locale, "pain.back.again", what, dayLabel(session.day(), locale)));
                continue;
            }
            String size = session.km() != null ? message(locale, "pain.summary.km", kmText(session.km(), locale))
                    : message(locale, "pain.summary.minutes", session.minutes());
            rows.add(message(locale, "pain.back.row", what, dayLabel(session.day(), locale), size));
        }
        return java.util.Optional.of(new SessionsBack(message(locale, head,
                capitalized(painLabel(area, side, locale), locale)), List.copyOf(rows)));
    }

    /**
     * Un dolore che l'atleta non dice da {@link CoachNudges#QUIET_CLOSES_AFTER} giorni si chiude da solo (30/11, DA-FARE §115 A;
     * Roberto, trainer della prova: <i>«se le dici ho questo o quello ti continua a dire stai attento qui, stai attento là»</i>).
     * La stessa strada di «Passato» ({@link #forgetPain}): le sedute cambiate per lui tornano, le note si chiudono. Vuoto quando
     * il dolore non c'è più.
     *
     * @return la frase per la chat, con le sedute che tornano
     */
    @Transactional
    public java.util.Optional<String> letAQuietPainGo(UUID userId, BodyArea area, BodyArea.Side side) {
        Locale locale = localeFor(userId);
        String where = capitalized(painLabel(area, side, locale), locale);
        return forgetPain(userId, area, side).map(back -> {
            StringBuilder said = new StringBuilder(message(locale, "pain.quiet.closed", where));
            if (back.rows() != null && !back.rows().isEmpty()) {
                said.append(' ').append(message(locale, "pain.quiet.back"));
                back.rows().forEach(row -> said.append("\n- ").append(row));
            }
            return said.toString();
        });
    }

    /**
     * Un dolore che l'atleta non dice da {@link CoachNudges#QUIET_LOWERS_EVERY} giorni scende di una fascia (30/11, DA-FARE §115
     * A): da forte a moderato (5), da moderato a lieve (2). Sceso a lieve passa dalla strada di un numero detto
     * ({@link #sessionsBack}): le sedute tagliate per lui tornano com'erano, e la chat lo dice. Fino alla revisione del 30/11
     * abbassava solo il numero, e un ginocchio sceso a 2 da solo teneva il lungo tolto fino alla chiusura del settimo giorno.
     *
     * @return la frase per la chat quando delle sedute tornano; vuota quando non torna niente (la carta «com'è adesso?» chiede già)
     */
    @Transactional
    public java.util.Optional<String> easeAQuietPain(UUID userId, BodyArea area, BodyArea.Side side, int intensity) {
        int lower = PainAdaptation.Band.of(intensity) == PainAdaptation.Band.SEVERE ? 5
                : PainAdaptation.Band.of(intensity) == PainAdaptation.Band.MODERATE ? 2 : intensity;
        if (lower >= intensity) {
            return java.util.Optional.empty();
        }
        pains.lower(userId, area, side, lower);
        Locale locale = localeFor(userId);
        String where = capitalized(painLabel(area, side, locale), locale);
        return sessionsBack(userId, area, side, lower, clock.today(userId), locale, "pain.back.head")
                .map(back -> {
                    StringBuilder said = new StringBuilder(message(locale, "pain.quiet.eased", where));
                    said.append(' ').append(message(locale, "pain.quiet.back"));
                    back.rows().forEach(row -> said.append("\n- ").append(row));
                    return said.toString();
                });
    }

    /**
     * La frase delle sedute che tornano: la testa e una riga per seduta. Viaggia nel flash della pagina «Dolori e
     * infortuni», quindi si serializza.
     */
    public record SessionsBack(String head, List<String> rows) implements java.io.Serializable {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public SessionsBack {
            rows = rows == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(rows));
        }
    }

    /**
     * La X di un dolore in «Dolori e infortuni» (03/11, Luca: <i>«La X di un dolore rimette le sedute»</i>): lo toglie come
     * «È passato» e rimette le sedute che aveva cambiato - le alleggerite com'erano, le tolte di nuovo in programma - con le
     * stesse regole ({@link WeekRearrangementService#restoreAfterPain}). Fino al 03/11 la X lo toglieva e basta (deciso il
     * 06/10: una cancellazione non è «è passato»). La frase la mostra la pagina; vuota quando non torna niente, o quando il
     * dolore non c'è più o non è suo. Dal 04/11 la chiama anche il sì a {@link #proposePainGone}, e la frase va in chat.
     * Dal 07/11 chiude anche le note su quel dolore ({@link MemoryService#closeNotesAboutAPainGone}).
     */
    @Transactional
    public java.util.Optional<SessionsBack> forgetPain(UUID userId, BodyArea area, BodyArea.Side side) {
        if (pains.intensityOf(userId, area, side).isEmpty()) {
            return java.util.Optional.empty();
        }
        pains.passed(userId, area, side);
        memory.closeNotesAboutAPainGone(userId, area, side);
        return sessionsBack(userId, area, side, 0, clock.today(userId), localeFor(userId), "pain.forgotten.head");
    }

    /**
     * Un infortunio nato da un dolore è guarito, o è stato tolto mentre era aperto (04/11, DA-FARE §54 difetto b): le
     * sedute che quel dolore aveva alleggerito o tolto tornano com'erano, con le regole di un dolore passato
     * ({@link WeekRearrangementService#restoreAfterPain}).
     *
     * <p>Quando il dolore di sette giorni diventa infortunio ({@link #applyInjury}) le sedute restano alleggerite apposta:
     * l'infortunio è peggio del dolore, e rimetterle subito come erano avrebbe ridato il carico intero a una zona appena
     * segnata fra gli infortuni. Ma con la riga del dolore andata non le rimetteva più nessuno: tornano qui, quando
     * l'infortunio che ha preso il suo posto finisce. Un altro dolore aperto che le carica le tiene com'erano, al suo nome.
     */
    @org.springframework.context.event.EventListener
    @Transactional
    public void onInjuryHealed(app.myono.event.InjuryHealed healed) {
        // E le note su quel dolore, come per un dolore passato (07/11).
        memory.closeNotesAboutAPainGone(healed.userId(), healed.area(), healed.side());
        // E l'ora in cui è passato, che ogni coach legge (27/11): una nota o un check-up di prima sono storia.
        pains.rememberPassed(healed.userId(), healed.area(), healed.side());
        rearrangements.restoreAfterPain(healed.userId(), new ForPain(healed.area(), healed.side()), 0,
                clock.today(healed.userId()), pains.openFor(healed.userId()));
    }

    /**
     * Le sedute che il buongiorno o la buonasera consigliano di annullare, come proposta con la sua carta (27/11). Segnalato
     * così: <i>«il consiglio di annullare sedute non ha un'azione con anteprima, come invece c'è per abbassarle»</i> - il
     * messaggio della giornata diceva «oggi annulla la Forza» e sotto non c'era niente da toccare. È la stessa proposta di
     * {@link #proposePlannedSessionChange} {@code CANCEL}, con le stesse regole: una seduta ancora da fare, non definitiva, di
     * oggi o di domani; più sedute sono un pacchetto, tutte o nessuna, come in chat. Al «Sì» la applica il server, al «No» la
     * seduta resta. Niente se nessuna seduta è valida.
     *
     * @return la proposta salvata, o vuoto
     */
    @Transactional
    public java.util.Optional<CoachPendingActions.Pending> proposeCancelsFromTheDay(UUID userId, UUID conversationId,
            List<UUID> sessionIds) {
        if (sessionIds == null || sessionIds.isEmpty()) {
            return java.util.Optional.empty();
        }
        Locale locale = localeFor(userId);
        LocalDate today = clock.today(userId);
        List<PlannedSessionView> days = planned.plannedBetween(userId, today, today.plusDays(1));
        CoachPendingActions.Pending stored = null;
        for (UUID id : new java.util.LinkedHashSet<>(sessionIds)) {
            PlannedSessionView target = id == null ? null : find(days, id);
            if (target == null || !target.isOpen() || target.isFinal(today)) {
                continue;
            }
            String document;
            try {
                document = json.writeValueAsString(new WeekSessionEditPayload("CANCEL", id, null, null, null));
            } catch (JacksonException impossible) {
                continue;
            }
            CoachPendingActions.Proposed proposed = pending.propose(userId, conversationId, WEEK_SESSION_EDIT, document,
                    cancelSummary(target, locale), Instant.now());
            if (proposed.stored()) {
                stored = proposed.pending();
            }
        }
        return java.util.Optional.ofNullable(stored);
    }

    /**
     * Il quadro dei dolori di oggi, detti uno dopo l'altro sulla home (15/10): una riga dell'atleta con tutti i numeri e
     * una risposta sola - per ogni dolore la frase di sempre (passato, da 1 a 2, segnato, nessuna seduta che lo carica,
     * il medico da 7 in su), le sedute che il numero ha rimesso com'erano (03/11, {@link PainNumber#back}), e una proposta sola per le sedute, quella del dolore più forte che ne ha. Le regole sono
     * quelle di {@link #ratePain}; una proposta già aperta nella conversazione non si sostituisce
     * ({@link #proposedFromHome}). Nessuna chiamata al modello.
     */
    @Transactional
    public HomeTurn painRound(UUID userId, UUID conversationId, List<PainNumber> answers) {
        Locale locale = localeFor(userId);
        LocalDate today = clock.today(userId);
        StringBuilder said = new StringBuilder();
        List<String> lines = new ArrayList<>();
        java.util.Map<PainNumber, Integer> lineOf = new java.util.HashMap<>();
        // I dolori da 1 a 2 in una frase sola: due volte «ci si allena come previsto» non dice niente di più.
        List<String> mild = new ArrayList<>();
        int mildAt = -1;
        // Le sedute tornate com'erano dei dolori da 1 a 2 (03/11), sotto la loro frase sola.
        StringBuilder backs = new StringBuilder();
        PainNumber strongest = null;
        PainAdaptation.Week strongestWeek = null;
        for (PainNumber answer : answers) {
            BodyArea area = BodyArea.valueOf(answer.area());
            BodyArea.Side side = BodyArea.Side.valueOf(answer.side());
            String where = painLabel(area, side, locale);
            if (said.length() > 0) {
                said.append('\n');
            }
            String capital = capitalized(where, locale);
            said.append(answer.rating() == 0 ? message(locale, "pain.home.passed", capital)
                    : message(locale, "pain.home.rated", capital, answer.rating()));
            String back = answer.back() == null ? "" : answer.back();
            if (answer.rating() == 0) {
                lines.add(message(locale, "pain.passed", where) + back);
                continue;
            }
            String doctor = PainAdaptation.seeSomeone(answer.rating(), false)
                    ? " " + message(locale, "pain.seeSomeone") : "";
            if (PainAdaptation.Band.of(answer.rating()) == PainAdaptation.Band.MILD) {
                if (mildAt < 0) {
                    mildAt = lines.size();
                    lines.add(null);
                }
                mild.add(message(locale, "pain.round.mildOne", where, answer.rating()));
                backs.append(back);
                continue;
            }
            if (!adapts(userId)) {
                lines.add(message(locale, NOTED_WITHOUT_ADAPTING, where, answer.rating()) + doctor);
                continue;
            }
            PainAdaptation.Week week = rearrangements.forPain(userId, area, answer.rating(), today);
            if (!week.rows().isEmpty() && (strongest == null || answer.rating() > strongest.rating())) {
                strongest = answer;
                strongestWeek = week;
            }
            String around = aroundThePain(week, today, locale);
            // Il dolore con la proposta non ha una riga sua: la proposta lo nomina (12/11, era detto tre volte).
            lineOf.put(answer, lines.size());
            lines.add(message(locale, week.rows().isEmpty() && around.isEmpty() ? "pain.nothingLoads" : "pain.noted",
                    where, answer.rating()) + (week.rows().isEmpty() ? around : "") + doctor);
        }
        if (mildAt >= 0) {
            PainNumber first = answers.stream().filter(answer -> answer.rating() > 0
                    && PainAdaptation.Band.of(answer.rating()) == PainAdaptation.Band.MILD).findFirst().orElseThrow();
            lines.set(mildAt, (mild.size() == 1
                    ? message(locale, "pain.mild", painLabel(BodyArea.valueOf(first.area()),
                            BodyArea.Side.valueOf(first.side()), locale), first.rating())
                    : message(locale, "pain.round.mild", String.join("; ", mild))) + backs);
        }
        String doctorOfTheStrongest = "";
        if (strongest != null) {
            // La sua riga se ne va: la proposta dice il dolore e le sedute; resta solo il consiglio del medico, se c'era.
            int at = lineOf.get(strongest);
            doctorOfTheStrongest = PainAdaptation.seeSomeone(strongest.rating(), false)
                    ? "\n\n" + message(locale, "pain.seeSomeone") : "";
            lines.set(at, null);
        }
        List<String> kept = lines.stream().filter(Objects::nonNull).toList();
        String answered = kept.isEmpty() ? ""
                : message(locale, "pain.round.head") + "\n\n" + String.join("\n\n", kept);
        if (strongest != null) {
            BodyArea area = BodyArea.valueOf(strongest.area());
            String where = painLabel(area, BodyArea.Side.valueOf(strongest.side()), locale);
            String summary = painSummary(where, strongestWeek.rows(), today, locale)
                    + aroundThePain(strongestWeek, today, locale) + doctorOfTheStrongest;
            try {
                PainProposal proposal = painProposal(strongestWeek.rows(), summary,
                        new ForPain(area, BodyArea.Side.valueOf(strongest.side())),
                        PainCard.of("pain", strongestWeek.rows(), strongestWeek.gymDays()), locale);
                String proposed = proposedFromHome(userId, conversationId, proposal.type(), proposal.payload(),
                        summary, proposal.question(), locale).answered();
                answered = answered.isEmpty() ? proposed : answered + "\n\n" + proposed;
            } catch (JacksonException impossible) {
                // Il quadro resta, con la riga del dolore più forte: la proposta si chiede di nuovo al coach.
                String noted = message(locale, "pain.noted", where, strongest.rating()) + doctorOfTheStrongest;
                answered = answered.isEmpty() ? message(locale, "pain.round.head") + "\n\n" + noted
                        : answered + "\n\n" + noted;
            }
        }
        return new HomeTurn(said.toString(), answered);
    }

    /**
     * Il dolore o l'infortunio di cui si chiede com'è adesso, come resta mentre l'atleta risponde.
     *
     * @param area     la zona, un nome di {@link BodyArea}; null per un infortunio il cui nome non dice una zona sola
     * @param side     il lato, un nome di {@link BodyArea.Side}
     * @param injuryId l'infortunio aperto, o null per un dolore di «Dolori e infortuni»
     */
    public record PainCheckPayload(String area, String side, UUID injuryId) {
    }

    /**
     * Mette in attesa la domanda «com'è adesso?» su un dolore aperto o su un infortunio aperto, con i tre bottoni sotto
     * (16/11, {@link #PAIN_CHECK}). La domanda la scrive Java; una proposta aperta che non è stata lasciata indietro la ferma, e
     * allora non si chiede niente. Vuoto quando non c'è niente di aperto da chiedere.
     */
    @Transactional
    public java.util.Optional<String> proposePainCheck(UUID userId, UUID conversationId, BodyArea area,
            BodyArea.Side side, UUID injuryId) {
        Locale locale = localeFor(userId);
        String where;
        BodyArea zone = area;
        BodyArea.Side lato = side == null ? BodyArea.Side.NONE : side;
        if (injuryId != null) {
            AthleteInjury injury = history.openInjuries(userId).stream().filter(one -> one.getId().equals(injuryId))
                    .findFirst().orElse(null);
            if (injury == null) {
                return java.util.Optional.empty();
            }
            where = injury.getName();
            // La zona della scala: quella dell'infortunio nato da un dolore, o l'unica che il nome dice («Distorsione
            // caviglia sinistra»); il lato, il suo o quello del nome. Fino alla revisione del 16/11 solo la colonna, vuota per
            // ogni infortunio scritto a mano: Migliorato e Peggiorato non chiedevano il numero, e senza il lato il numero
            // apriva un dolore «femorale» accanto a «femorale, lato sinistro».
            zone = onlyZoneOf(injury);
            lato = zone == null ? BodyArea.Side.NONE : injury.side();
        } else {
            BodyArea asked = zone;
            BodyArea.Side askedSide = lato;
            if (asked == null || pains.openFor(userId).stream()
                    .noneMatch(pain -> pain.area() == asked && pain.side() == askedSide)) {
                return java.util.Optional.empty();
            }
            where = capitalized(painLabel(asked, askedSide, locale), locale);
        }
        String question = message(locale, "pain.check.ask", where);
        try {
            CoachPendingActions.Proposed proposed = pending.propose(userId, conversationId, PAIN_CHECK,
                    json.writeValueAsString(new PainCheckPayload(zone == null ? null : zone.name(), lato.name(), injuryId)),
                    question, Instant.now());
            return proposed.stored() ? java.util.Optional.of(question) : java.util.Optional.empty();
        } catch (JacksonException impossible) {
            return java.util.Optional.empty();
        }
    }

    /** La zona sola di un infortunio ({@link AthleteInjury#zones}), o null quando non ne dice nessuna o più d'una. */
    private static BodyArea onlyZoneOf(AthleteInjury injury) {
        java.util.Set<BodyArea> zones = injury.zones();
        return zones.size() == 1 ? zones.iterator().next() : null;
    }

    /** Le tre risposte a «com'è adesso?». */
    public enum PainCheck {
        BETTER, WORSE, GONE
    }

    private static final Set<String> BETTER_WORDS = Set.of("migliorato", "migliorata", "è migliorato", "è migliorata",
            "e migliorato", "e migliorata", "meglio", "va meglio", "un po' meglio", "better", "it's better", "it is better");
    private static final Set<String> WORSE_WORDS = Set.of("peggiorato", "peggiorata", "è peggiorato", "è peggiorata",
            "e peggiorato", "e peggiorata", "peggio", "va peggio", "worse", "it's worse", "it is worse");

    /**
     * «Migliorato», «Peggiorato» o «Passato» scritti invece di toccati sotto «com'è adesso?» (16/11, come {@link #typedWay}):
     * il messaggio intero, o null. Conta solo mentre la carta è viva.
     */
    static PainCheck typedCheck(String message) {
        String normalized = normalizeDecision(message);
        return BETTER_WORDS.contains(normalized) ? PainCheck.BETTER
                : WORSE_WORDS.contains(normalized) ? PainCheck.WORSE
                : GONE.contains(normalized) ? PainCheck.GONE : null;
    }

    /**
     * La carta «com'è adesso?» rimasta senza risposta sulla conversazione - lasciata indietro da un messaggio scritto dopo, o
     * scaduta -, con quello che chiedeva: {@link CoachNudges} la richiede il giorno dopo (16/11). Vuoto altrimenti.
     */
    public java.util.Optional<PainCheckPayload> unansweredPainCheck(UUID userId, UUID conversationId, Instant now) {
        return pending.unanswered(userId, conversationId, PAIN_CHECK, now).flatMap(left -> {
            try {
                return java.util.Optional.ofNullable(left.payload() == null ? null
                        : json.readValue(left.payload(), PainCheckPayload.class));
            } catch (JacksonException corrupt) {
                return java.util.Optional.empty();
            }
        });
    }

    /**
     * Una delle tre risposte a «com'è adesso?» ({@link #PAIN_CHECK}), sotto il lucchetto della conversazione.
     *
     * <ul>
     *   <li><b>Passato</b>: un dolore si toglie come con lo 0 della scala ({@link #ratePain}: le sedute alleggerite per lui
     *       tornano); un infortunio si segna guarito da oggi ({@link HistoryAndRecordsService#healed}, che pubblica
     *       {@code InjuryHealed} e rimette le sue sedute).</li>
     *   <li><b>Migliorato</b> e <b>Peggiorato</b>: la domanda del numero da 1 a 10 con la scala, sulla stessa zona
     *       ({@link #PAIN_RATE}); il numero fa il resto come sempre - si salva e rifà la proposta di {@link PainAdaptation}.
     *       Per un infortunio la zona e il lato sono i suoi ({@link AthleteInjury#zones}, {@link AthleteInjury#side}), e il
     *       numero apre o aggiorna il dolore lì. Un infortunio il cui nome non dice una zona sola non ha una scala: la frase
     *       dice che non si è salvato niente.</li>
     * </ul>
     */
    @Transactional
    public Map<String, Object> answerPainCheck(UUID userId, UUID conversationId, PainCheck how) {
        Instant now = Instant.now();
        ChatConversation conversation = lockedWithLive(userId, conversationId, PAIN_CHECK, now);
        if (conversation == null) {
            return Map.of("status", "not_applied", "reason", "no_live_proposal");
        }
        PainCheckPayload asked;
        BodyArea area;
        BodyArea.Side side;
        try {
            String payload = conversation.getPendingActionPayload();
            asked = payload == null ? null : json.readValue(payload, PainCheckPayload.class);
            if (asked == null) {
                throw new IllegalArgumentException("incomplete stored proposal");
            }
            area = asked.area() == null ? null : BodyArea.valueOf(asked.area());
            side = asked.side() == null ? BodyArea.Side.NONE : BodyArea.Side.valueOf(asked.side());
        } catch (JacksonException | IllegalArgumentException corrupt) {
            conversation.clearPendingAction();
            return Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
        conversation.clearPendingAction();
        Locale locale = localeFor(userId);
        LocalDate today = clock.today(userId);
        String where = asked.injuryId() != null ? history.openInjuries(userId).stream()
                .filter(one -> one.getId().equals(asked.injuryId())).map(AthleteInjury::getName).findFirst().orElse(null)
                : area == null ? null : capitalized(painLabel(area, side, locale), locale);
        if (where == null) {
            return Map.of("status", "not_applied", "reason", "nothing_open");
        }
        if (how == PainCheck.GONE && asked.injuryId() != null) {
            return history.healed(userId, asked.injuryId(), today) == HistoryAndRecordsService.Healing.DONE
                    ? rated(message(locale, "pain.check.healed", where))
                    : Map.of("status", "not_applied", "reason", "injury_not_open");
        }
        if (area == null) {
            // Un infortunio il cui nome non dice una zona sola («Frattura da stress», «caviglia e ginocchio»): non c'è una
            // scala su cui chiedere il numero, e non si salva niente - la frase lo dice, invece di «Segnato».
            return rated(message(locale, "pain.check.noZone", where));
        }
        String question = message(locale, "pain.rate.ask", capitalized(painLabel(area, side, locale), locale));
        try {
            conversation.proposeAction(PAIN_RATE, json.writeValueAsString(new PainRatePayload(area.name(), side.name(),
                    false)), question, now);
        } catch (JacksonException impossible) {
            return Map.of("status", "not_applied", "reason", "proposal_serialization_failed");
        }
        if (how == PainCheck.GONE) {
            return ratePain(userId, conversationId, 0);
        }
        return rated(message(locale, how == PainCheck.WORSE ? "pain.check.worse" : "pain.check.better") + "\n\n" + question);
    }

    /** La proposta per le sedute di un dolore: il tipo, il contenuto e la domanda sotto il riepilogo. */
    private record PainProposal(String type, String payload, String question) {
    }

    /**
     * «Toglile» o «Riducile» quando un dolore forte ha sedute nei primi tre giorni, se no Sì e No: per la risposta al
     * numero e per le sedute aggiunte dopo, dalla home (06/10). Tutte e due portano il dolore (V194, 03/11): le sedute che
     * accorciano tornano com'erano quando passa o scende a 1 o 2.
     */
    private PainProposal painProposal(List<PainAdaptation.Row> rows, String summary, ForPain pain, PainCard card,
            Locale locale) throws JacksonException {
        List<WeekRearrangementService.Step> dropWay = rows.stream()
                .map(row -> row.drop() != null ? row.drop() : row.reduce()).filter(Objects::nonNull).toList();
        List<WeekRearrangementService.Step> reduceWay = rows.stream()
                .map(PainAdaptation.Row::reduce).filter(Objects::nonNull).toList();
        if (!reduceWay.isEmpty() && !dropWay.equals(reduceWay)) {
            return new PainProposal(PAIN_CHOICE, json.writeValueAsString(new PainChoicePayload(dropWay, reduceWay, pain, card)),
                    message(locale, "pain.choice.question", summary));
        }
        return new PainProposal(WEEK_REARRANGE, json.writeValueAsString(new RearrangePayload(false, dropWay, pain, card)),
                message(locale, "pain.confirm", summary));
    }

    /**
     * Una delle due strade di un dolore forte: toglie le sedute dei primi tre giorni, o le riduce. Tutte o nessuna,
     * con l'inverso sulla conversazione come ogni settimana riorganizzata.
     */
    @Transactional
    public Map<String, Object> choosePain(UUID userId, UUID conversationId, boolean drop) {
        Instant now = Instant.now();
        ChatConversation conversation = lockedWithLive(userId, conversationId, PAIN_CHOICE, now);
        if (conversation == null) {
            return Map.of("status", "not_applied", "reason", "no_live_proposal");
        }
        String document = conversation.getPendingActionPayload();
        conversation.clearPendingAction();
        try {
            PainChoicePayload ways = json.readValue(document, PainChoicePayload.class);
            return applySteps(userId, conversation, drop ? ways.drop() : ways.reduce(), false, ways.pain(), now);
        } catch (JacksonException corrupt) {
            return Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
    }

    // ---------- un allenamento da una foto (10/10) ----------

    /**
     * I numeri di un allenamento letti dallo screen mandato in questo messaggio: controllati, e messi dove vanno
     * ({@link WorkoutFromPhoto#find}) con la domanda all'atleta. Un dispositivo che ha già quell'allenamento vince, e
     * non si propone niente.
     */
    public Map<String, Object> proposeWorkoutFromPhoto(String sport, String isoDate, String startTime, Double km,
            Integer durationSeconds, Integer avgHeartRate, Integer maxHeartRate, Integer cadence, Integer elevationGainM,
            Integer calories, Integer avgPowerWatts, Integer maxPowerWatts, List<WorkoutFromPhoto.Lap> laps,
            Double verticalOscillationCm, Double verticalRatioPercent, Integer groundContactMs,
            List<WorkoutFromPhoto.Curve> charts, ToolContext context) {
        Map<String, Object> outcome = placeWorkoutFromPhoto(sport, isoDate, startTime, km, durationSeconds, avgHeartRate,
                maxHeartRate, cadence, elevationGainM, calories, avgPowerWatts, maxPowerWatts, laps,
                verticalOscillationCm, verticalRatioPercent, groundContactMs, charts, context);
        // L'esito nel registro, solo stato e motivo (17/10): «Non ha caricato i dati», e nei log non c'era niente che
        // dicesse se la lettura era stata rifiutata, messa in attesa del «sì» o lasciata a un dispositivo.
        log.info("Workout from photo: status={} reason={} laps={} charts={}", outcome.get("status"),
                outcome.getOrDefault("reason", "-"), laps == null ? 0 : laps.size(), charts == null ? 0 : charts.size());
        return outcome;
    }

    private Map<String, Object> placeWorkoutFromPhoto(String sport, String isoDate, String startTime, Double km,
            Integer durationSeconds, Integer avgHeartRate, Integer maxHeartRate, Integer cadence, Integer elevationGainM,
            Integer calories, Integer avgPowerWatts, Integer maxPowerWatts, List<WorkoutFromPhoto.Lap> laps,
            Double verticalOscillationCm, Double verticalRatioPercent, Integer groundContactMs,
            List<WorkoutFromPhoto.Curve> charts, ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        if (!(context.getContext().get(CoachTools.PHOTOS_KEY) instanceof Integer count) || count < 1) {
            return Map.of("status", "rejected", "reason", "no_photo_in_this_message");
        }
        WorkoutFromPhoto.Checked checked = WorkoutFromPhoto.check(sport, isoDate, startTime, km, durationSeconds,
                avgHeartRate, maxHeartRate, cadence, elevationGainM, calories, avgPowerWatts, maxPowerWatts, laps,
                verticalOscillationCm, verticalRatioPercent, groundContactMs, charts, clock.today(userId));
        if (checked.read() == null) {
            return Map.of("status", "rejected", "reason", checked.reason());
        }
        WorkoutFromPhoto.Read read = checked.read();
        // L'allenamento scelto dal «+» della sua riga, quando la foto arriva da li' (13/10): la lettura va su di lui.
        UUID chosen = context.getContext().get(CoachTools.ONTO_KEY) instanceof UUID onto ? onto : null;
        WorkoutFromPhoto.Found found = photos.find(userId, read, chosen);
        Locale locale = localeFor(userId);
        String figures = photos.describe(read, locale);
        // Un dispositivo l'ha già (01/11): la foto aggiunge quello che gli manca - il battito, i giri, la dinamica, i
        // grafici - con la domanda; solo se non gli manca niente non c'è niente da proporre.
        if (found.where() == WorkoutFromPhoto.Where.ALREADY_RECORDED) {
            WorkoutFromPhoto.Read missing = photos.missingFrom(userId, found.activity(), read);
            if (WorkoutFromPhoto.addsSomething(missing)) {
                return storePending(userId, conversationId, WORKOUT_PHOTO,
                        WorkoutPhotoPayload.of(found.activity().getId(), read),
                        message(locale, "chat.action.summary.workoutFill", photos.describe(found.activity(), locale),
                                sourceName(found.activity().getSource(), locale),
                                photos.describeTheExtras(missing, locale)));
            }
        }
        return switch (found.where()) {
            case ALREADY_RECORDED -> Map.of("status", "already_recorded",
                    "source", String.valueOf(found.activity().getSource()),
                    "note", "That workout is already in the app from this source: its figures win, nothing was saved."
                            + " Say it in one plain sentence the athlete understands - which source already has it"
                            + " and that its figures are kept - then read the screenshot for them as usual."
                            + " Never write about an association, a step or a passage: those are words of the system.");
            case NEW -> storePending(userId, conversationId, WORKOUT_PHOTO, WorkoutPhotoPayload.of(null, read),
                    message(locale, "chat.action.summary.workoutNew", figures));
            case ON_THE_ONE_WRITTEN -> storePending(userId, conversationId, WORKOUT_PHOTO,
                    WorkoutPhotoPayload.of(found.activity().getId(), read),
                    message(locale, "chat.action.summary.workoutAttach", figures,
                            photos.describe(found.activity(), locale), photos.origin(found.activity(), locale)));
            case IN_DOUBT -> storePending(userId, conversationId, WORKOUT_PHOTO_CHOICE,
                    WorkoutPhotoPayload.of(found.activity().getId(), read),
                    message(locale, "workout.photo.choice", figures, photos.describe(found.activity(), locale),
                            photos.origin(found.activity(), locale)));
        };
    }

    /** Il nome della fonte come lo legge l'atleta: «Salute», «File .FIT». */
    private String sourceName(String source, Locale locale) {
        String key = "source." + String.valueOf(source).toLowerCase(Locale.ROOT);
        return messages.getMessage(key, null, String.valueOf(source), locale);
    }

    /**
     * Una delle due strade del dubbio: sopra allo scritto a mano, o un allenamento nuovo. Solo sotto la sua domanda viva.
     */
    @Transactional
    public Map<String, Object> chooseWorkout(UUID userId, UUID conversationId, boolean attach) {
        ChatConversation conversation = lockedWithLive(userId, conversationId, WORKOUT_PHOTO_CHOICE, Instant.now());
        if (conversation == null) {
            return Map.of("status", "not_applied", "reason", "no_live_proposal");
        }
        String document = conversation.getPendingActionPayload();
        conversation.clearPendingAction();
        try {
            WorkoutPhotoPayload payload = json.readValue(document, WorkoutPhotoPayload.class);
            return applyWorkoutPhoto(userId, attach ? payload : payload.asNew());
        } catch (JacksonException corrupt) {
            return Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
    }

    /**
     * Scrive la foto: sopra allo scritto a mano o alla seduta dell'app, o nuova. Un dispositivo arrivato fra la domanda
     * e il «sì» vince lo stesso: per un allenamento nuovo si guarda di nuovo, e uno scritto a mano che non è più solo
     * scritto a mano non prende la foto.
     */
    private Map<String, Object> applyWorkoutPhoto(UUID userId, WorkoutPhotoPayload payload) {
        WorkoutFromPhoto.Read read = payload.read();
        if (read == null) {
            return Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
        if (payload.activityId() != null) {
            return photos.attach(userId, payload.activityId(), read)
                    ? Map.of("status", "applied", "action", "workout_attached")
                    : Map.of("status", "not_applied", "reason", "already_recorded");
        }
        if (photos.find(userId, read).where() == WorkoutFromPhoto.Where.ALREADY_RECORDED) {
            return Map.of("status", "not_applied", "reason", "already_recorded");
        }
        photos.create(userId, read, localeFor(userId));
        return Map.of("status", "applied", "action", "workout_saved");
    }

    /**
     * L'allenamento della foto: i numeri letti, e lo scritto a mano su cui vanno, o null per uno nuovo. Il giorno e l'ora
     * come testo, come le date delle altre proposte: il documento si legge con qualunque {@code ObjectMapper}.
     */
    record WorkoutPhotoPayload(UUID activityId, String sport, String day, String start, int durationSeconds,
            BigDecimal km, Integer avgHr, Integer maxHr, Integer cadence, Integer elevationM, Integer kcal,
            Integer avgWatts, Integer maxWatts, List<WorkoutFromPhoto.Lap> laps, app.myono.dto.RunningForm form,
            List<WorkoutFromPhoto.Curve> curves) {

        static WorkoutPhotoPayload of(UUID activityId, WorkoutFromPhoto.Read read) {
            return new WorkoutPhotoPayload(activityId, read.sport().name(), read.day().toString(),
                    read.start() == null ? null : read.start().toString(), read.durationSeconds(), read.km(),
                    read.avgHr(), read.maxHr(), read.cadence(), read.elevationM(), read.kcal(), read.avgWatts(),
                    read.maxWatts(), read.laps(), read.form(), read.curves());
        }

        WorkoutPhotoPayload asNew() {
            return new WorkoutPhotoPayload(null, sport, day, start, durationSeconds, km, avgHr, maxHr, cadence,
                    elevationM, kcal, avgWatts, maxWatts, laps, form, curves);
        }

        /** I numeri come li ha controllati la proposta; null per un documento che non si legge più. */
        WorkoutFromPhoto.Read read() {
            try {
                return new WorkoutFromPhoto.Read(app.myono.model.SportType.valueOf(sport), LocalDate.parse(day),
                        start == null ? null : java.time.LocalTime.parse(start), durationSeconds, km, avgHr, maxHr,
                        cadence, elevationM, kcal, avgWatts, maxWatts, laps, form, curves);
            } catch (RuntimeException unreadable) {
                return null;
            }
        }
    }

    /** La conversazione sotto il lucchetto, se ha ancora viva una domanda di questo tipo; null altrimenti. */
    private ChatConversation lockedWithLive(UUID userId, UUID conversationId, String type, Instant now) {
        ChatConversation conversation = conversations.lockByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Coach action executed outside its athlete conversation"));
        return conversation.hasActivePendingAction(now, CoachPendingActions.LIFETIME)
                && type.equals(conversation.getPendingActionType()) ? conversation : null;
    }

    private static Map<String, Object> rated(String reply) {
        return Map.of("status", "rated", "reply", reply);
    }

    /**
     * La proposta di un dolore in una frase: per quale dolore, e come cambiano le sedute (12/11, Luca, sulla proposta fatta
     * di testa, elenco, «Riepilogo:» e dolore ripetuto tre volte: <i>«Troppo elenco puntato, troppi numeri»</i>).
     */
    private String painSummary(String where, List<PainAdaptation.Row> rows, LocalDate today, Locale locale) {
        return message(locale, "pain.summary.head", where, rowsText(rows, today, locale));
    }

    /**
     * Come cambiano le sedute, in una riga: «Fondo lento di mercoledì a 5 km; Ripetute di venerdì da togliere». Per il
     * dolore e per i DOMS. Fino al 02/11 ogni riga finiva con «Perché:» e la regola; Luca: <i>«all'utente non interessano
     * i tecnicismi e soprattutto li considero segreti industriali»</i>. Dal 12/11 niente elenco e niente data: il giorno
     * della settimana basta, la proposta guarda sette giorni.
     */
    private String rowsText(List<PainAdaptation.Row> rows, LocalDate today, Locale locale) {
        List<String> parts = new ArrayList<>();
        for (PainAdaptation.Row row : rows) {
            PainAdaptation.Planned session = row.session();
            String what = proseLabel(session, locale);
            String day = dayWord(session.day(), today, locale);
            String smaller = row.reduce() == null ? null : row.reduce().km() != null
                    ? message(locale, "pain.summary.km", kmText(row.reduce().km(), locale))
                    : message(locale, "pain.summary.minutes", row.reduce().min());
            parts.add(row.drop() == null
                    ? message(locale, row.easy() ? "pain.summary.rowEasy" : "pain.summary.row", what, day, smaller)
                    : smaller == null ? message(locale, "pain.summary.drop", what, day)
                    : message(locale, "pain.summary.dropOrReduce", what, day, smaller));
        }
        return String.join("; ", parts);
    }

    /**
     * Quello che la proposta non cambia, detto invece di taciuto (06/10): la palestra la cui scheda carica la zona, in coda
     * al paragrafo delle sedute che cambiano (16/11, la carta della chat la disegna come una riga); poi, in un paragrafo solo
     * (12/11), le gare e i test che la caricano, le sedute già corte o già alleggerite, e quelle di cui non si sa
     * abbastanza, ognuna con quello che si è letto - il nome scritto, gli esercizi che non si sono saputi collocare.
     * Vuoto quando non c'è niente di tutto questo.
     */
    private String aroundThePain(PainAdaptation.Week week, LocalDate today, Locale locale) {
        // La palestra sta nel primo paragrafo, accanto alle sedute che cambiano (16/11): in chat la carta della proposta
        // prende il posto di quel paragrafo e la disegna come una riga, «Palestra · più leggera» (ProposalCards). Il resto
        // - quello che non cambia, quello che non si sa - resta prosa, nel paragrafo dopo.
        String gym = week.gymDays().isEmpty() ? ""
                : " " + message(locale, "pain.around.gym", week.gymDays().size(), joined(week.gymDays().stream()
                        .map(day -> dayWord(day, today, locale)).toList(), locale));
        List<String> said = new ArrayList<>();
        for (PainAdaptation.Race race : week.races()) {
            said.add(message(locale, "pain.around.race", race.title(), dayWord(race.day(), today, locale)));
        }
        said.addAll(leftAsTheyAre(week.tooShort(), week.eased(), today, locale));
        boolean askHow = false;
        for (PainAdaptation.Unclear unclear : week.unclear()) {
            String what = unclear.race() != null ? unclear.race().title() : proseLabel(unclear.session(), locale);
            String day = dayWord(unclear.day(), today, locale);
            said.add(unclear.exercises().isEmpty() ? message(locale, unclear.missing().messageKey(), what, day)
                    : message(locale, "pain.around.unplaced", what, day, unplacedText(unclear.exercises(), locale)));
            // Senza misura ha già il suo consiglio; per quello che non si è capito si chiede, una volta sola in fondo.
            askHow |= unclear.missing() != PainAdaptation.Missing.MEASURE || !unclear.exercises().isEmpty();
        }
        if (askHow) {
            said.add(message(locale, "pain.around.tail"));
        }
        return gym + (said.isEmpty() ? "" : "\n\n" + String.join(" ", said));
    }

    /**
     * Le sedute che caricano la zona e restano com'è: troppo corte per ridurle (Luca, 06/10: «dirlo»), o già alleggerite
     * per quanto chiede questa fascia (V146), perché «nessuna seduta carica questa zona» sarebbe falso. Per il dolore e
     * per i DOMS.
     */
    private List<String> leftAsTheyAre(List<PainAdaptation.Planned> tooShort, List<PainAdaptation.Planned> eased,
            LocalDate today, Locale locale) {
        List<String> said = new ArrayList<>();
        if (!tooShort.isEmpty()) {
            said.add(message(locale, "pain.around.short", tooShort.size(), named(tooShort, today, locale)));
        }
        if (!eased.isEmpty()) {
            said.add(message(locale, "pain.around.eased", eased.size(), named(eased, today, locale)));
        }
        return said;
    }

    /** «Lungo di sabato e Ripetute di lunedì». */
    private String named(List<PainAdaptation.Planned> sessions, LocalDate today, Locale locale) {
        return joined(sessions.stream().map(session -> message(locale, "pain.around.session", proseLabel(session, locale),
                dayWord(session.day(), today, locale))).toList(), locale);
    }

    /** «a, b e c». */
    private String joined(List<String> parts, Locale locale) {
        if (parts.size() < 2) {
            return parts.isEmpty() ? "" : parts.get(0);
        }
        return String.join(", ", parts.subList(0, parts.size() - 1)) + message(locale, "pain.around.and")
                + parts.get(parts.size() - 1);
    }

    /** Quanti esercizi che non si sanno collocare la frase nomina al più; gli altri li conta. */
    static final int UNPLACED_NAMED = 4;

    /**
     * «non so cosa caricano Burpee e Rematore con elastico.» (04/11): gli esercizi di una scheda che non si sanno
     * collocare, per nome, al più {@link #UNPLACED_NAMED} e poi quanti altri. Fino ad allora la riga diceva solo «non so
     * cosa carica», e Luca, su una sua scheda di dieci esercizi: <i>«Dovrebbe leggere la scheda e capire cosa tocca,
     * analizza»</i>. Con i nomi l'atleta sa a cosa rispondere.
     */
    private String unplacedText(List<String> names, Locale locale) {
        List<String> shown = names.subList(0, Math.min(UNPLACED_NAMED, names.size()));
        String last = names.size() > UNPLACED_NAMED
                ? message(locale, "pain.unclear.others", names.size() - UNPLACED_NAMED) : shown.get(shown.size() - 1);
        List<String> before = names.size() > UNPLACED_NAMED ? shown : shown.subList(0, shown.size() - 1);
        return names.size() == 1 ? message(locale, "pain.unclear.loadOf", 1, last, "")
                : message(locale, "pain.unclear.loadOf", names.size(), String.join(", ", before), last);
    }

    /**
     * «oggi», «domani», «mercoledì»: un giorno dei sette della proposta, senza la data (12/11, Luca: <i>«troppi numeri»</i>).
     * Nei sette giorni il nome del giorno non è ambiguo; oltre, la data.
     */
    private String dayWord(LocalDate day, LocalDate today, Locale locale) {
        long inDays = java.time.temporal.ChronoUnit.DAYS.between(today, day);
        return inDays == 0 ? message(locale, "pain.day.today") : inDays == 1 ? message(locale, "pain.day.tomorrow")
                : inDays > 1 && inDays < 7 ? day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, locale)
                : dayLabel(day, locale);
    }

    /**
     * Una seduta come la nomina una frase: il nome che l'atleta le ha dato se ce l'ha («Padel», «Test di forza»), se no
     * il tipo («Fondo lento», «Palestra»), senza i km - li dice la proposta quando cambiano.
     */
    private String proseLabel(PainAdaptation.Planned session, Locale locale) {
        if (session.name() != null && !session.name().isBlank()) {
            return message(locale, "pain.around.named", session.name().strip());
        }
        return changeLabel(new WeekRearranger.Session(session.id(), session.sport(), session.kind(), session.day(),
                null, true), locale);
    }

    /** «Polpaccio, lato destro» in testa a una frase. */
    static String capitalized(String text, Locale locale) {
        return text.isEmpty() ? text : text.substring(0, 1).toUpperCase(locale) + text.substring(1);
    }

    /** «polpaccio, lato destro», «collo». */
    private String painLabel(BodyArea area, BodyArea.Side side, Locale locale) {
        return PainAdaptation.label(messages, area, side, locale);
    }

    /**
     * La domanda conservata: la zona e il lato, e se l'atleta ha detto che è gonfio o fa male da fermo.
     *
     * @param seeSomeone gonfio, fa male da fermo, o dopo un colpo
     */
    record PainRatePayload(String area, String side, boolean seeSomeone) {
    }

    /**
     * Le due strade di un dolore forte, già calcolate: toglierle o ridurle; e il dolore (V194, 03/11), null in una proposta
     * conservata prima.
     */
    record PainChoicePayload(List<WeekRearrangementService.Step> drop, List<WeekRearrangementService.Step> reduce,
            ForPain pain, PainCard card) {

        /** Senza la carta della chat: la forma di prima del 16/11. */
        PainChoicePayload(List<WeekRearrangementService.Step> drop, List<WeekRearrangementService.Step> reduce,
                ForPain pain) {
            this(drop, reduce, pain, null);
        }
    }

    /**
     * Quello che la carta di una proposta per un dolore o per i DOMS dice e i passi no (16/11, la carta della vetrina in
     * chat, {@link ProposalCards}): le sedute da fare a ritmo facile e i giorni della palestra che resta com'è e si alleggerisce
     * all'apertura. Scritto da Java quando la proposta nasce, accanto ai passi; null in una proposta conservata prima.
     *
     * @param cause   {@code pain} o {@code doms}: il titolo della carta
     * @param easy    le sedute che la riga dice «ritmo facile» ({@link PainAdaptation.Row#easy})
     * @param gymDays i giorni ISO della palestra che carica la zona ({@link PainAdaptation.Week#gymDays})
     */
    public record PainCard(String cause, List<UUID> easy, List<String> gymDays) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public PainCard {
            easy = easy == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(easy));
            gymDays = gymDays == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(gymDays));
        }

        static PainCard of(String cause, List<PainAdaptation.Row> rows, List<LocalDate> gymDays) {
            return new PainCard(cause, rows.stream().filter(PainAdaptation.Row::easy).map(row -> row.session().id())
                    .toList(), gymDays == null ? List.of() : gymDays.stream().map(LocalDate::toString).toList());
        }
    }

    /**
     * Cosa si conserva fra la proposta e la conferma.
     *
     * @param undo true quando riporta la settimana com'era: applicata, non lascia un altro inverso
     * @param pain il dolore da cui nasce la proposta (V194, 03/11), anche sul suo inverso; null per ogni altra, e in una
     *             proposta conservata prima
     */
    public record RearrangePayload(boolean undo, List<WeekRearrangementService.Step> steps, ForPain pain,
            PainCard card) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public RearrangePayload {
            steps = steps == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(steps));
        }

        /** Senza la carta della chat (16/11): ogni proposta che non nasce da un dolore o dai DOMS, e quelle di prima. */
        public RearrangePayload(boolean undo, List<WeekRearrangementService.Step> steps, ForPain pain) {
            this(undo, steps, pain, null);
        }

        /** Una proposta che non nasce da un dolore. */
        public RearrangePayload(boolean undo, List<WeekRearrangementService.Step> steps) {
            this(undo, steps, null);
        }
    }

    /** La settimana di una proposta che sposta sedute, con le frecce (F6): vuota per ogni altra proposta. */
    public Optional<app.myono.dto.AdaptedWeek> weekOf(UUID userId, CoachPendingActions.Pending proposal, Locale locale) {
        return stepsOf(proposal).flatMap(steps -> adaptedWeeks.getObject().ofSteps(userId, steps, locale));
    }

    /** I passi di una proposta che riorganizza la settimana, per disegnarla (F6): vuoto per ogni altra proposta. */
    public Optional<List<WeekRearrangementService.Step>> stepsOf(CoachPendingActions.Pending proposal) {
        if (proposal == null || !proposal.movesSessions() || proposal.payload() == null) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(json.readValue(proposal.payload(), RearrangePayload.class).steps());
        } catch (JacksonException corrupt) {
            return Optional.empty();
        }
    }

    /**
     * Quante sedute cambia la proposta nata da questo dolore, per la riga del check-up: «Ho una proposta per 2 sedute: la
     * trovi in chat» (Luca, 03/11). Le sedute distinte dei passi - di «Toglile» per le due strade, che le tocca tutte -, e
     * 0 per ogni altra proposta: una di un'altra zona, rimasta aperta, non è quella che il numero ha appena scritto.
     */
    public int sessionsProposedFor(CoachPendingActions.Pending proposal, BodyArea area, BodyArea.Side side) {
        if (proposal == null || proposal.payload() == null) {
            return 0;
        }
        ForPain mine = new ForPain(area, side);
        try {
            List<WeekRearrangementService.Step> steps;
            if (proposal.offersTwoWays()) {
                PainChoicePayload ways = json.readValue(proposal.payload(), PainChoicePayload.class);
                steps = mine.equals(ways.pain()) ? ways.drop() : null;
            } else if (proposal.movesSessions()) {
                RearrangePayload payload = json.readValue(proposal.payload(), RearrangePayload.class);
                steps = mine.equals(payload.pain()) ? payload.steps() : null;
            } else {
                steps = null;
            }
            return steps == null ? 0
                    : (int) steps.stream().map(WeekRearrangementService.Step::sessionId).distinct().count();
        } catch (JacksonException corrupt) {
            return 0;
        }
    }

    /**
     * Il riepilogo che l'atleta conferma: ogni cambiamento su una riga, poi le regole rispettate e
     * quello che resta storto anche così.
     */
    private String rearrangementSummary(WeekRearrangementService.Proposal proposal,
            List<PlanReconciliation.Extension> extensions, boolean handMoved, Locale locale) {
        StringBuilder text = new StringBuilder(proposal.nextWeek() == null
                ? message(locale, "chat.action.summary.rearrangeHead")
                : message(locale, "chat.action.summary.rearrangeHeadNextWeek",
                        fullDay(proposal.nextWeek(), locale)));
        for (WeekRearranger.Change change : proposal.plan().changes()) {
            String what = changeLabel(change.session(), locale);
            String day = dayLabel(change.session().day(), locale);
            text.append("\n- ").append(switch (change.op()) {
                case MOVE -> message(locale, "chat.action.summary.rearrangeMove", what, day,
                        dayLabel(change.to(), locale));
                case SHORTEN -> message(locale, "chat.action.summary.rearrangeShorten", what, day,
                        change.km().stripTrailingZeros().toPlainString());
                case DROP -> message(locale, "chat.action.summary.rearrangeDrop", what, day);
                case CARRY -> message(locale, "chat.action.summary.rearrangeCarry", what, day,
                        fullDay(change.to(), locale));
            });
        }
        // I km persi ripresi sui lenti (la riconciliazione, F1): sono passi della proposta, e si dicono come gli altri.
        for (PlanReconciliation.Extension extension : extensions) {
            text.append("\n- ").append(message(locale, "chat.action.summary.rearrangeExtend",
                    changeLabel(extension.session(), locale), dayLabel(extension.session().day(), locale),
                    extension.km().stripTrailingZeros().toPlainString()));
        }
        if (handMoved) {
            text.append("\n\n").append(message(locale, "chat.action.summary.rearrangeHandMoved"));
        }
        String rules = rulesLine(proposal, locale);
        if (!rules.isEmpty()) {
            text.append("\n\n").append(rules);
        }
        for (WeekRearranger.Compromise broken : proposal.plan().compromises()) {
            text.append("\n").append(message(locale, broken.messageKey()));
        }
        return text.toString();
    }

    /** Le regole con cui si è riorganizzato, dette con da dove vengono: da lui o dallo storico. */
    private String rulesLine(WeekRearrangementService.Proposal proposal, Locale locale) {
        List<String> rules = new ArrayList<>();
        if (proposal.habits().runAndGymApart()) {
            rules.add(message(locale, Boolean.TRUE.equals(proposal.statedApart())
                    ? "chat.action.summary.ruleApartStated" : "chat.action.summary.ruleApartLearned"));
        }
        if (!proposal.habits().never().isEmpty()) {
            rules.add(message(locale, "chat.action.summary.ruleNever",
                    proposal.habits().never().stream().sorted()
                            .map(day -> day.getDisplayName(java.time.format.TextStyle.FULL, locale))
                            .collect(java.util.stream.Collectors.joining(", "))));
        }
        // «Mai due attività uguali di fila», scelto in «Organizza» (M4, 02/11): il calcolo lo teneva, la proposta non lo diceva.
        if (proposal.habits().alikeApart()) {
            rules.add(message(locale, "chat.action.summary.ruleAlikeApart"));
        }
        rules.add(message(locale, "chat.action.summary.ruleHardDays"));
        return message(locale, "chat.action.summary.rulesHead", String.join("; ", rules));
    }

    /** «Ripetute 8 km», «Palestra»: il tipo quando c'è, la disciplina altrimenti. */
    private String changeLabel(WeekRearranger.Session session, Locale locale) {
        String label = session.kind() != null && session.kind() != app.myono.model.SessionKind.REST
                ? message(locale, "programme.kind." + session.kind().messageSuffix())
                : message(locale, "sport." + session.sport().name().toLowerCase(Locale.ROOT));
        return session.km() == null ? label : label + " " + kmText(session.km(), locale) + " km";
    }

    /** «4,5» in italiano e «4.5» in inglese: un numero si scrive come si legge nella lingua dell'atleta. */
    private static String kmText(BigDecimal km, Locale locale) {
        java.text.NumberFormat format = java.text.NumberFormat.getNumberInstance(locale);
        format.setMaximumFractionDigits(2);
        return format.format(km);
    }

    private Map<String, Object> storePending(UUID userId, UUID conversationId, String type,
            Object payload, String summary) {
        return storePending(userId, conversationId, type, payload, summary, false);
    }

    /**
     * La stessa, per una modifica che l'atleta ha chiesto con parole sue (08/12, {@code asked}): sola nel turno si fa alla
     * fine del turno, con «Annulla» sotto ({@link CoachActionTurns#doWhatWasAsked}), e il modello lo sa dalla risposta.
     */
    private Map<String, Object> storePending(UUID userId, UUID conversationId, String type,
            Object payload, String summary, boolean asked) {
        final String document;
        try {
            document = json.writeValueAsString(payload);
        } catch (JacksonException impossible) {
            return Map.of("status", "not_created", "reason", "proposal_serialization_failed");
        }
        CoachPendingActions.Proposed proposed = pending.propose(
                userId, conversationId, type, document, summary, Instant.now(), part -> false, asked);
        if (asked && proposed.stored() && proposed.pending().asked()) {
            return Map.of(
                    "status", "done_at_the_end_of_the_turn",
                    "summary", proposed.pending().summary(),
                    "instruction", "They asked for it: the server applies it when your turn ends and shows it with an"
                            + " Undo button. Do not ask for confirmation; the server writes the reply.");
        }
        return pendingResult(proposed.stored(), proposed.pending());
    }

    private static Map<String, Object> pendingResult(
            boolean stored, CoachPendingActions.Pending action) {
        return Map.of(
                "status", stored ? "confirmation_required" : "pending_proposal_exists",
                "summary", action.summary(),
                "expiresAt", action.expiresAt().toString());
    }

    private static List<SelectedGoal> desiredGoals(
            List<SelectedGoal> current, List<String> requested) {
        if (requested == null) {
            return current;
        }
        Map<AthleteGoal, SelectedGoal> existing = new LinkedHashMap<>();
        current.forEach(goal -> existing.put(goal.goal(), goal));
        Set<AthleteGoal> wanted = new LinkedHashSet<>();
        for (String id : requested) {
            AthleteGoal goal = AthleteGoal.fromId(id);
            if (goal == null) {
                return null;
            }
            wanted.add(goal);
        }
        return wanted.stream().sorted()
                .map(goal -> existing.getOrDefault(goal,
                        new SelectedGoal(goal, null, null, null)))
                .toList();
    }

    private static BigDecimal desiredTarget(BigDecimal current, String requested) {
        if (requested == null || requested.isBlank()
                || "KEEP".equalsIgnoreCase(requested.strip())) {
            return current;
        }
        if ("CLEAR".equalsIgnoreCase(requested.strip())) {
            return null;
        }
        try {
            return app.myono.dto.Decimals.parse(requested);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Invalid target weight", invalid);
        }
    }

    private static List<AthleteDiscipline> desiredDisciplines(
            List<AthleteDiscipline> current, List<DisciplineTarget> changes) {
        if (changes == null) {
            return current;
        }
        Map<SportType, AthleteDiscipline> desired = new LinkedHashMap<>();
        current.forEach(row -> desired.put(row.sport(), row));
        Set<SportType> touched = new LinkedHashSet<>();
        for (DisciplineTarget change : changes) {
            if (change == null) {
                return null;
            }
            SportType sport = declarableSport(change.sport());
            if (sport == null || !touched.add(sport)) {
                return null;
            }
            if (Boolean.FALSE.equals(change.selected())) {
                desired.remove(sport);
                continue;
            }
            if (change.weeklyKm() != null && (change.weeklyKm().signum() < 0
                    || change.weeklyKm().compareTo(MAX_WEEKLY_KM) > 0)) {
                return null;
            }
            if (change.weeklySessions() != null && (change.weeklySessions() < 0
                    || change.weeklySessions() > MAX_WEEKLY_SESSIONS)) {
                return null;
            }
            // Un numero del modello è un dato come un altro: dalla forma assurda, rifiutato prima di
            // ogni conto (S-022).
            if (!app.myono.dto.Decimals.reasonable(change.weeklyKm())) {
                return null;
            }
            AthleteDiscipline before = desired.get(sport);
            BigDecimal weeklyKm = !sport.isDistanceBased() ? null
                    : change.weeklyKm() != null ? change.weeklyKm()
                    : before == null ? null : before.weeklyKm();
            Integer weeklySessions = change.weeklySessions() != null
                    ? change.weeklySessions()
                    : before == null ? null : before.weeklySessions();
            desired.put(sport, new AthleteDiscipline(sport, weeklyKm, weeklySessions));
        }
        // La disciplina che l'app non ha (28/11, V261) non è fra quelle che il coach cambia, e resta com'era: tolta da qui,
        // il «Sì» la cancellava con il resto dell'elenco (DELETE e INSERT di replaceAll), senza che il riepilogo lo dicesse.
        List<AthleteDiscipline> kept = new ArrayList<>(SportType.declarable().stream()
                .map(desired::get).filter(java.util.Objects::nonNull).toList());
        current.stream().filter(row -> row.ownName() != null).forEach(kept::add);
        return kept;
    }

    private static SportType declarableSport(String id) {
        if (id == null) {
            return null;
        }
        return SportType.declarable().stream()
                .filter(sport -> sport.id().equalsIgnoreCase(id.strip())
                        || sport.name().equalsIgnoreCase(id.strip()))
                .findFirst().orElse(null);
    }

    private String goalSummary(GoalPayload payload, Locale locale) {
        String goals = payload.goals().isEmpty()
                ? message(locale, "chat.action.summary.noGoals")
                : payload.goals().stream().map(row -> goalSummary(row, locale))
                        .collect(java.util.stream.Collectors.joining(", "));
        String target = payload.targetWeightKg() == null
                ? message(locale, "chat.action.summary.noTargetWeight")
                : payload.targetWeightKg().stripTrailingZeros().toPlainString() + " kg";
        String disciplines = payload.disciplines().isEmpty()
                ? message(locale, "chat.action.summary.noDisciplines")
                : payload.disciplines().stream()
                        .map(row -> disciplineSummary(row, locale))
                        .collect(java.util.stream.Collectors.joining("; "));
        return message(locale, "chat.action.summary.goals", goals, target, disciplines);
    }

    private String goalSummary(SelectedGoal row, Locale locale) {
        String label = message(locale, "goals.goal." + row.goal().messageSuffix());
        List<String> details = new ArrayList<>();
        if (row.detailText() != null && !row.detailText().isBlank()) {
            details.add(row.detailText().strip());
        }
        if (row.obstacles() != null) {
            details.add(message(locale, "chat.action.summary.obstacles", row.obstacles()));
        }
        if (row.distanceKm() != null) {
            details.add(row.distanceKm() + " km");
        }
        return details.isEmpty() ? label : label + " (" + String.join(", ", details) + ")";
    }

    private String disciplineSummary(AthleteDiscipline row, Locale locale) {
        List<String> targets = new ArrayList<>();
        if (row.weeklySessions() != null) {
            targets.add(message(locale, "chat.action.summary.sessions", row.weeklySessions()));
        }
        if (row.weeklyKm() != null) {
            targets.add(row.weeklyKm().stripTrailingZeros().toPlainString() + " km");
        }
        String sport = row.ownName() != null ? row.ownName()
                : message(locale, "sport." + row.sport().name().toLowerCase(Locale.ROOT));
        return sport + (targets.isEmpty() ? "" : " " + String.join(", ", targets));
    }

    private String gymSummary(List<GymCard> days, Locale locale) {
        StringBuilder detail = new StringBuilder();
        for (int dayIndex = 0; dayIndex < days.size(); dayIndex++) {
            if (dayIndex > 0) {
                detail.append("; ");
            }
            GymCard day = days.get(dayIndex);
            detail.append(day.name()).append(" [");
            for (int exerciseIndex = 0; exerciseIndex < day.exercises().size(); exerciseIndex++) {
                if (exerciseIndex > 0) {
                    detail.append(", ");
                }
                var exercise = day.exercises().get(exerciseIndex);
                detail.append(exercise.name()).append(": ")
                        .append(message(locale, "chat.action.summary.sets",
                                exercise.sets().size()));
                List<String> reps = exercise.sets().stream()
                        .map(set -> set.reps() == null
                                ? message(locale, "chat.action.summary.freeReps")
                                : set.reps())
                        .toList();
                if (!reps.isEmpty()) {
                    detail.append(" (").append(String.join("/", reps)).append(")");
                }
            }
            detail.append(']');
        }
        return message(locale, "chat.action.summary.gym", days.size(), detail);
    }

    private Locale localeFor(UUID userId) {
        return language.of(userId).toLocale();
    }

    /** La frase di un dolore segnato senza proposta, perché il piano non riadatta la settimana da solo (22/11, lotto 6). */
    static final String NOTED_WITHOUT_ADAPTING = "pain.noted.notInThePlan";

    /** Cosa può il piano dell'atleta (22/11, lotto 6); tutto aperto nelle prove che costruiscono la classe a mano. */
    private PlanFeatures features = PlanFeatures.everything();

    @org.springframework.beans.factory.annotation.Autowired
    public void setPlanFeatures(PlanFeatures features) {
        this.features = features;
    }

    /**
     * Se le sedute si alleggeriscono da sole per un dolore o per i DOMS: la settimana che si riadatta da sola, da Pro in su
     * (DECISIONI 2026-11-21 (7)). Il numero del dolore si segna per tutti: è un dato dell'atleta, non una proposta.
     */
    private boolean adapts(UUID userId) {
        return features.allows(userId, PlanFeatures.Feature.ADAPTIVE_WEEK);
    }

    /**
     * La risposta di uno strumento che il piano dell'atleta non ha: il coach dice la frase com'è, e non propone altro al suo
     * posto. Uguale per ogni strumento chiuso, con la funzione e il piano che serve.
     */
    private Map<String, Object> notInThePlan(UUID userId, PlanFeatures.Feature feature) {
        Locale locale = localeFor(userId);
        return Map.of("status", "not_in_plan", "needs", feature.from().name(),
                "say", message(locale, feature.messageKey()),
                "note", "Tell the athlete exactly the sentence in 'say', in the conversation's language, and propose "
                        + "nothing in its place; if it helps, remind them they can rearrange the week by hand with "
                        + "'Riorganizza la settimana' on the home.");
    }

    private String message(Locale locale, String key, Object... arguments) {
        return messages.getMessage(key, arguments, locale);
    }

    private static String normalizeEvidence(String value) {
        return value == null ? "" : value.strip().replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }

    private static String normalizeDecision(String value) {
        // A trailing question mark makes "sì?" a question, not an authorization. Full stops and
        // exclamation marks only change emphasis and may be discarded safely.
        return normalizeEvidence(value).replaceAll("[.!]+$", "").strip();
    }

    static UUID userIdFrom(ToolContext context) {
        Object value = context == null ? null : context.getContext().get(CoachTools.USER_ID_KEY);
        if (!(value instanceof UUID id)) {
            throw new IllegalStateException("Tool executed without an athlete in the context");
        }
        return id;
    }

    static UUID conversationIdFrom(ToolContext context) {
        Object value = context == null ? null : context.getContext().get(CONVERSATION_ID_KEY);
        if (!(value instanceof UUID id)) {
            throw new IllegalStateException("Operational tool executed without a conversation");
        }
        return id;
    }

    private static String currentMessageFrom(ToolContext context) {
        Object value = context == null ? null : context.getContext().get(CoachTools.USER_MESSAGE_KEY);
        if (!(value instanceof String message)) {
            throw new IllegalStateException("Operational tool executed without the current message");
        }
        return message;
    }

    /** Il messaggio dell'atleta di questo turno, o null dove il turno non lo porta. */
    static String currentMessageOrNull(ToolContext context) {
        Object value = context == null ? null : context.getContext().get(CoachTools.USER_MESSAGE_KEY);
        return value instanceof String message ? message : null;
    }

    /** Partial discipline patch used by the model; selected=false removes the discipline. */
    public record DisciplineTarget(
            String sport, BigDecimal weeklyKm, Integer weeklySessions, Boolean selected) {
    }

    /** Immutable, serialisable snapshot applied after confirmation. */
    public record GoalPayload(List<SelectedGoal> goals, BigDecimal targetWeightKg,
            List<AthleteDiscipline> disciplines) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public GoalPayload {
            disciplines = disciplines == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(disciplines));
            goals = goals == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(goals));
        }

        GoalsForm toForm() {
            return GoalsForm.of(goals, targetWeightKg, disciplines);
        }
    }

    /** Exact generated cards, still inert while stored here. */
    public record GymDraftPayload(List<GymCard> days) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public GymDraftPayload {
            days = days == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(days));
        }
    }

    /**
     * One concrete edit to a single current-week session, stored between the proposal and the
     * athlete's confirmation.
     *
     * <p>The day is an ISO string, not a {@code LocalDate}: the payload is serialised with the
     * ambient {@code ObjectMapper}, and a date-as-string survives whether or not the JavaTime module
     * is registered — one less thing the stored proposal depends on.
     *
     * @param op        CANCEL, MOVE or ADD
     * @param sessionId the session being cancelled or moved; null for ADD
     * @param isoDay    the target day (YYYY-MM-DD) for MOVE and ADD; null for CANCEL
     * @param sport     the discipline for ADD; null otherwise
     * @param km        the distance for ADD of a distance sport; null otherwise
     */
    public record WeekSessionEditPayload(String op, UUID sessionId, String isoDay, SportType sport,
            BigDecimal km) {

        /** The target day, or null when there is none (CANCEL) or it is unparseable. */
        LocalDate day() {
            return parseDate(isoDay);
        }
    }

    /**
     * La data proposta, come e' stata congelata al momento della proposta.
     *
     * <p>Il giorno viaggia come stringa ISO e non come {@code LocalDate}: il documento e' JSON, e un
     * tipo che Jackson potrebbe serializzare in tre modi diversi a seconda della configurazione e'
     * un tipo che un giorno si rilegge sbagliato. Una stringa ISO si rilegge in un modo solo.
     */
    public record AthleteEventPayload(String isoDay, EventKind kind, String title, String note, SportType sport) {

        /** Senza sport: le proposte salvate prima del 01/11 (M6), e i tipi che non ne hanno uno. */
        public AthleteEventPayload(String isoDay, EventKind kind, String title, String note) {
            this(isoDay, kind, title, note, null);
        }
    }

    /** L'infortunio proposto, e quello da segnare guarito quando ne aveva già dieci aperti. */
    public record InjuryPayload(String name, String isoStartedOn, String note, UUID healInjuryId, String area,
            String side) {

        /** Un infortunio proposto per nome, senza zona: il coach in chat. */
        public InjuryPayload(String name, String isoStartedOn, String note, UUID healInjuryId) {
            this(name, isoStartedOn, note, healInjuryId, null, null);
        }
    }

    /**
     * Propone di chiudere una delle note dell'atleta, perche' ha detto che non vale piu'.
     *
     * <p>Solo le sue note aperte, e solo quelle che l'atleta ha detto o scritto: un'abitudine («cosa il
     * coach ha capito di te») la chiudono i dati ogni notte, non una frase. Il server mostra la nota per
     * intero e chiede un si', come per ogni altra scrittura (MODELLO §7); al si' {@link #applyNoteClose}
     * scrive {@code resolved_at}, e la nota esce da ogni prompt e va fra le «non piu' vere» della pagina. Dal 23/10
     * non si propone una nota che parla di un'altra parte del corpo rispetto al messaggio, ne' una che l'atleta dice
     * solo in miglioramento ({@link NoteCloseEvidence}); dal 04/11 nemmeno una che nomina anche una zona che l'atleta
     * non ha detto passata: per quella il coach propone di riscriverla ({@link #proposeNoteRewrite}).
     *
     * @param noteId  l'id della nota, com'e' arrivato nel blocco delle note
     * @param because quello che l'atleta ha detto, o null
     */
    public Map<String, Object> proposeNoteClosed(String noteId, String because, ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Locale locale = localeFor(userId);
        UUID id;
        try {
            id = UUID.fromString(noteId == null ? "" : noteId.strip());
        } catch (IllegalArgumentException notAnId) {
            return Map.of("status", "rejected", "reason", "note_id_required");
        }
        var note = memory.listOpen(userId).stream()
                .filter(open -> open.id().equals(id) && !open.isHabit())
                .findFirst().orElse(null);
        if (note == null) {
            return Map.of("status", "rejected", "reason", "not_an_open_note_of_theirs");
        }
        // Le parole di questo turno devono reggere la chiusura di QUESTA nota: il 23/10 «la spalla sta guarendo»
        // ha proposto di chiudere quella sul ginocchio operato (NoteCloseEvidence).
        Optional<String> refused = NoteCloseEvidence.refusal(note.content(), currentMessageOrNull(context));
        if (refused.isPresent()) {
            return Map.of("status", "rejected", "reason", refused.get(),
                    "instruction", switch (refused.get()) {
                        case NoteCloseEvidence.ANOTHER_AREA -> "This note is not about what the athlete just said: do"
                                + " not propose closing it. If another note of theirs is, use that note's id.";
                        // 04/11: «segna il ginocchio guarito» su una nota di spalla e ginocchio chiudeva anche la spalla.
                        case NoteCloseEvidence.PARTLY -> "The note also holds something they did not say has passed:"
                                + " do not close it. Propose proposeNoteRewrite with the note kept in their words"
                                + " minus what passed.";
                        default -> "The athlete says it is improving, not gone: keep the note open, and tell them"
                                + " to say so when it has fully passed.";
                    });
        }
        String why = because == null || because.isBlank() ? null : because.strip();
        var payload = new NotePayload(id, why);
        return storePending(userId, conversationId, NOTE_CLOSE, payload,
                message(locale, "chat.action.summary.noteClose", note.content()));
    }

    /**
     * Propone di cambiare il carico di un esercizio di una scheda, per il sì dell'atleta (31/10): quando l'andamento dice
     * fermo, in calo o in salita, la proposta passa da «Applica» come le altre. Controllato dal server: la scheda è
     * dell'atleta, l'esercizio c'è e ha un carico, il nuovo carico è diverso e al più del {@value #MOST_LOAD_CHANGE_PERCENT}%
     * lontano da quello di oggi.
     */
    public Map<String, Object> proposeLoadChange(String planId, String exerciseName, String kg, ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Locale locale = localeFor(userId);
        UUID id;
        try {
            id = UUID.fromString(planId == null ? "" : planId.strip());
        } catch (IllegalArgumentException notAnId) {
            return Map.of("status", "rejected", "reason", "unknown_schedule");
        }
        var plan = trainingPlans.find(userId, id).orElse(null);
        if (plan == null) {
            return Map.of("status", "rejected", "reason", "unknown_schedule");
        }
        String wanted = exerciseName == null ? "" : exerciseName.strip();
        var exercise = plan.exercises().stream().filter(one -> one.name().equalsIgnoreCase(wanted)).findFirst()
                .orElse(null);
        if (exercise == null) {
            return Map.of("status", "rejected", "reason", "unknown_exercise",
                    "exercises", plan.exercises().stream().map(app.myono.dto.PlanExerciseView::name).toList());
        }
        BigDecimal top = exercise.sets().stream().map(app.myono.dto.PlanSetView::weightKg)
                .filter(java.util.Objects::nonNull).max(BigDecimal::compareTo).orElse(null);
        if (top == null || top.signum() <= 0) {
            return Map.of("status", "rejected", "reason", "no_load_to_change");
        }
        BigDecimal to;
        try {
            // Dalla porta di tutti i decimali (AHugeExponentCostsNothingTest): «1e999999999» scritto dal modello si ferma lì.
            to = app.myono.dto.Decimals.parse(kg == null ? "" : kg.strip());
        } catch (NumberFormatException notANumber) {
            return Map.of("status", "rejected", "reason", "invalid_load");
        }
        double change = Math.abs(to.doubleValue() - top.doubleValue()) / top.doubleValue() * 100;
        if (to.signum() <= 0 || to.compareTo(top) == 0 || change > MOST_LOAD_CHANGE_PERCENT) {
            return Map.of("status", "rejected", "reason", "load_change_out_of_range",
                    "currentTopKg", top, "mostChangePercent", MOST_LOAD_CHANGE_PERCENT);
        }
        var payload = new LoadPayload(id, exercise.id(), top, to);
        java.text.NumberFormat kgIn = java.text.NumberFormat.getNumberInstance(locale);
        kgIn.setMaximumFractionDigits(2);
        return storePending(userId, conversationId, LOAD_CHANGE, payload, message(locale, "chat.action.summary.loadChange",
                exercise.name(), plan.name(), kgIn.format(top), kgIn.format(to)));
    }

    /** Il carico da cambiare, come resta mentre l'atleta decide. */
    public record LoadPayload(UUID planId, UUID exerciseId, BigDecimal fromKg, BigDecimal toKg) {
    }

    /** Cambia il carico, se la scheda e il carico sono ancora quelli della proposta. */
    private Map<String, Object> applyLoadChange(UUID userId, String document) throws JacksonException {
        LoadPayload payload = json.readValue(document, LoadPayload.class);
        return trainingPlans.scaleLoad(userId, payload.planId(), payload.exerciseId(), payload.fromKg(), payload.toKg())
                ? Map.of("status", "applied", "action", "load_changed")
                : Map.of("status", "not_applied", "reason", "schedule_changed");
    }

    /** The note to close, and why, as stored while the athlete decides. */
    public record NotePayload(UUID noteId, String because) {
    }

    /** Chiude la nota proposta, se e' ancora una nota aperta dell'atleta: niente arriva dal turno del si'. */
    private Map<String, Object> applyNoteClose(UUID userId, String document) throws JacksonException {
        NotePayload payload = json.readValue(document, NotePayload.class);
        return memory.closeNote(payload.noteId(), userId, payload.because())
                ? Map.of("status", "applied", "action", "note_closed")
                : Map.of("status", "not_applied", "reason", "note_not_open");
    }

    // ---------- quello che l'atleta fa nell'app, dalla chat (04/11, DA-FARE §54) ----------

    /**
     * Propone di segnare guarito uno degli infortuni aperti dell'atleta, da confermare con un sì: la spunta «Segna
     * guarito» di Storico → Infortuni, con lo stesso servizio ({@link HistoryAndRecordsService#healed}).
     *
     * <p>Nata dalla risposta che ha aperto §54: <i>«Non posso segnare come guarita la voce del ginocchio da qui; chiudila
     * nella sezione Infortuni»</i>. «Guarito» è una frase dell'atleta, mai un giudizio del coach: il messaggio di questo
     * turno deve dirlo passato per le zone dell'infortunio - non «va meglio», non un'altra parte del corpo
     * ({@link #notPassed}) - e il riepilogo cita le sue parole, trovate nel messaggio ({@link #theirWords}).
     *
     * @param injuryId l'id di un infortunio aperto; uno sbagliato, o nessuno, fa tornare quelli aperti con il loro id
     * @param isoDay   il giorno in cui è guarito, YYYY-MM-DD, da quando è cominciato a oggi; vuoto per oggi
     * @param because  le parole del messaggio in cui l'atleta lo dice guarito
     */
    public Map<String, Object> proposeInjuryHealed(String injuryId, String isoDay, String because,
            ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Locale locale = localeFor(userId);
        List<AthleteInjury> open = history.openInjuries(userId);
        UUID id = injuryId == null ? null : parseId(injuryId);
        AthleteInjury injury = open.stream().filter(one -> one.getId().equals(id)).findFirst().orElse(null);
        if (injury == null) {
            return Map.of("status", "rejected", "reason", "injury_not_open",
                    "openInjuries", open.stream().map(one -> Map.of("injuryId", one.getId().toString(),
                            "name", one.getName())).toList());
        }
        LocalDate today = clock.today(userId);
        LocalDate day = isoDay == null || isoDay.isBlank() ? today : parseDate(isoDay);
        if (day == null || day.isAfter(today)) {
            return Map.of("status", "rejected", "reason", "day_not_today_or_earlier");
        }
        if (day.isBefore(injury.getStartedOn())) {
            return Map.of("status", "rejected", "reason", "day_before_it_started",
                    "startedOn", injury.getStartedOn().toString());
        }
        String message = currentMessageOrNull(context);
        Optional<Map<String, Object>> refused = notPassed(injury.zones(), message, because);
        if (refused.isPresent()) {
            return refused.get();
        }
        return storePending(userId, conversationId, INJURY_HEAL, new InjuryHealPayload(id, day.toString()),
                message(locale, "chat.action.summary.injuryHealed", injury.getName(), fullDay(day, locale)) + " "
                        + message(locale, "chat.action.summary.theirWords", theirWords(because, message)));
    }

    /** L'infortunio da segnare guarito, e da quando, come resta mentre l'atleta decide. */
    public record InjuryHealPayload(UUID injuryId, String isoDay) {
    }

    /** Lo segna guarito, se è ancora aperto: fra la proposta e il sì l'atleta può averlo chiuso dalla pagina. */
    private Map<String, Object> applyInjuryHeal(UUID userId, String document) throws JacksonException {
        InjuryHealPayload payload = json.readValue(document, InjuryHealPayload.class);
        LocalDate day = payload.isoDay() == null ? null : parseDate(payload.isoDay());
        if (day == null || payload.injuryId() == null) {
            return Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
        boolean stillOpen = history.openInjuries(userId).stream()
                .anyMatch(open -> open.getId().equals(payload.injuryId()));
        return stillOpen && history.healed(userId, payload.injuryId(), day) == HistoryAndRecordsService.Healing.DONE
                ? Map.of("status", "applied", "action", "injury_healed")
                : Map.of("status", "not_applied", "reason", "injury_not_open");
    }

    /**
     * Propone di togliere un dolore che l'atleta dice passato, da confermare con un sì: la X di «Dolori e infortuni»
     * ({@link #forgetPain}), che rimette le sedute alleggerite o tolte per lui. Le regole sono quelle di
     * {@link #proposeInjuryHealed}: passato detto in questo messaggio, per quella zona, con le sue parole.
     *
     * <p>Un dolore che cambia resta di {@code reportPain}, con il numero dai bottoni; questo è solo «è passato».
     *
     * @param area    la zona, uno dei nomi di {@link BodyArea}
     * @param side    il lato; vuoto quando l'atleta non l'ha detto e quella zona ha un dolore solo
     * @param because le parole del messaggio in cui l'atleta lo dice passato
     */
    public Map<String, Object> proposePainGone(String area, String side, String because, ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Locale locale = localeFor(userId);
        BodyArea where = BodyArea.from(area).orElse(null);
        BodyArea.Side which = BodyArea.Side.from(side).orElse(null);
        List<PainReportRepository.PainReport> open = pains.openFor(userId);
        PainReportRepository.PainReport pain = where == null || which == null ? null : open.stream()
                .filter(one -> one.area() == where && one.side() == which).findFirst()
                // Il lato non detto: l'unico dolore aperto di quella zona, se ce n'è uno solo.
                .or(() -> which == BodyArea.Side.NONE ? onlyOne(open, where) : Optional.empty())
                .orElse(null);
        if (pain == null) {
            return Map.of("status", "rejected", "reason", "pain_not_open",
                    "openPains", open.stream().map(one -> Map.of("area", one.area().name(),
                            "side", one.side().name())).toList());
        }
        String message = currentMessageOrNull(context);
        Optional<Map<String, Object>> refused = notPassed(java.util.EnumSet.of(pain.area()), message, because);
        if (refused.isPresent()) {
            return refused.get();
        }
        return storePending(userId, conversationId, PAIN_GONE,
                new PainGonePayload(pain.area().name(), pain.side().name()),
                message(locale, "chat.action.summary.painGone", capitalized(painLabel(pain.area(), pain.side(), locale),
                        locale)) + " " + message(locale, "chat.action.summary.theirWords", theirWords(because, message)));
    }

    /** L'unico dolore aperto di questa zona, o vuoto quando non ce n'è o ce n'è più d'uno. */
    private static Optional<PainReportRepository.PainReport> onlyOne(List<PainReportRepository.PainReport> open,
            BodyArea area) {
        List<PainReportRepository.PainReport> there = open.stream().filter(one -> one.area() == area).toList();
        return there.size() == 1 ? Optional.of(there.get(0)) : Optional.empty();
    }

    /** Il dolore da togliere, come resta mentre l'atleta decide. */
    public record PainGonePayload(String area, String side) {
    }

    /**
     * Lo toglie come la X della pagina, e le sedute che aveva cambiato tornano: la frase che lo dice viaggia con il
     * risultato ({@code back}), e la chat la scrive sotto «Fatto». Un dolore già andato non toglie niente.
     */
    private Map<String, Object> applyPainGone(UUID userId, String document) throws JacksonException {
        PainGonePayload payload = json.readValue(document, PainGonePayload.class);
        BodyArea area = payload.area() == null ? null : BodyArea.from(payload.area()).orElse(null);
        BodyArea.Side side = payload.side() == null ? null : BodyArea.Side.from(payload.side()).orElse(null);
        if (area == null || side == null) {
            return Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
        if (pains.intensityOf(userId, area, side).isEmpty()) {
            return Map.of("status", "not_applied", "reason", "pain_not_open");
        }
        String back = forgetPain(userId, area, side).map(CoachOperations::asLines).orElse("");
        return Map.of("status", "applied", "action", "pain_forgotten", "back", back);
    }

    /**
     * Propone di riscrivere una nota dell'atleta, da confermare con un sì: «Modifica la nota» della pagina delle note
     * ({@link MemoryService#editNote}), con le stesse regole e lo stesso costo.
     *
     * <p>Il caso di Luca (31/10): una nota con spalla e ginocchio, <i>«Segna te il ginocchio guarito»</i>, e il coach poteva
     * solo chiuderla intera. Ora la chiusura di una nota con una zona che l'atleta non ha detto passata si rifiuta
     * ({@link NoteCloseEvidence#PARTLY}), e il coach propone questa: la nota con quello che resta vero.
     *
     * <p>Il testo nuovo lo scrive il modello, e la nota l'atleta la rilegge e ogni coach la legge: passa da
     * {@link CoachTopicPolicy} come ogni testo libero che il modello scrive per l'atleta, sta nella misura di una nota
     * ({@code TextLimits.MEMORY_NOTE}), non aggiunge parti del corpo che la nota non nominava, e non porta il segnaposto
     * di un farmaco ({@link CoachTopicPolicy#UNNAMED_MEDICINE}) al posto del nome che l'atleta aveva scritto. E come le
     * altre proposte che chiudono qualcosa, nasce da quello che l'atleta ha detto in questo messaggio ({@link #theirWords}).
     *
     * @param noteId  l'id della nota, com'è arrivato nel blocco delle note
     * @param newText la nota intera come diventa
     * @param because le parole del messaggio da cui nasce la modifica
     */
    public Map<String, Object> proposeNoteRewrite(String noteId, String newText, String because,
            ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Locale locale = localeFor(userId);
        UUID id = noteId == null ? null : parseId(noteId);
        var note = id == null ? null : memory.listOpen(userId).stream()
                .filter(open -> open.id().equals(id) && !open.isHabit())
                .findFirst().orElse(null);
        if (note == null) {
            return Map.of("status", "rejected", "reason", "not_an_open_note_of_theirs");
        }
        String text = newText == null ? "" : newText.strip();
        if (text.isEmpty()) {
            return Map.of("status", "rejected", "reason", "text_required",
                    "instruction", "To drop the whole note, use proposeNoteClosed.");
        }
        if (text.length() > MemoryService.MAX_CONTENT_LENGTH) {
            return Map.of("status", "rejected", "reason", "text_too_long", "most", MemoryService.MAX_CONTENT_LENGTH);
        }
        if (text.equals(note.content().strip())) {
            return Map.of("status", "rejected", "reason", "same_text");
        }
        if (text.contains(CoachTopicPolicy.UNNAMED_MEDICINE)) {
            return Map.of("status", "rejected", "reason", "not_allowed",
                    "instruction", "The note names a medicine you cannot read: tell them to correct it on their notes"
                            + " page.");
        }
        if (!BodyArea.namedIn(note.content()).containsAll(BodyArea.namedIn(text))) {
            return Map.of("status", "rejected", "reason", "adds_another_body_area",
                    "instruction", "Keep only what the note already says: never add to it.");
        }
        if (!topicPolicy.passes(text, "athlete note")) {
            return Map.of("status", "rejected", "reason", "not_allowed");
        }
        String message = currentMessageOrNull(context);
        String words = theirWords(because, message);
        if (words == null) {
            return Map.of("status", "rejected", "reason", "their_words_required",
                    "instruction", THEIR_WORDS_INSTRUCTION);
        }
        return storePending(userId, conversationId, NOTE_REWRITE, new NoteRewritePayload(id, note.content(), text),
                // La nota com'è dopo, una volta, e le parole dell'atleta, che dicono che cosa è passato (Davide, 28/11: la nota di
                // prima e quella dopo, intere e quasi uguali, erano un muro di testo per una riga). Le zone che escono non si
                // nominano: «coscia» e «schiena» sono due zone ciascuna, e il lato delle parole può essere di un'altra zona
                // (revisione del 28/11).
                message(locale, "chat.action.summary.noteRewrite", text) + " "
                        + message(locale, "chat.action.summary.theirWords", words));
    }

    /** La nota com'era quando il coach l'ha letta, e come diventa. */
    public record NoteRewritePayload(UUID noteId, String fromText, String toText) {
    }

    /**
     * Sotto il lucchetto della conferma: la nota c'è ancora, aperta e com'era quando il coach l'ha letta - una corretta
     * dalla pagina nel frattempo non si riscrive sopra. Non scrive: torna {@link #AFTER_THE_YES}, e scrive
     * {@link #writeAfterTheYes} dopo il commit.
     */
    private Map<String, Object> checkNoteRewrite(UUID userId, String document) throws JacksonException {
        NoteRewritePayload payload = json.readValue(document, NoteRewritePayload.class);
        boolean asSeen = payload.noteId() != null && memory.listOpen(userId).stream()
                .anyMatch(open -> open.id().equals(payload.noteId()) && !open.isHabit()
                        && open.content().equals(payload.fromText()));
        return asSeen ? Map.of("status", AFTER_THE_YES, "rewrite", payload)
                : Map.of("status", "not_applied", "reason", "note_changed");
    }

    /**
     * La scrittura di un sì che chiama il fornitore, dopo il commit della conferma (04/11): oggi la nota riscritta, che
     * {@link MemoryService#editNote} paga con un embedding e conta fra le interazioni del giorno, come la pagina. La chiama
     * {@link CoachActionTurns} su quello che {@link #confirmPendingChange} ha restituito; ogni altro esito passa com'è.
     */
    public Map<String, Object> writeAfterTheYes(UUID userId, Map<String, Object> confirmed) {
        if (!AFTER_THE_YES.equals(confirmed.get("status"))
                || !(confirmed.get("rewrite") instanceof NoteRewritePayload rewrite)) {
            return confirmed;
        }
        String refused = memory.editNote(userId, rewrite.noteId(), rewrite.toText());
        if (refused != null) {
            return Map.of("status", "not_applied", "reason",
                    MemoryService.NO_SUCH_NOTE.equals(refused) ? "note_not_open" : refused);
        }
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("status", "applied");
        answer.put("action", "note_rewritten");
        if (confirmed.get("summary") != null) {
            answer.put("summary", confirmed.get("summary"));
        }
        return answer;
    }

    /**
     * Propone il risultato di una gara corsa, o la sua correzione, da confermare con un sì: il foglio del risultato
     * ({@link AthleteResultService#record}), con la forma di {@link app.myono.dto.RaceResultForm}.
     *
     * <p>Solo una gara dell'atleta, già corsa (oggi o prima). Quello che il coach non passa resta com'era: la frequenza, il
     * dislivello e la nota del risultato che c'è già - il servizio riscrive ogni colonna, e un campo non mandato
     * cancellava (la regola di S-143). Non sceglie la corsa dell'orologio: quella la sceglie l'atleta nel foglio
     * ({@code RaceRuns}), e qui non c'è. Un test no: il foglio di un test ha le sue alzate, che questo non sa.
     *
     * @param eventId    l'id della gara, da getRecordsAndRaces; uno sbagliato fa tornare le ultime gare con il loro id
     * @param time       il tempo, h:mm:ss o mm:ss
     * @param distanceKm i km, o null per tenere quelli che ci sono
     * @param heartRate  la frequenza media, o null per tenere quella che c'è
     */
    public Map<String, Object> proposeRaceResult(String eventId, String time, String distanceKm, Integer heartRate,
            ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Locale locale = localeFor(userId);
        LocalDate today = clock.today(userId);
        UUID id = eventId == null ? null : parseId(eventId);
        var race = id == null ? null : events.view(userId, id, today)
                .filter(one -> one.kind() == EventKind.RACE && !one.eventOn().isAfter(today)).orElse(null);
        if (race == null) {
            return Map.of("status", "rejected", "reason", "not_a_race_they_ran",
                    "pastRaces", events.pastRaces(userId, 0, HistoryAndRecordsService.A_PAGE).stream()
                            .filter(one -> one.kind() == EventKind.RACE)
                            .map(one -> Map.of("eventId", one.id().toString(), "date", one.eventOn().toString(),
                                    "title", one.title())).toList());
        }
        java.util.regex.Matcher typed = A_RACE_TIME.matcher(time == null ? "" : time.strip());
        if (!typed.matches()) {
            return Map.of("status", "rejected", "reason", "time_unreadable", "instruction", "Pass it as h:mm:ss.");
        }
        app.myono.dto.ResultView seen = results.byEvent(userId, List.of(id)).get(id);
        String km = distanceKm == null || distanceKm.isBlank() ? (seen == null || seen.distanceKm() == null ? null
                : seen.distanceKm().toPlainString()) : distanceKm.strip();
        String bpm = heartRate != null ? heartRate.toString()
                : seen == null || seen.averageHeartRate() == null ? null : seen.averageHeartRate().toString();
        var payload = new RaceResultPayload(id, typed.group(1), typed.group(2), typed.group(3), km, bpm,
                seen == null || seen.elevationMetres() == null ? null : seen.elevationMetres().toPlainString(),
                seen == null ? null : seen.note(), String.valueOf(seen));
        app.myono.dto.RaceResultForm form = payload.form();
        if (!form.readable() || form.durationSeconds() == null) {
            return Map.of("status", "rejected", "reason", "result_unreadable",
                    "instruction", "Time as h:mm:ss, km from 0 to 1000, heart rate from 30 to 250.");
        }
        String written = Durations.asWritten(form.durationSeconds());
        String what = form.distanceMetres() == null ? written
                : written + ", " + kmText(form.distanceMetres().movePointLeft(3), locale) + " km";
        String summary = seen == null || seen.durationAsWritten() == null
                ? message(locale, "chat.action.summary.raceResult", race.title(), fullDay(race.eventOn(), locale), what)
                : message(locale, "chat.action.summary.raceResultFix", race.title(), fullDay(race.eventOn(), locale),
                        seen.durationAsWritten(), what);
        return storePending(userId, conversationId, RACE_RESULT, payload, summary);
    }

    /** «1:42:07», «42:07»: le ore se ci sono, i minuti e i secondi sempre. */
    private static final java.util.regex.Pattern A_RACE_TIME =
            java.util.regex.Pattern.compile("(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})");

    /**
     * Il risultato come il foglio lo manda, campo per campo, e il risultato che c'era quando il coach l'ha letto
     * ({@code seen}, «null» se non c'era): al sì una correzione fatta dalla pagina nel frattempo non si riscrive.
     */
    public record RaceResultPayload(UUID eventId, String hours, String minutes, String seconds, String distanceKm,
            String heartRate, String elevation, String note, String seen) {

        app.myono.dto.RaceResultForm form() {
            return new app.myono.dto.RaceResultForm(hours, minutes, seconds, distanceKm, heartRate, elevation, note);
        }
    }

    /** Lo scrive, se la gara c'è ancora e il suo risultato è quello che il coach aveva letto. */
    private Map<String, Object> applyRaceResult(UUID userId, String document) throws JacksonException {
        RaceResultPayload payload = json.readValue(document, RaceResultPayload.class);
        if (payload.eventId() == null) {
            return Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
        boolean stillARace = events.view(userId, payload.eventId(), clock.today(userId))
                .filter(one -> one.kind() == EventKind.RACE).isPresent();
        String now = String.valueOf(results.byEvent(userId, List.of(payload.eventId())).get(payload.eventId()));
        if (!stillARace || !now.equals(payload.seen())) {
            return Map.of("status", "not_applied", "reason", "result_changed");
        }
        return switch (results.record(userId, payload.eventId(), payload.form())) {
            case WRITTEN -> Map.of("status", "applied", "action", "race_result_recorded");
            case NOT_FOUND -> Map.of("status", "not_applied", "reason", "result_changed");
            case UNREADABLE -> Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        };
    }

    /**
     * Propone la pesata di oggi, da confermare con un sì: «Pesati» della pagina del peso ({@link WeightLogService#record}),
     * che scrive solo oggi e sostituisce quella di oggi se c'è. Il numero ha la forma del campo
     * ({@link app.myono.dto.BodyWeightField}) e la sua scala, e deve stare nel messaggio di questo turno, in cifre: un peso
     * lo scrive l'atleta, non il modello.
     *
     * @param kg i chili, «72,5» o «72.5»
     */
    public Map<String, Object> proposeWeighIn(String kg, ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Locale locale = localeFor(userId);
        BigDecimal weight = app.myono.dto.BodyWeightField.parse(kg);
        if (weight == null) {
            return Map.of("status", "rejected", "reason", "weight_unreadable", "instruction", "Pass kilograms, e.g. 72.5");
        }
        if (weight.compareTo(app.myono.model.WeightEntry.MIN_KG) < 0
                || weight.compareTo(app.myono.model.WeightEntry.MAX_KG) > 0) {
            return Map.of("status", "rejected", "reason", "weight_out_of_range",
                    "min", app.myono.model.WeightEntry.MIN_KG, "max", app.myono.model.WeightEntry.MAX_KG);
        }
        String plain = weight.stripTrailingZeros().toPlainString();
        if (!saidInFigures(weight, currentMessageOrNull(context))) {
            return Map.of("status", "rejected", "reason", "weight_not_in_their_message",
                    "instruction", "Only a weight the athlete wrote in this message, in figures.");
        }
        LocalDate today = clock.today(userId);
        String summary = message(locale, "chat.action.summary.weighIn", fullDay(today, locale), kmText(weight, locale));
        BigDecimal before = weights.readingsOnChart(userId).stream()
                .filter(entry -> today.equals(entry.getWeighedOn())).map(app.myono.model.WeightEntry::getWeightKg)
                .findFirst().orElse(null);
        if (before != null) {
            summary += " " + message(locale, "chat.action.summary.weighInReplaces", kmText(before, locale));
        }
        return storePending(userId, conversationId, WEIGH_IN, new WeighInPayload(plain, today.toString()), summary);
    }

    /** Un numero del messaggio, con la virgola o il punto: «72,5», «72.50», «72». */
    private static final java.util.regex.Pattern A_FIGURE = java.util.regex.Pattern.compile("\\d{1,3}(?:[.,]\\d{1,2})?");

    /** Se il messaggio scrive questo peso in cifre: «peso 72,5 stamattina» sì, «settantadue» e un altro numero no. */
    static boolean saidInFigures(BigDecimal weight, String message) {
        if (message == null) {
            return false;
        }
        return A_FIGURE.matcher(message).results()
                .map(figure -> app.myono.dto.Decimals.parse(figure.group()))
                .anyMatch(figure -> figure.compareTo(weight) == 0);
    }

    /** I chili e il giorno della proposta: al sì del giorno dopo la pesata non va su un altro giorno. */
    public record WeighInPayload(String kg, String isoDay) {
    }

    /** La scrive, se è ancora il giorno della proposta. */
    private Map<String, Object> applyWeighIn(UUID userId, String document) throws JacksonException {
        WeighInPayload payload = json.readValue(document, WeighInPayload.class);
        BigDecimal weight = app.myono.dto.BodyWeightField.parse(payload.kg());
        if (weight == null || !clock.today(userId).toString().equals(payload.isoDay())) {
            return Map.of("status", "not_applied", "reason", "day_changed");
        }
        String refused = weights.record(userId, weight);
        return refused == null ? Map.of("status", "applied", "action", "weight_recorded")
                : Map.of("status", "not_applied", "reason", refused);
    }

    /** Cosa dice il modello quando le parole citate non sono nel messaggio. */
    private static final String THEIR_WORDS_INSTRUCTION = "Pass as because the few words of THIS message in which"
            + " they say it, copied exactly.";

    /**
     * Perché non proporre di chiudere quello che ha queste zone, o vuoto: il messaggio di questo turno lo deve dire
     * passato ({@link NoteCloseEvidence}), e le parole citate devono stare lì ({@link #theirWords}). Per un infortunio e
     * un dolore, dove «guarito» è dell'atleta.
     */
    private static Optional<Map<String, Object>> notPassed(Set<BodyArea> zones, String message, String because) {
        String reason = NoteCloseEvidence.refusal(zones, message)
                .orElse(NoteCloseEvidence.saysItPassed(zones, message) ? null : NoteCloseEvidence.NOT_SAID);
        if (reason != null) {
            return Optional.of(Map.of("status", "rejected", "reason", reason, "instruction", switch (reason) {
                case NoteCloseEvidence.ANOTHER_AREA -> "They did not talk about this part of the body in this message:"
                        + " do not propose it.";
                case NoteCloseEvidence.PARTLY -> "They said only part of it has passed: keep it as it is.";
                case NoteCloseEvidence.STILL_HEALING -> "They say it is improving or still hurts, not that it has"
                        + " passed: keep it, and tell them to say so when it has.";
                default -> "Only when they say in this message that it has healed or passed: ask them, never decide"
                        + " it yourself.";
            }));
        }
        if (theirWords(because, message) == null) {
            return Optional.of(Map.of("status", "rejected", "reason", "their_words_required",
                    "instruction", THEIR_WORDS_INSTRUCTION));
        }
        return Optional.empty();
    }

    /**
     * Se una modifica l'ha chiesta l'atleta (08/12): le parole citate stanno nel messaggio scritto di questo turno
     * ({@link #theirWords}), e il turno non è detto a voce ({@link CoachTools#SPOKEN_KEY}: il microfono si riapre da solo, e una
     * parola sentita non decide niente). E le parole chiedono davvero (revisione del 08/12): almeno due, con un verbo che chiede
     * una modifica ({@link #ASKING}), e senza una negazione davanti - «non spostare la corsa» citato come «spostare la corsa»
     * sarebbe stato una richiesta. Il modello sceglie le parole, Java le controlla; nel dubbio la modifica aspetta «Confermo»,
     * che è il modo sicuro di sbagliare.
     */
    static boolean asked(String askedWith, ToolContext context) {
        boolean spoken = context != null && Boolean.TRUE.equals(context.getContext().get(CoachTools.SPOKEN_KEY));
        String message = currentMessageOrNull(context);
        String quoted = spoken ? null : theirWords(askedWith, message);
        if (quoted == null) {
            return false;
        }
        List<String> words = wordsOf(quoted);
        if (words.size() < 2 || NEGATIONS.contains(words.get(0))
                || words.stream().noneMatch(word -> ASKING.stream().anyMatch(word::startsWith))) {
            return false;
        }
        String said = String.join(" ", wordsOf(message));
        int at = said.indexOf(String.join(" ", words));
        List<String> before = at <= 0 ? List.of() : wordsOf(said.substring(0, at));
        // «non», «mai», «don't» subito prima, o a due parole («non me la spostare»).
        return before.stream().skip(Math.max(0, before.size() - 3L)).noneMatch(NEGATIONS::contains);
    }

    /**
     * Gli inizi dei verbi con cui si chiede di spostare, togliere o aggiungere una seduta, in italiano e in inglese. Un verbo
     * che manca fa chiedere «Confermo»: l'elenco si allunga quando una richiesta vera resta una domanda.
     */
    static final List<String> ASKING = List.of("spost", "togl", "lev", "aggiung", "mett", "salt", "annull", "cancell", "rimand",
            "anticip", "inser", "sostitu", "cambi", "fai", "fammi", "move", "cancel", "add", "skip", "put", "drop", "remove",
            "schedul", "postpon", "push", "swap", "delet");

    /** Le parole che negano quello che segue. */
    private static final java.util.Set<String> NEGATIONS = java.util.Set.of("non", "no", "mai", "not", "never", "dont",
            "don", "nope");

    private static List<String> wordsOf(String text) {
        String plain = BodyArea.plain(normalizeEvidence(text)).replace("'", "").replace("\u2019", "");
        return java.util.Arrays.stream(plain.split("[^\\p{L}\\p{N}]+")).filter(word -> !word.isEmpty()).toList();
    }

    /**
     * Le parole dell'atleta che il modello cita, se stanno davvero nel messaggio di questo turno, o null. Un riepilogo
     * che dice «hai detto» mostra le sue parole e non una parafrasi del modello: confrontate senza maiuscole, accenti e
     * spazi doppi, senza le virgolette ai bordi, e al più {@value #THEIR_WORDS} lettere.
     */
    static String theirWords(String because, String message) {
        if (because == null || message == null) {
            return null;
        }
        String quoted = because.strip().replaceAll("^[\"«“'‘]+|[\"»”'’.!]+$", "").strip();
        if (quoted.isEmpty() || quoted.length() > THEIR_WORDS) {
            return null;
        }
        return BodyArea.plain(normalizeEvidence(message)).contains(BodyArea.plain(normalizeEvidence(quoted)))
                ? quoted : null;
    }

    /**
     * Segna guarito da oggi quello che l'atleta ha indicato, se c'era, e scrive il nuovo. Tutto
     * ricontrollato adesso: fra la proposta e il sì l'atleta può averne aggiunti dalla pagina. Un infortunio nato da un
     * dolore toglie la riga del dolore, e le sue sedute alleggerite tornano quando l'infortunio guarisce
     * ({@link #onInjuryHealed}).
     */
    private Map<String, Object> applyInjury(UUID userId, String document) throws JacksonException {
        InjuryPayload payload = json.readValue(document, InjuryPayload.class);
        LocalDate since = payload.isoStartedOn() == null ? null : parseDate(payload.isoStartedOn());
        if (since == null) {
            return Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
        if (payload.healInjuryId() != null) {
            boolean stillOpen = history.openInjuries(userId).stream()
                    .anyMatch(open -> open.getId().equals(payload.healInjuryId()));
            if (!stillOpen || history.healed(userId, payload.healInjuryId(), clock.today(userId))
                    != HistoryAndRecordsService.Healing.DONE) {
                return Map.of("status", "not_applied", "reason", "injury_not_open");
            }
        } else if (!history.hasRoomForAnOpenInjury(userId)) {
            return Map.of("status", "not_applied", "reason", "too_many_open_injuries");
        }
        // Un dolore di sette giorni (lotto 3, 06/10): l'infortunio prende la zona e il lato, e la riga del dolore se ne
        // va - il consiglio in palestra lo porta l'infortunio da qui in poi (Luca, L1). Le sedute alleggerite o tolte per
        // il dolore restano così, con il suo nome, che è la zona e il lato dell'infortunio: non passano da
        // restoreAfterPain qui, perché un infortunio non è un dolore passato, e tornano quando l'infortunio guarisce o si
        // toglie (04/11, onInjuryHealed). Fino ad allora non le rimetteva più nessuno.
        BodyArea area = payload.area() == null ? null : BodyArea.from(payload.area()).orElse(null);
        BodyArea.Side side = payload.side() == null ? null : BodyArea.Side.from(payload.side()).orElse(null);
        if (history.hurt(userId, payload.name(), since, payload.note(), area, side).isEmpty()) {
            return Map.of("status", "not_applied", "reason", "too_many_open_injuries");
        }
        if (area != null && side != null) {
            pains.forget(userId, area, side);
        }
        return Map.of("status", "applied", "action", "injury_created");
    }

    /** Scrive la data proposta, e solo quella: nessun campo arriva dal turno che conferma. */
    private Map<String, Object> applyAthleteEvent(UUID userId, String document)
            throws JacksonException {
        AthleteEventPayload payload = json.readValue(document, AthleteEventPayload.class);
        LocalDate day = payload.isoDay() == null ? null : parseDate(payload.isoDay());
        if (day == null) {
            return Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
        // Lo sport che l'atleta ha visto nel riassunto (M6, 01/11), e solo quello. Fino al 01/11 la data si scriveva
        // senza: una disciplina indovinata dal modello sarebbe finita nella striscia come un fatto, e una gara senza sport
        // valeva come una corsa. Ora il coach la chiede, e il riassunto la mostra prima del sì.
        // Con l'id (04/11): sotto «Fatto» la chat mette il bottone che apre il foglio di questa data, per correggerla.
        return events.add(userId, day, payload.kind(), payload.title(), payload.note(), payload.sport())
                .<Map<String, Object>>map(id -> Map.of("status", "applied", "action", "event_created", "eventId", id))
                .orElse(Map.of("status", "not_applied", "reason", "invalid_stored_proposal"));
    }

    /** The one session with this id in a list, or null. */
    private static PlannedSessionView find(List<PlannedSessionView> sessions, UUID id) {
        return sessions.stream().filter(s -> s.id().equals(id)).findFirst().orElse(null);
    }

    /** Whether two days fall in the same Monday-to-Sunday week. */
    private static boolean sameWeek(LocalDate one, LocalDate other) {
        return TrainingWeek.containing(one).equals(TrainingWeek.containing(other));
    }

    /** One of the plannable disciplines named by the model, or null when it named something else. */
    private static SportType plannableSport(String raw) {
        if (raw == null) {
            return null;
        }
        SportType type;
        try {
            type = SportType.valueOf(raw.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException notAnEnum) {
            type = SportType.normalize(raw);
        }
        return SportType.plannable().contains(type) ? type : null;
    }

    /** Distance kept only for a distance sport, at one decimal; null for the gym. */
    private static BigDecimal distanceFor(SportType type, String km) {
        if (!type.isDistanceBased() || km == null || km.isBlank()) {
            return null;
        }
        try {
            BigDecimal value = app.myono.dto.Decimals.parse(km);
            return value.signum() > 0 ? value.setScale(1, java.math.RoundingMode.HALF_UP) : null;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    private static UUID parseId(String raw) {
        try {
            return UUID.fromString(raw.strip());
        } catch (RuntimeException notAnId) {
            return null;
        }
    }

    private static LocalDate parseDate(String raw) {
        try {
            return LocalDate.parse(raw.strip());
        } catch (RuntimeException notADate) {
            return null;
        }
    }

    private String cancelSummary(PlannedSessionView session, Locale locale) {
        return message(locale, "chat.action.summary.sessionCancel",
                sessionLabel(session, locale), dayLabel(session.plannedOn(), locale));
    }

    private String moveSummary(PlannedSessionView session, LocalDate to, Locale locale) {
        return message(locale, "chat.action.summary.sessionMove",
                sessionLabel(session, locale), dayLabel(session.plannedOn(), locale),
                dayLabel(to, locale));
    }

    private String addSummary(SportType sport, LocalDate day, BigDecimal km, Locale locale) {
        String label = message(locale, "sport." + sport.name().toLowerCase(Locale.ROOT));
        String withKm = km == null ? label
                : label + " " + km.stripTrailingZeros().toPlainString() + " km";
        return message(locale, "chat.action.summary.sessionAdd", withKm, dayLabel(day, locale));
    }

    /**
     * <i>"Segnare Gara «Mezza di Verona» per domenica 12 ottobre 2026."</i>
     *
     * <p>La data per esteso e non il solo giorno della settimana come per le sedute: quelle stanno
     * dentro questa settimana e "giovedi'" basta, un evento puo' essere fra cinque mesi e "domenica"
     * non direbbe quale.
     */
    private String eventSummary(EventKind kind, LocalDate day, String title, String note, SportType sport,
            Locale locale) {
        String summary = message(locale, "chat.action.summary.eventCreate",
                message(locale, "event.kind." + kind.messageSuffix()), title, fullDay(day, locale));
        if (sport != null) {
            summary += " " + message(locale, "chat.action.summary.eventSport",
                    message(locale, "sport." + sport.name().toLowerCase(Locale.ROOT)));
        }
        return note == null ? summary
                : summary + " " + message(locale, "chat.action.summary.eventNote", note);
    }

    /** "12 ottobre 2026", nella lingua dell'atleta e senza un formato scritto a mano. */
    static String fullDay(LocalDate day, Locale locale) {
        return day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale));
    }

    /** "Corsa 8 km" / "Palestra" — the discipline and its distance when it has one. */
    private String sessionLabel(PlannedSessionView session, Locale locale) {
        String label = message(locale, "sport." + session.sport().name().toLowerCase(Locale.ROOT));
        return session.distanceKm() == null ? label
                : label + " " + session.distanceKm().stripTrailingZeros().toPlainString() + " km";
    }

    /**
     * «mercoledì 07/10»: un giorno della settimana con la sua data, come la regola dei giorni chiede anche al
     * modello (05/10, DECISIONI 2026-10-05 (26)). In una proposta che tocca due settimane «mercoledì» non diceva quale.
     */
    static String dayLabel(LocalDate day, Locale locale) {
        return day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, locale) + " "
                + day.format(DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT));
    }

    enum PendingDecision {
        CONFIRM,
        CANCEL,
        NONE
    }
}
