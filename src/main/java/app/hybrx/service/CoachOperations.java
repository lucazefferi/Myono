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
import java.util.Set;
import java.util.UUID;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.GoalsForm;
import app.hybrx.dto.NutritionDay;
import app.hybrx.dto.OpenSessions;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.dto.WrittenDiet;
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

    /** Server-only tool context key. It is never a model parameter. */
    public static final String CONVERSATION_ID_KEY = "conversationId";

    private static final String GOALS_UPDATE = "GOALS_UPDATE";
    private static final String GYM_PLAN_CREATE = "GYM_PLAN_CREATE";
    private static final String TRAINING_WEEK_CREATE = "TRAINING_WEEK_CREATE";
    /** One concrete change to a single planned session of THE CURRENT WEEK: cancel, move or add. */
    private static final String WEEK_SESSION_EDIT = "WEEK_SESSION_EDIT";
    /** Una data che l'atleta ha nominato parlando: una gara, un test, un rientro, un intervento. */
    private static final String EVENT_CREATE = "EVENT_CREATE";

    private static final Set<String> AFFIRMATIVE = Set.of(
            "si", "sì", "confermo", "procedi", "approvo", "ok", "okay", "va bene",
            "fallo", "certo", "yes", "sure", "yes please", "do it", "sounds good",
            "si procedi", "sì procedi", "confermo le modifiche");
    private static final Set<String> NEGATIVE = Set.of(
            "no", "annulla", "non procedere", "lascia stare", "rifiuto",
            "cancel", "do not proceed", "don't proceed", "no thanks");

    private static final BigDecimal MAX_WEEKLY_KM = new BigDecimal("2000");
    private static final int MAX_WEEKLY_SESSIONS = 21;

    private final ChatRepository conversations;
    private final CoachPendingActions pending;
    private final UserService users;
    private final ObjectProvider<NutritionService> nutrition;
    private final DietPlanStore diets;
    private final PlannedSessionService planned;
    private final TrainingPlanService trainingPlans;
    private final ObjectProvider<PlanProposalService> weekWriters;
    private final ObjectProvider<GymPlanWriter> gymWriters;
    private final ObjectMapper json;
    private final AthleteLanguage language;
    private final MessageSource messages;
    private final AthleteClock clock;
    private final AthleteEventService events;

    /**
     * AI-backed collaborators are lazy providers to avoid configuration cycles: the tool catalogue
     * constructs the tool-enabled ChatClient, while meal estimation and the two writers use the
     * no-tools client. They are resolved only after startup, when the corresponding tool is called.
     */
    public CoachOperations(ChatRepository conversations, CoachPendingActions pending,
            UserService users, ObjectProvider<NutritionService> nutrition, DietPlanStore diets,
            PlannedSessionService planned, TrainingPlanService trainingPlans,
            ObjectProvider<PlanProposalService> weekWriters,
            ObjectProvider<GymPlanWriter> gymWriters, ObjectMapper json,
            AthleteLanguage language, MessageSource messages, AthleteClock clock,
            AthleteEventService events) {
        this.conversations = conversations;
        this.pending = pending;
        this.users = users;
        this.nutrition = nutrition;
        this.diets = diets;
        this.planned = planned;
        this.trainingPlans = trainingPlans;
        this.weekWriters = weekWriters;
        this.gymWriters = gymWriters;
        this.json = json;
        this.language = language;
        this.messages = messages;
        this.clock = clock;
        this.events = events;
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
        return Map.of(
                "openThisWeek", open.thisWeek(),
                "bookedNextWeekNotOwedYet", open.nextWeek(),
                "recentlyMissed", planned.missed(userId));
    }

    /** At most ten recent cards; weights are athlete-authored values already stored in the app. */
    public Map<String, Object> getGymPlans(ToolContext context) {
        return Map.of("plans", trainingPlans.forCoach(userIdFrom(context)));
    }

    /**
     * Generates a reviewable weekly draft and binds its exact sessions to a later confirmation.
     *
     * <p>The draft itself is not the athlete's calendar. Only a later explicit confirmation copies
     * its sessions into {@code planned_sessions}; cancellation leaves the calendar unchanged.
     */
    public Map<String, Object> draftTrainingWeek(String currentMessageExcerpt, ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Instant now = Instant.now();
        var already = pending.current(userId, conversationId, now);
        if (already.isPresent()) {
            return pendingResult(false, already.get());
        }

        PlanProposalService writer = weekWriters.getObject();
        var week = writer.current(userId);
        if (week.isEmpty()) {
            String news = verbatimExcerptOrNull(currentMessageExcerpt, currentMessageFrom(context));
            String error = writer.propose(userId, news);
            if (error != null) {
                return Map.of("status", "not_created", "reason", error);
            }
            week = writer.current(userId);
        }
        if (week.isEmpty() || week.get().sessions().isEmpty()) {
            return Map.of("status", "not_created", "reason", "empty_draft");
        }

        WeekDraftPayload payload = new WeekDraftPayload(
                week.get().sessions().stream().map(session -> session.id()).toList());
        return storePending(userId, conversationId, TRAINING_WEEK_CREATE, payload,
                weekSummary(week.get(), localeFor(userId)));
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
     * Proposes ONE concrete change to a single planned session of THE CURRENT WEEK, for later
     * confirmation. Writes nothing itself.
     *
     * <p>This is the gap the athlete hit: the coach said "ho annullato la sessione di pesi" and
     * nothing changed, because there was a proposal path for goals, gym cards and whole weeks but
     * none for "cancel today's run" or "move it to Thursday". It follows the same propose→confirm
     * contract as the others, so the actual write happens only in {@link #confirmPendingChange}
     * after the athlete's own affirmative message — never on the model's say-so alone.
     *
     * <p>Three fences, none of which depends on the model behaving: the operation is validated
     * against THIS athlete's current-week sessions here and again at apply time; the only "cancel"
     * is the reversible skip, never a delete; and the recurring weekly targets in
     * {@code user_disciplines} are not reachable from here at all. Asked for exactly that way:
     * "solo la settimana corrente non gli obiettivi settimanali ricorrenti".
     *
     * @param action CANCEL (skip a session), MOVE (to another day of this week) or ADD (a new one)
     * @param sessionId the id from getPlannedTraining, for CANCEL and MOVE
     * @param isoDate YYYY-MM-DD within the current week, for MOVE and ADD
     * @param sport RUNNING, WALKING or STRENGTH, for ADD
     * @param km distance for ADD of a distance sport, or null
     */
    public Map<String, Object> proposePlannedSessionChange(String action, String sessionId,
            String isoDate, String sport, String km, ToolContext context) {
        UUID userId = userIdFrom(context);
        UUID conversationId = conversationIdFrom(context);
        Locale locale = localeFor(userId);

        String op = action == null ? "" : action.strip().toUpperCase(Locale.ROOT);
        LocalDate today = clock.today(userId);
        TrainingWeek week = TrainingWeek.containing(today);
        List<PlannedSessionView> thisWeek = planned.plannedBetween(userId, week.monday(), week.sunday());

        switch (op) {
            case "CANCEL" -> {
                UUID id = parseId(sessionId);
                PlannedSessionView target = id == null ? null : find(thisWeek, id);
                if (target == null) {
                    return Map.of("status", "rejected", "reason", "session_not_in_current_week");
                }
                var payload = new WeekSessionEditPayload("CANCEL", id, null, null, null);
                return storePending(userId, conversationId, WEEK_SESSION_EDIT, payload,
                        cancelSummary(target, locale));
            }
            case "MOVE" -> {
                UUID id = parseId(sessionId);
                LocalDate day = parseDate(isoDate);
                PlannedSessionView target = id == null ? null : find(thisWeek, id);
                if (target == null) {
                    return Map.of("status", "rejected", "reason", "session_not_in_current_week");
                }
                if (day == null || day.isBefore(today) || day.isAfter(week.sunday())) {
                    return Map.of("status", "rejected", "reason", "day_not_in_current_week");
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
                if (day == null || day.isBefore(today) || day.isAfter(week.sunday())) {
                    return Map.of("status", "rejected", "reason", "day_not_in_current_week");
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
     */
    public Map<String, Object> proposeAthleteEvent(String isoDate, String kind, String title,
            String note, ToolContext context) {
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
        var payload = new AthleteEventPayload(day.toString(), what, title.strip(),
                note == null || note.isBlank() ? null : note.strip());
        return storePending(userId, conversationId, EVENT_CREATE, payload,
                eventSummary(what, day, title.strip(), locale));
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
                case TRAINING_WEEK_CREATE ->
                    applyTrainingWeek(userId, conversation.getPendingActionPayload());
                case WEEK_SESSION_EDIT ->
                    applyWeekSessionEdit(userId, conversation.getPendingActionPayload());
                case EVENT_CREATE ->
                    applyAthleteEvent(userId, conversation.getPendingActionPayload());
                default -> Map.of("status", "not_applied", "reason", "unknown_action");
            };
        } catch (JsonProcessingException corrupt) {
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
        if (TRAINING_WEEK_CREATE.equals(conversation.getPendingActionType())) {
            weekWriters.getObject().discard(userId);
        }
        conversation.clearPendingAction();
        return Map.of("status", existed ? "cancelled" : "nothing_to_cancel");
    }

    private Map<String, Object> applyGoals(UUID userId, String document)
            throws JsonProcessingException {
        GoalPayload payload = json.readValue(document, GoalPayload.class);
        String refusal = users.validateGoals(userId, payload.toForm());
        if (refusal != null) {
            return Map.of("status", "not_applied", "reason", refusal);
        }
        String writeRefusal = users.updateGoals(userId, payload.toForm());
        return writeRefusal == null
                ? Map.of("status", "applied", "action", "goals_updated")
                : Map.of("status", "not_applied", "reason", writeRefusal);
    }

    private Map<String, Object> applyGymPlans(UUID userId, String document)
            throws JsonProcessingException {
        GymDraftPayload payload = json.readValue(document, GymDraftPayload.class);
        GymPlanWriter.Written written = gymWriters.getObject().applyDraft(userId, payload.days());
        return written.failed()
                ? Map.of("status", "not_applied", "reason", written.errorKey())
                : Map.of("status", "applied", "action", "gym_plans_created",
                        "plans", written.days(), "exercises", written.exercises());
    }

    private Map<String, Object> applyTrainingWeek(UUID userId, String document)
            throws JsonProcessingException {
        WeekDraftPayload payload = json.readValue(document, WeekDraftPayload.class);
        if (payload.sessionIds() == null || payload.sessionIds().isEmpty()) {
            return Map.of("status", "not_applied", "reason", "empty_week");
        }
        int accepted = weekWriters.getObject().accept(userId, payload.sessionIds(), Map.of());
        return accepted == 0
                ? Map.of("status", "not_applied", "reason", "week_no_longer_available")
                : Map.of("status", "applied", "action", "training_week_created",
                        "sessions", accepted);
    }

    /**
     * Applies the one pending single-session edit, re-checking the current week at the last moment.
     *
     * <p>The week can have rolled over between the proposal and the confirmation, and a session can
     * have been touched elsewhere. So CANCEL and MOVE are re-validated against the athlete's live
     * current-week sessions here, not trusted from the stored payload. CANCEL is the reversible
     * skip; MOVE reports the service's own refusal key if the day no longer fits; ADD writes a fresh
     * session through {@code adopt}, the same path the "accept a proposed week" flow uses.
     */
    private Map<String, Object> applyWeekSessionEdit(UUID userId, String document)
            throws JsonProcessingException {
        WeekSessionEditPayload payload = json.readValue(document, WeekSessionEditPayload.class);
        LocalDate today = clock.today(userId);
        TrainingWeek week = TrainingWeek.containing(today);
        List<PlannedSessionView> thisWeek =
                planned.plannedBetween(userId, week.monday(), week.sunday());

        switch (payload.op() == null ? "" : payload.op()) {
            case "CANCEL" -> {
                if (payload.sessionId() == null || find(thisWeek, payload.sessionId()) == null) {
                    return Map.of("status", "not_applied", "reason", "session_no_longer_available");
                }
                planned.skip(userId, payload.sessionId());
                return Map.of("status", "applied", "action", "session_cancelled");
            }
            case "MOVE" -> {
                if (payload.sessionId() == null || find(thisWeek, payload.sessionId()) == null) {
                    return Map.of("status", "not_applied", "reason", "session_no_longer_available");
                }
                LocalDate day = payload.day();
                if (day == null || day.isBefore(today) || day.isAfter(week.sunday())) {
                    return Map.of("status", "not_applied", "reason", "day_not_in_current_week");
                }
                String error = planned.moveTo(userId, payload.sessionId(), day);
                return error == null
                        ? Map.of("status", "applied", "action", "session_moved")
                        : Map.of("status", "not_applied", "reason", error);
            }
            case "ADD" -> {
                LocalDate day = payload.day();
                if (payload.sport() == null || day == null
                        || day.isBefore(today) || day.isAfter(week.sunday())) {
                    return Map.of("status", "not_applied", "reason", "day_not_in_current_week");
                }
                planned.adopt(userId, payload.sport(), day, null, payload.km(), null, null);
                return Map.of("status", "applied", "action", "session_added");
            }
            default -> {
                return Map.of("status", "not_applied", "reason", "unknown_action");
            }
        }
    }

    private Map<String, Object> storePending(UUID userId, UUID conversationId, String type,
            Object payload, String summary) {
        final String document;
        try {
            document = json.writeValueAsString(payload);
        } catch (JsonProcessingException impossible) {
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
            return new BigDecimal(requested.strip().replace(',', '.'));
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
            AthleteDiscipline before = desired.get(sport);
            BigDecimal weeklyKm = !sport.isDistanceBased() ? null
                    : change.weeklyKm() != null ? change.weeklyKm()
                    : before == null ? null : before.weeklyKm();
            Integer weeklySessions = change.weeklySessions() != null
                    ? change.weeklySessions()
                    : before == null ? null : before.weeklySessions();
            desired.put(sport, new AthleteDiscipline(
                    sport,
                    weeklyKm,
                    weeklySessions,
                    before == null ? null : before.sameDayAs()));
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

    private String weekSummary(PlanProposalService.ProposedWeek week, Locale locale) {
        DateTimeFormatter date = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
                .withLocale(locale);
        String sessions = week.sessions().stream().map(session -> {
            String amount = session.hasDistance()
                    ? " " + session.distanceKm().stripTrailingZeros().toPlainString() + " km"
                    : session.hasDuration() ? " " + session.durationMin() + " min" : "";
            String sport = message(locale,
                    "sport." + session.sport().name().toLowerCase(Locale.ROOT));
            return date.format(session.plannedOn()) + " " + sport + amount;
        }).collect(java.util.stream.Collectors.joining("; "));
        return message(locale, "chat.action.summary.week", week.sessions().size(), sessions);
    }

    private Locale localeFor(UUID userId) {
        return language.of(userId).toLocale();
    }

    private String message(Locale locale, String key, Object... arguments) {
        return messages.getMessage(key, arguments, locale);
    }

    private static String verbatimExcerptOrNull(String candidate, String message) {
        if (candidate == null || candidate.isBlank()) {
            return null;
        }
        String cleaned = candidate.strip();
        return normalizeEvidence(message).contains(normalizeEvidence(cleaned)) ? cleaned : null;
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

    /** Exact ids of the generated weekly draft that may be copied into the calendar once. */
    public record WeekDraftPayload(List<UUID> sessionIds) {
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
    public record AthleteEventPayload(String isoDay, EventKind kind, String title, String note) {
    }

    /** Scrive la data proposta, e solo quella: nessun campo arriva dal turno che conferma. */
    private Map<String, Object> applyAthleteEvent(UUID userId, String document)
            throws JsonProcessingException {
        AthleteEventPayload payload = json.readValue(document, AthleteEventPayload.class);
        LocalDate day = payload.isoDay() == null ? null : parseDate(payload.isoDay());
        if (day == null) {
            return Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
        }
        // Senza disciplina: il coach propone una data, non sceglie di che sport e'. La si aggiunge
        // dal menu del modulo, dove c'e' l'atleta a saperlo - e una disciplina indovinata dal
        // modello finirebbe disegnata nella striscia come se fosse un fatto.
        boolean saved = events.add(userId, day, payload.kind(), payload.title(), payload.note(),
                null).isPresent();
        return saved ? Map.of("status", "applied", "action", "event_created")
                : Map.of("status", "not_applied", "reason", "invalid_stored_proposal");
    }

    /** The one session with this id in a list, or null. */
    private static PlannedSessionView find(List<PlannedSessionView> sessions, UUID id) {
        return sessions.stream().filter(s -> s.id().equals(id)).findFirst().orElse(null);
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
            BigDecimal value = new BigDecimal(km.strip().replace(',', '.'));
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
    private String eventSummary(EventKind kind, LocalDate day, String title, Locale locale) {
        return message(locale, "chat.action.summary.eventCreate",
                message(locale, "event.kind." + kind.messageSuffix()), title, fullDay(day, locale));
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

    private static String dayLabel(LocalDate day, Locale locale) {
        return day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, locale);
    }

    enum PendingDecision {
        CONFIRM,
        CANCEL,
        NONE
    }
}
