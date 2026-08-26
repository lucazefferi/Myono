package app.koraei.service;

import java.math.BigDecimal;
import java.time.Instant;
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

import app.koraei.dto.AthleteDiscipline;
import app.koraei.dto.GoalsForm;
import app.koraei.dto.NutritionDay;
import app.koraei.dto.WrittenDiet;
import app.koraei.model.AthleteGoal;
import app.koraei.model.ChatConversation;
import app.koraei.model.SportType;
import app.koraei.repository.ChatRepository;
import app.koraei.repository.UserGoalRepository.SelectedGoal;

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
            AthleteLanguage language, MessageSource messages) {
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

    /** Open sessions through next week and recently missed sessions, both already tenant-scoped. */
    public Map<String, Object> getPlannedTraining(ToolContext context) {
        UUID userId = userIdFrom(context);
        return Map.of(
                "upcoming", planned.weekAhead(userId),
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

    enum PendingDecision {
        CONFIRM,
        CANCEL,
        NONE
    }
}
