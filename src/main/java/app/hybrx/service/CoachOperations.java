package app.hybrx.service;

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

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.GoalsForm;
import app.hybrx.dto.NutritionDay;
import app.hybrx.dto.OpenSessions;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.dto.WrittenDiet;
import app.hybrx.model.BodyArea;
import app.hybrx.repository.PainReportRepository;
import app.hybrx.repository.PlannedSessionEaseRepository.ForPain;
import app.hybrx.model.AthleteInjury;
import app.hybrx.model.AthleteGoal;
import app.hybrx.model.ChatConversation;
import app.hybrx.model.EventKind;
import app.hybrx.model.SportType;
import app.hybrx.repository.ChatRepository;
import app.hybrx.repository.UserGoalRepository.SelectedGoal;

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
     * con cui Hybrx la calcola. Era «Say which rule stops it», e la riga delle regole che gli arriva ha anche quelle di
     * Hybrx: le logiche del coach restano dentro (Luca, 02/11; {@link SecureCoachPrompt#HOW_HYBRX_DECIDES}).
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
    private static final String WEEK_SESSION_EDIT = "WEEK_SESSION_EDIT";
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

    /** Un infortunio nuovo, e quello da segnare guarito quando ne ha già dieci aperti. */
    private static final String INJURY_CREATE = "INJURY_CREATE";
    /**
     * Chiudere una nota dell'atleta che non vale piu'. Fino al 03/10 il coach chiedeva a 56 giorni se un
     * dolore era passato e, al «no, e' passato», poteva solo mandare l'atleta alla pagina delle note: le
     * colonne di V52 non le scriveva nessuno, e la domanda tornava la settimana dopo (lotto B6).
     */
    private static final String NOTE_CLOSE = "NOTE_CLOSE";
    private static final String LOAD_CHANGE = "LOAD_CHANGE";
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
            "si procedi", "sì procedi", "confermo le modifiche");
    private static final Set<String> NEGATIVE = Set.of(
            "no", "annulla", "non procedere", "lascia stare", "rifiuto",
            "cancel", "do not proceed", "don't proceed", "no thanks");

    private static final BigDecimal MAX_WEEKLY_KM = new BigDecimal("2000");
    private static final int MAX_WEEKLY_SESSIONS = app.hybrx.dto.DisciplineChoice.MAX_WEEKLY_SESSIONS;

    private final ChatRepository conversations;
    private final CoachPendingActions pending;
    private final UserService users;
    private final ObjectProvider<NutritionService> nutrition;
    private final DietPlanStore diets;
    private final PlannedSessionService planned;
    private final TrainingPlanService trainingPlans;
    private final ObjectProvider<GymPlanWriter> gymWriters;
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

    /**
     * AI-backed collaborators are lazy providers to avoid configuration cycles: the tool catalogue
     * constructs the tool-enabled ChatClient, while meal estimation and the gym writer use the
     * no-tools client. They are resolved only after startup, when the corresponding tool is called.
     */
    public CoachOperations(ChatRepository conversations, CoachPendingActions pending,
            UserService users, ObjectProvider<NutritionService> nutrition, DietPlanStore diets,
            PlannedSessionService planned, TrainingPlanService trainingPlans,
            ObjectProvider<GymPlanWriter> gymWriters, ObjectMapper json,
            AthleteLanguage language, MessageSource messages, AthleteClock clock,
            AthleteEventService events, WeekRearrangementService rearrangements,
            CoachTopicPolicy topicPolicy, HistoryAndRecordsService history, MemoryService memory,
            PainReportRepository pains, WorkoutFromPhoto photos, ObjectProvider<AdaptedWeekService> adaptedWeeks,
            ObjectProvider<ScheduledSessions> scheduled) {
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
        this.gymWriters = gymWriters;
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
                .map(app.hybrx.dto.PlannedSessionView::planId).filter(java.util.Objects::nonNull)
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
            // I giorni senza allenamento stanno negli orari dal 29/10, settimana per settimana: li legge già LifestyleHours.
            habits.put("offerThem", "They missed at least 3 of the last 6 sessions on those days."
                    + " Offer, once, to mark them as rest days in their hours, on the Lifestyle and hours page"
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
    public Map<String, Object> proposeGymPlans(int days, ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Instant now = Instant.now();
        var already = pending.current(userId, conversationId, now);
        if (already.isPresent()) {
            return pendingResult(false, already.get());
        }

        GymPlanWriter.Draft draft = gymWriters.getObject().draft(userId, days);
        if (draft.failed()) {
            return Map.of("status", "not_created", "reason", draft.errorKey());
        }
        GymDraftPayload payload = new GymDraftPayload(draft.days());
        return storePending(userId, conversationId, GYM_PLAN_CREATE, payload,
                gymSummary(draft.days(), localeFor(userId)));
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
     * @param action CANCEL (skip a session), MOVE (to another day of its week) or ADD (a new one)
     * @param sessionId the id from getPlannedTraining, for CANCEL and MOVE
     * @param isoDate YYYY-MM-DD from today to the Sunday of next week, for MOVE and ADD
     * @param sport one of SportType.plannable() (RUNNING, TRAIL, WALKING, STRENGTH, HIKING, SWIMMING, HYROX, OCR or CROSSFIT), for ADD
     * @param km distance for ADD of a distance sport, or null
     */
    public Map<String, Object> proposePlannedSessionChange(String action, String sessionId,
            String isoDate, String sport, String km, ToolContext context) {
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
                var payload = new WeekSessionEditPayload("CANCEL", id, null, null, null);
                return storePending(userId, conversationId, WEEK_SESSION_EDIT, payload,
                        cancelSummary(target, locale));
            }
            case "MOVE" -> {
                UUID id = parseId(sessionId);
                LocalDate day = parseDate(isoDate);
                PlannedSessionView target = id == null ? null : find(changeable, id);
                if (target == null) {
                    return Map.of("status", "rejected", "reason", "session_not_this_week_or_next");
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
                // Il giorno ha gia' una seduta: una mossa sola la metterebbe sopra, ed e' il difetto
                // riportato - le ripetute sopra la palestra del giovedi'. Si rimanda allo strumento
                // che riorganizza la settimana intera, con questa seduta fissata su quel giorno.
                boolean taken = changeable.stream().anyMatch(other -> !other.id().equals(id)
                        && other.isOpen() && other.plannedOn().equals(day));
                if (taken) {
                    return Map.of("status", "rejected",
                            "reason", "day_already_has_a_session",
                            "instead", "call proposeWeekRearrangement with pinnedSessionId=" + id
                                    + " and pinnedDate=" + day + ", plus the days they cannot train");
                }
                var payload = new WeekSessionEditPayload("MOVE", id, day.toString(), null, null);
                return storePending(userId, conversationId, WEEK_SESSION_EDIT, payload,
                        moveSummary(target, day, locale));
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
                BigDecimal distance = distanceFor(type, km);
                var payload = new WeekSessionEditPayload("ADD", null, day.toString(), type, distance);
                return storePending(userId, conversationId, WEEK_SESSION_EDIT, payload,
                        addSummary(type, day, distance, locale));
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
            result = switch (conversation.getPendingActionType()) {
                case GOALS_UPDATE -> applyGoals(userId, conversation.getPendingActionPayload());
                case GYM_PLAN_CREATE -> applyGymPlans(userId, conversation.getPendingActionPayload());
                case WEEK_SESSION_EDIT ->
                    applyWeekSessionEdit(userId, conversation.getPendingActionPayload());
                case EVENT_CREATE ->
                    applyAthleteEvent(userId, conversation.getPendingActionPayload());
                case INJURY_CREATE -> applyInjury(userId, conversation.getPendingActionPayload());
                case NOTE_CLOSE -> applyNoteClose(userId, conversation.getPendingActionPayload());
                case LOAD_CHANGE -> applyLoadChange(userId, conversation.getPendingActionPayload());
                case WORKOUT_PHOTO -> applyWorkoutPhoto(userId,
                        json.readValue(conversation.getPendingActionPayload(), WorkoutPhotoPayload.class));
                case WEEK_REARRANGE ->
                    applyRearrangement(userId, conversation, conversation.getPendingActionPayload(),
                            now);
                default -> Map.of("status", "not_applied", "reason", "unknown_action");
            };
        } catch (JacksonException corrupt) {
            result = Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
        conversation.clearPendingAction();
        if (!"applied".equals(result.get("status"))) {
            return result;
        }
        Map<String, Object> answer = new LinkedHashMap<>(result);
        answer.put("summary", summary);
        return answer;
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
        conversation.clearPendingAction();
        return Map.of("status", existed ? "cancelled" : "nothing_to_cancel");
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
                app.hybrx.dto.AthleteDiscipline.Asked.NOTHING);
        return writeRefusal == null
                ? Map.of("status", "applied", "action", "goals_updated")
                : Map.of("status", "not_applied", "reason", writeRefusal);
    }

    private Map<String, Object> applyGymPlans(UUID userId, String document)
            throws JacksonException {
        GymDraftPayload payload = json.readValue(document, GymDraftPayload.class);
        GymPlanWriter.Written written = gymWriters.getObject().applyDraft(userId, payload.days());
        return written.failed()
                ? Map.of("status", "not_applied", "reason", written.errorKey())
                : Map.of("status", "applied", "action", "gym_plans_created",
                        "plans", written.days(), "exercises", written.exercises());
    }

    /**
     * Applies the one pending single-session edit, re-checking the window at the last moment.
     *
     * <p>The week can have rolled over between the proposal and the confirmation, and a session can
     * have been touched elsewhere. So CANCEL and MOVE are re-validated against the athlete's live
     * sessions of this week and next here, not trusted from the stored payload. CANCEL is the
     * reversible skip; MOVE reports the service's own refusal key if the day no longer fits; ADD
     * writes a fresh session through {@code adopt}, which takes values already parsed and bounded.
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
                if (payload.sessionId() == null || find(changeable, payload.sessionId()) == null) {
                    return Map.of("status", "not_applied", "reason", "session_no_longer_available");
                }
                planned.skip(userId, payload.sessionId());
                return Map.of("status", "applied", "action", "session_cancelled");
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
                String error = planned.moveTo(userId, payload.sessionId(), day);
                return error == null
                        ? Map.of("status", "applied", "action", "session_moved")
                        : Map.of("status", "not_applied", "reason", error);
            }
            case "ADD" -> {
                LocalDate day = payload.day();
                if (payload.sport() == null || day == null
                        || day.isBefore(today) || day.isAfter(lastDay)) {
                    return Map.of("status", "not_applied", "reason", "day_not_this_week_or_next");
                }
                planned.adopt(userId, payload.sport(), day, null, payload.km(), null, null);
                return Map.of("status", "applied", "action", "session_added");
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
        UUID userId = userIdFrom(context);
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
        if (unavailable.isEmpty() && pinned == null) {
            return Map.of("status", "rejected", "reason", "nothing_to_rearrange");
        }

        WeekRearrangementService.Proposal proposal =
                rearrangements.propose(userId, unavailable, pinned, pinnedDay);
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
        AdaptedWeekService.ForChat week = adaptedWeeks.getObject().forChat(userId, monday, new app.hybrx.dto.WeekRequest(
                unavailable, pinned == null ? Map.of() : Map.of(pinned, pinnedDay), Map.of()));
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
        if (undo) {
            conversation.rememberUndo(null, now);
        } else {
            conversation.rememberUndo(json.writeValueAsString(new RearrangePayload(true, applied.inverse(), pain)),
                    now);
        }
        return Map.of("status", "applied", "action", undo ? "week_restored" : "week_rearranged",
                "canBeUndone", !undo);
    }

    // ---------- un dolore (05/10) ----------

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
     * per tutti gli sport»): la proposta di fare il 20% più leggere le sedute di oggi e del giorno dopo il check-up che
     * caricano quei muscoli, da confermare in chat (L2) come una settimana riorganizzata, con «annulla». Vuoto quando
     * non c'è niente da proporre.
     */
    @Transactional
    public java.util.Optional<HomeTurn> proposeDoms(UUID userId, UUID conversationId) {
        Locale locale = localeFor(userId);
        WeekRearrangementService.DomsWeek week = rearrangements.forDoms(userId, clock.today(userId), Instant.now())
                .orElse(null);
        if (week == null || week.rows().isEmpty()) {
            return java.util.Optional.empty();
        }
        String areas = PainAdaptation.soreLabel(messages, week.sore(), locale);
        String summary = message(locale, "pain.doms.head", dayLabel(week.sore().day(), locale), areas)
                + rowsText(week.rows(), locale) + tooShortText(week.tooShort(), locale)
                + easedText(week.eased(), locale);
        List<WeekRearrangementService.Step> steps = week.rows().stream().map(PainAdaptation.Row::reduce).toList();
        String answered;
        try {
            answered = proposedFromHome(userId, conversationId, WEEK_REARRANGE,
                    json.writeValueAsString(new RearrangePayload(false, steps)), summary,
                    message(locale, "chat.action.confirmation", summary), locale).answered();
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
        if (pain == null || PainAdaptation.Band.of(pain.intensity()) == PainAdaptation.Band.MILD) {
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
        String summary = message(locale, "pain.added.head", where, pain.intensity()) + rowsText(week.rows(), locale)
                + aroundThePain(week, locale) + doctor;
        PainProposal proposal;
        try {
            proposal = painProposal(week.rows(), summary, new ForPain(area, side), locale);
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
            asked = json.readValue(conversation.getPendingActionPayload(), PainRatePayload.class);
            area = BodyArea.valueOf(asked.area());
            side = BodyArea.Side.valueOf(asked.side());
        } catch (JacksonException | IllegalArgumentException | NullPointerException corrupt) {
            conversation.clearPendingAction();
            return Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
        conversation.clearPendingAction();

        Locale locale = localeFor(userId);
        String where = painLabel(area, side, locale);
        LocalDate today = clock.today(userId);
        if (rating == 0) {
            pains.forget(userId, area, side);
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
        PainAdaptation.Week week = rearrangements.forPain(userId, area, rating, today);
        List<PainAdaptation.Row> rows = week.rows();
        String around = aroundThePain(week, locale);
        if (rows.isEmpty()) {
            // «Nessuna seduta carica questa zona» solo quando è vero: non con una gara, una palestra o un corso.
            return rated(message(locale, around.isEmpty() ? "pain.nothingLoads" : "pain.noted", where, rating)
                    + around + doctor);
        }

        String summary = painSummary(where, rating, rows, locale) + around + doctor;
        try {
            PainProposal proposal = painProposal(rows, summary, new ForPain(area, side), locale);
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
            pains.forget(userId, area, side);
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
     * sedute come sono di nuovo ({@code SecureCoachPrompt.HOW_HYBRX_DECIDES}).
     */
    private String back(UUID userId, BodyArea area, BodyArea.Side side, int rating, LocalDate today, Locale locale) {
        return sessionsBack(userId, area, side, rating, today, locale, "pain.back.head")
                .map(back -> "\n\n" + back.head() + back.rows().stream().map(row -> "\n- " + row)
                        .collect(java.util.stream.Collectors.joining()))
                .orElse("");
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
     * La frase delle sedute che tornano: la testa e una riga per seduta. Viaggia nel flash della pagina «Dolori e
     * infortuni», quindi si serializza.
     */
    public record SessionsBack(String head, List<String> rows) implements java.io.Serializable {
    }

    /**
     * La X di un dolore in «Dolori e infortuni» (03/11, Luca: <i>«La X di un dolore rimette le sedute»</i>): lo toglie come
     * «È passato» e rimette le sedute che aveva cambiato - le alleggerite com'erano, le tolte di nuovo in programma - con le
     * stesse regole ({@link WeekRearrangementService#restoreAfterPain}). Fino al 03/11 la X lo toglieva e basta (deciso il
     * 06/10: una cancellazione non è «è passato»). La frase la mostra la pagina; vuota quando non torna niente, o quando il
     * dolore non c'è più o non è suo.
     */
    @Transactional
    public java.util.Optional<SessionsBack> forgetPain(UUID userId, BodyArea area, BodyArea.Side side) {
        if (pains.intensityOf(userId, area, side).isEmpty()) {
            return java.util.Optional.empty();
        }
        pains.forget(userId, area, side);
        return sessionsBack(userId, area, side, 0, clock.today(userId), localeFor(userId), "pain.forgotten.head");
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
            PainAdaptation.Week week = rearrangements.forPain(userId, area, answer.rating(), today);
            if (!week.rows().isEmpty() && (strongest == null || answer.rating() > strongest.rating())) {
                strongest = answer;
                strongestWeek = week;
            }
            String around = aroundThePain(week, locale);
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
        String answered = message(locale, "pain.round.head") + "\n\n" + String.join("\n\n", lines);
        if (strongest != null) {
            BodyArea area = BodyArea.valueOf(strongest.area());
            String where = painLabel(area, BodyArea.Side.valueOf(strongest.side()), locale);
            String summary = painSummary(where, strongest.rating(), strongestWeek.rows(), locale)
                    + aroundThePain(strongestWeek, locale);
            try {
                PainProposal proposal = painProposal(strongestWeek.rows(), summary,
                        new ForPain(area, BodyArea.Side.valueOf(strongest.side())), locale);
                answered += "\n\n" + proposedFromHome(userId, conversationId, proposal.type(), proposal.payload(),
                        summary, proposal.question(), locale).answered();
            } catch (JacksonException impossible) {
                // Il quadro resta: la proposta si chiede di nuovo al coach.
            }
        }
        return new HomeTurn(said.toString(), answered);
    }

    /** La proposta per le sedute di un dolore: il tipo, il contenuto e la domanda sotto il riepilogo. */
    private record PainProposal(String type, String payload, String question) {
    }

    /**
     * «Toglile» o «Riducile» quando un dolore forte ha sedute nei primi tre giorni, se no Sì e No: per la risposta al
     * numero e per le sedute aggiunte dopo, dalla home (06/10). Tutte e due portano il dolore (V194, 03/11): le sedute che
     * accorciano tornano com'erano quando passa o scende a 1 o 2.
     */
    private PainProposal painProposal(List<PainAdaptation.Row> rows, String summary, ForPain pain, Locale locale)
            throws JacksonException {
        List<WeekRearrangementService.Step> dropWay = rows.stream()
                .map(row -> row.drop() != null ? row.drop() : row.reduce()).filter(Objects::nonNull).toList();
        List<WeekRearrangementService.Step> reduceWay = rows.stream()
                .map(PainAdaptation.Row::reduce).filter(Objects::nonNull).toList();
        if (!reduceWay.isEmpty() && !dropWay.equals(reduceWay)) {
            return new PainProposal(PAIN_CHOICE, json.writeValueAsString(new PainChoicePayload(dropWay, reduceWay, pain)),
                    message(locale, "pain.choice.question", summary));
        }
        return new PainProposal(WEEK_REARRANGE, json.writeValueAsString(new RearrangePayload(false, dropWay, pain)),
                message(locale, "chat.action.confirmation", summary));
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

    /** Il nome della fonte come lo legge l'atleta: «Salute», «Strava», «File .FIT». */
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
     * Scrive la foto: sopra allo scritto a mano, o nuova. Un dispositivo arrivato fra la domanda e il «sì» vince lo
     * stesso: per un allenamento nuovo si guarda di nuovo, e uno scritto a mano che non è più solo scritto a mano non
     * prende la foto.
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
            Integer avgWatts, Integer maxWatts, List<WorkoutFromPhoto.Lap> laps, app.hybrx.dto.RunningForm form,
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
                return new WorkoutFromPhoto.Read(app.hybrx.model.SportType.valueOf(sport), LocalDate.parse(day),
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

    /** La proposta di un dolore: la testa, poi una riga per seduta. */
    private String painSummary(String where, int rating, List<PainAdaptation.Row> rows, Locale locale) {
        return message(locale, "pain.summary.head", where, rating) + rowsText(rows, locale);
    }

    /**
     * Una riga per seduta, con quanto: per il dolore e per i DOMS. Fino al 02/11 ogni riga finiva con «Perché:» e la regola
     * («con un dolore da 3 a 5 su 10 ci si allena, con il 20% in meno»); Luca: <i>«all'utente non interessano i
     * tecnicismi e soprattutto li considero segreti industriali»</i>. La causa la dice la testa (il dolore, i DOMS), la
     * proposta la riga; la regola resta qui dentro.
     */
    private String rowsText(List<PainAdaptation.Row> rows, Locale locale) {
        StringBuilder text = new StringBuilder();
        for (PainAdaptation.Row row : rows) {
            PainAdaptation.Planned session = row.session();
            String what = sessionLabel(session, locale);
            String day = dayLabel(session.day(), locale);
            String smaller = row.reduce() == null ? null : row.reduce().km() != null
                    ? message(locale, "pain.summary.km", kmText(row.reduce().km(), locale))
                    : message(locale, "pain.summary.minutes", row.reduce().min());
            String change = row.drop() == null ? smaller
                    : smaller == null ? message(locale, "pain.summary.drop")
                    : message(locale, "pain.summary.dropOrReduce", smaller);
            text.append("\n- ").append(message(locale, row.easy() ? "pain.summary.rowEasy" : "pain.summary.row",
                    what, day, change));
        }
        return text.toString();
    }

    /**
     * Quello che la proposta non cambia, detto invece di taciuto (06/10): la palestra la cui scheda carica la zona, le
     * gare che la caricano, e le sedute e le gare di cui mancano i dati, con il consiglio di stare attento e di
     * scrivere qui com'è fatta. Vuoto quando non c'è niente di tutto questo.
     */
    private String aroundThePain(PainAdaptation.Week week, Locale locale) {
        StringBuilder text = new StringBuilder();
        if (!week.gymDays().isEmpty()) {
            text.append("\n\n").append(message(locale, "pain.summary.gym", week.gymDays().stream()
                    .map(day -> dayLabel(day, locale)).collect(java.util.stream.Collectors.joining(", "))));
        }
        for (PainAdaptation.Race race : week.races()) {
            text.append("\n\n").append(message(locale, "pain.summary.race", race.title(),
                    dayLabel(race.day(), locale)));
        }
        text.append(tooShortText(week.tooShort(), locale)).append(easedText(week.eased(), locale));
        if (!week.unclear().isEmpty()) {
            text.append("\n\n").append(message(locale, "pain.unclear.head"));
            for (PainAdaptation.Unclear unclear : week.unclear()) {
                String what = unclear.race() != null ? unclear.race().title()
                        : sessionLabel(unclear.session(), locale);
                String why = unclear.exercises().isEmpty() ? message(locale, unclear.missing().messageKey())
                        : unplacedText(unclear.exercises(), locale);
                text.append("\n- ").append(message(locale, "pain.unclear.row", what, dayLabel(unclear.day(), locale),
                        why));
            }
            text.append("\n").append(message(locale, "pain.unclear.tail"));
        }
        return text.toString();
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
     * Le sedute che caricano la zona ma sono troppo corte per ridurle: restano com'è, e se fa male si saltano (Luca,
     * 06/10: «dirlo»). Per il dolore e per i DOMS.
     */
    private String tooShortText(List<PainAdaptation.Planned> sessions, Locale locale) {
        StringBuilder text = new StringBuilder();
        for (PainAdaptation.Planned session : sessions) {
            text.append("\n\n").append(message(locale, "pain.short", sessionLabel(session, locale),
                    dayLabel(session.day(), locale)));
        }
        return text.toString();
    }

    /**
     * Le sedute che caricano la zona ma sono già alleggerite per quanto chiede questa fascia (V146, 06/10): restano
     * com'è, e si nominano, perché «nessuna seduta carica questa zona» sarebbe falso.
     */
    private String easedText(List<PainAdaptation.Planned> sessions, Locale locale) {
        StringBuilder text = new StringBuilder();
        for (PainAdaptation.Planned session : sessions) {
            text.append("\n\n").append(message(locale, "pain.eased", sessionLabel(session, locale),
                    dayLabel(session.day(), locale)));
        }
        return text.toString();
    }

    /** «Lungo 14 km», «Hyrox», «Metcon»: una seduta come la nomina una proposta. */
    private String sessionLabel(PainAdaptation.Planned session, Locale locale) {
        return changeLabel(new WeekRearranger.Session(session.id(), session.sport(), session.kind(), session.day(),
                session.km(), true), locale);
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
            ForPain pain) {
    }

    /**
     * Cosa si conserva fra la proposta e la conferma.
     *
     * @param undo true quando riporta la settimana com'era: applicata, non lascia un altro inverso
     * @param pain il dolore da cui nasce la proposta (V194, 03/11), anche sul suo inverso; null per ogni altra, e in una
     *             proposta conservata prima
     */
    public record RearrangePayload(boolean undo, List<WeekRearrangementService.Step> steps, ForPain pain) {

        /** Una proposta che non nasce da un dolore. */
        public RearrangePayload(boolean undo, List<WeekRearrangementService.Step> steps) {
            this(undo, steps, null);
        }
    }

    /** La settimana di una proposta che sposta sedute, con le frecce (F6): vuota per ogni altra proposta. */
    public Optional<app.hybrx.dto.AdaptedWeek> weekOf(UUID userId, CoachPendingActions.Pending proposal, Locale locale) {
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
        String label = session.kind() != null && session.kind() != app.hybrx.model.SessionKind.REST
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
        final String document;
        try {
            document = json.writeValueAsString(payload);
        } catch (JacksonException impossible) {
            return Map.of("status", "not_created", "reason", "proposal_serialization_failed");
        }
        CoachPendingActions.Proposed proposed = pending.propose(
                userId, conversationId, type, document, summary, Instant.now());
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
            return app.hybrx.dto.Decimals.parse(requested);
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
            if (!app.hybrx.dto.Decimals.reasonable(change.weeklyKm())) {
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
        return SportType.declarable().stream()
                .map(desired::get).filter(java.util.Objects::nonNull).toList();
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
        String sport = message(locale, "sport." + row.sport().name().toLowerCase(Locale.ROOT));
        return sport + (targets.isEmpty() ? "" : " " + String.join(", ", targets));
    }

    private String gymSummary(List<GymPlanWriter.Day> days, Locale locale) {
        StringBuilder detail = new StringBuilder();
        for (int dayIndex = 0; dayIndex < days.size(); dayIndex++) {
            if (dayIndex > 0) {
                detail.append("; ");
            }
            GymPlanWriter.Day day = days.get(dayIndex);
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

    private static UUID userIdFrom(ToolContext context) {
        Object value = context == null ? null : context.getContext().get(CoachTools.USER_ID_KEY);
        if (!(value instanceof UUID id)) {
            throw new IllegalStateException("Tool executed without an athlete in the context");
        }
        return id;
    }

    private static UUID conversationIdFrom(ToolContext context) {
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
    private static String currentMessageOrNull(ToolContext context) {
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

        GoalsForm toForm() {
            return GoalsForm.of(goals, targetWeightKg, disciplines);
        }
    }

    /** Exact generated cards, still inert while stored here. */
    public record GymDraftPayload(List<GymPlanWriter.Day> days) {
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
     * solo in miglioramento ({@link NoteCloseEvidence}).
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
                    "instruction", NoteCloseEvidence.ANOTHER_AREA.equals(refused.get())
                            ? "This note is not about what the athlete just said: do not propose closing it."
                                    + " If another note of theirs is, use that note's id."
                            : "The athlete says it is improving, not gone: keep the note open, and tell them"
                                    + " to say so when it has fully passed.");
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
                    "exercises", plan.exercises().stream().map(app.hybrx.dto.PlanExerciseView::name).toList());
        }
        BigDecimal top = exercise.sets().stream().map(app.hybrx.dto.PlanSetView::weightKg)
                .filter(java.util.Objects::nonNull).max(BigDecimal::compareTo).orElse(null);
        if (top == null || top.signum() <= 0) {
            return Map.of("status", "rejected", "reason", "no_load_to_change");
        }
        BigDecimal to;
        try {
            // Dalla porta di tutti i decimali (AHugeExponentCostsNothingTest): «1e999999999» scritto dal modello si ferma lì.
            to = app.hybrx.dto.Decimals.parse(kg == null ? "" : kg.strip());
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

    /**
     * Segna guarito da oggi quello che l'atleta ha indicato, se c'era, e scrive il nuovo. Tutto
     * ricontrollato adesso: fra la proposta e il sì l'atleta può averne aggiunti dalla pagina.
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
        // va - il consiglio in palestra lo porta l'infortunio da qui in poi (Luca, L1).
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
        boolean saved = events.add(userId, day, payload.kind(), payload.title(), payload.note(),
                payload.sport()).isPresent();
        return saved ? Map.of("status", "applied", "action", "event_created")
                : Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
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
            BigDecimal value = app.hybrx.dto.Decimals.parse(km);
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
    private static String fullDay(LocalDate day, Locale locale) {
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
