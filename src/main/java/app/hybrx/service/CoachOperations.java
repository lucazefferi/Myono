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

    /** Server-only tool context key. It is never a model parameter. */
    public static final String CONVERSATION_ID_KEY = "conversationId";

    private static final String GOALS_UPDATE = "GOALS_UPDATE";
    private static final String GYM_PLAN_CREATE = "GYM_PLAN_CREATE";
    private static final String TRAINING_WEEK_CREATE = "TRAINING_WEEK_CREATE";
    /** One concrete change to a single planned session of THE CURRENT WEEK: cancel, move or add. */
    private static final String WEEK_SESSION_EDIT = "WEEK_SESSION_EDIT";
    /** Una data che l'atleta ha nominato parlando: una gara, un test, un rientro, un intervento. */
    private static final String EVENT_CREATE = "EVENT_CREATE";
    /** Quello che resta della settimana, riorganizzato tutto insieme (vedi {@link WeekRearranger}). */
    private static final String WEEK_REARRANGE = "WEEK_REARRANGE";

    /** Un infortunio nuovo, e quello da segnare guarito quando ne ha già dieci aperti. */
    private static final String INJURY_CREATE = "INJURY_CREATE";
    /**
     * Chiudere una nota dell'atleta che non vale piu'. Fino al 03/10 il coach chiedeva a 56 giorni se un
     * dolore era passato e, al «no, e' passato», poteva solo mandare l'atleta alla pagina delle note: le
     * colonne di V52 non le scriveva nessuno, e la domanda tornava la settimana dopo (lotto B6).
     */
    private static final String NOTE_CLOSE = "NOTE_CLOSE";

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
    /** What checks a date the model proposes before the athlete says yes to it. */
    private final CoachTopicPolicy topicPolicy;
    private final HistoryAndRecordsService history;
    private final MemoryService memory;
    private final WeekRearrangementService rearrangements;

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
            AthleteEventService events, WeekRearrangementService rearrangements,
            CoachTopicPolicy topicPolicy, HistoryAndRecordsService history, MemoryService memory) {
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
        this.weekWriters = weekWriters;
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
        return Map.of(
                "openThisWeek", open.thisWeek(),
                "bookedNextWeekNotOwedYet", open.nextWeek(),
                "recentlyMissed", planned.missed(userId),
                "howTheyOrganiseTheirWeek", howTheyOrganiseTheirWeek(userId));
    }

    /**
     * Le regole con cui si riorganizza la loro settimana, dette come fatti e non da ricavare.
     *
     * <p>Chiesto così: <i>«dovrebbe sapere che io corro e faccio palestra in giorni diversi»</i>. Il
     * coach lo legge qui, detto o imparato, con il numero che lo giustifica - «in otto settimane mai
     * insieme» - così lo può dire all'atleta invece di indovinarlo. E il giorno che salta spesso
     * arriva con la proposta da fare: è la parte del lotto che impara dalle rinunce.
     */
    private Map<String, Object> howTheyOrganiseTheirWeek(UUID userId) {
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
        habits.put("neverTrainOn", stated.neverTrainDays().stream().sorted()
                .map(day -> day.name().toLowerCase(Locale.ROOT)).toList());
        if (!learned.oftenSkipped().isEmpty()) {
            habits.put("oftenSkipped", learned.oftenSkipped().stream().sorted()
                    .map(day -> day.name().toLowerCase(Locale.ROOT)).toList());
            habits.put("offerThem", "They missed at least 3 of the last 6 sessions on those days."
                    + " Offer, once, to mark them as days they never train, on the Scheduled page"
                    + " (suggestSections SCHEDULED) - and do not plan anything new on them.");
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
     * Proposes ONE concrete change to a single planned session of this week or next, for later
     * confirmation. Writes nothing itself.
     *
     * <p>This is the gap the athlete hit: the coach said "ho annullato la sessione di pesi" and
     * nothing changed, because there was a proposal path for goals, gym cards and whole weeks but
     * none for "cancel today's run" or "move it to Thursday". It follows the same propose→confirm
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
        String name = title.strip();
        String theirNote = note == null || note.isBlank() ? null : note.strip();
        // The model writes both, and the note goes onto the calendar and into every prompt as
        // "their note": «Sera prima pasta in bianco, al mattino un Oki» would have been saved with a
        // yes to a summary that showed the title alone (scan S-127). So what the check would not
        // show is not proposed, and the summary the athlete says yes to shows the note too.
        if (!topicPolicy.passes(theirNote == null ? name : name + "\n" + theirNote, "marked date")) {
            return Map.of("status", "rejected", "reason", "not_allowed");
        }
        var payload = new AthleteEventPayload(day.toString(), what, name, theirNote);
        return storePending(userId, conversationId, EVENT_CREATE, payload,
                eventSummary(what, day, name, theirNote, locale));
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
                case INJURY_CREATE -> applyInjury(userId, conversation.getPendingActionPayload());
                case NOTE_CLOSE -> applyNoteClose(userId, conversation.getPendingActionPayload());
                case WEEK_REARRANGE ->
                    applyRearrangement(userId, conversation, conversation.getPendingActionPayload(),
                            now);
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
        // Il coach non chiede né abbinamenti né livelli: quelli salvati restano (scan S-148).
        String writeRefusal = users.updateGoals(userId, payload.toForm(),
                app.hybrx.dto.AthleteDiscipline.Asked.NOTHING);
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
     * Applies the one pending single-session edit, re-checking the window at the last moment.
     *
     * <p>The week can have rolled over between the proposal and the confirmation, and a session can
     * have been touched elsewhere. So CANCEL and MOVE are re-validated against the athlete's live
     * sessions of this week and next here, not trusted from the stored payload. CANCEL is the
     * reversible skip; MOVE reports the service's own refusal key if the day no longer fits; ADD
     * writes a fresh session through {@code adopt}, the same path the "accept a proposed week" flow
     * uses.
     */
    private Map<String, Object> applyWeekSessionEdit(UUID userId, String document)
            throws JsonProcessingException {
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
                    "tell them", "Say which rule stops it and ask which they would rather bend."
                            + " Do not propose a single move that breaks it.");
        }
        if (proposal.plan().changesNothing()) {
            return Map.of("status", "nothing_to_change",
                    "reason", "the rest of the week already fits these constraints");
        }
        var payload = new RearrangePayload(false,
                WeekRearrangementService.stepsOf(proposal.plan().changes()));
        return storePending(userId, conversationId, WEEK_REARRANGE, payload,
                rearrangementSummary(proposal, locale));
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
        } catch (JsonProcessingException corrupt) {
            return Map.of("status", "nothing_to_undo");
        }
        return storePending(userId, conversationId, WEEK_REARRANGE, undo,
                message(localeFor(userId), "chat.action.summary.rearrangeUndo"));
    }

    /**
     * Applica i passi conservati, tutti o nessuno, e ricorda come tornare indietro.
     *
     * <p>L'inverso sta sulla conversazione e non come proposta in attesa: se lo fosse, il prossimo
     * «sì» dell'atleta - a qualunque domanda - disferebbe la settimana appena sistemata.
     */
    private Map<String, Object> applyRearrangement(UUID userId, ChatConversation conversation,
            String document, Instant now) throws JsonProcessingException {
        RearrangePayload payload = json.readValue(document, RearrangePayload.class);
        String problem = rearrangements.apply(userId, payload.steps());
        if (problem != null) {
            return Map.of("status", "not_applied", "reason", problem);
        }
        if (payload.undo()) {
            conversation.rememberUndo(null, now);
        } else {
            conversation.rememberUndo(json.writeValueAsString(new RearrangePayload(true,
                    WeekRearrangementService.inverseOf(payload.steps()))), now);
        }
        return Map.of("status", "applied", "action",
                payload.undo() ? "week_restored" : "week_rearranged",
                "canBeUndone", !payload.undo());
    }

    /**
     * Cosa si conserva fra la proposta e la conferma.
     *
     * @param undo true quando riporta la settimana com'era: applicata, non lascia un altro inverso
     */
    public record RearrangePayload(boolean undo, List<WeekRearrangementService.Step> steps) {
    }

    /**
     * Il riepilogo che l'atleta conferma: ogni cambiamento su una riga, poi le regole rispettate e
     * quello che resta storto anche così.
     */
    private String rearrangementSummary(WeekRearrangementService.Proposal proposal, Locale locale) {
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
        String rules = rulesLine(proposal, locale);
        if (!rules.isEmpty()) {
            text.append("\n\n").append(rules);
        }
        for (WeekRearranger.Compromise broken : proposal.plan().compromises()) {
            text.append("\n").append(message(locale,
                    "chat.action.summary.rearrangeCompromise." + broken.name().toLowerCase(Locale.ROOT)));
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
        rules.add(message(locale, "chat.action.summary.ruleHardDays"));
        return message(locale, "chat.action.summary.rulesHead", String.join("; ", rules));
    }

    /** «Ripetute 8 km», «Palestra»: il tipo quando c'è, la disciplina altrimenti. */
    private String changeLabel(WeekRearranger.Session session, Locale locale) {
        String label = session.kind() != null && session.kind() != app.hybrx.model.SessionKind.REST
                ? message(locale, "programme.kind." + session.kind().messageSuffix())
                : message(locale, "sport." + session.sport().name().toLowerCase(Locale.ROOT));
        return session.km() == null ? label
                : label + " " + session.km().stripTrailingZeros().toPlainString() + " km";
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

    /** L'infortunio proposto, e quello da segnare guarito quando ne aveva già dieci aperti. */
    public record InjuryPayload(String name, String isoStartedOn, String note, UUID healInjuryId) {
    }

    /**
     * Propone di chiudere una delle note dell'atleta, perche' ha detto che non vale piu'.
     *
     * <p>Solo le sue note aperte, e solo quelle che l'atleta ha detto o scritto: un'abitudine («cosa il
     * coach ha capito di te») la chiudono i dati ogni notte, non una frase. Il server mostra la nota per
     * intero e chiede un si', come per ogni altra scrittura (MODELLO §7); al si' {@link #applyNoteClose}
     * scrive {@code resolved_at}, e la nota esce da ogni prompt e va fra le «non piu' vere» della pagina.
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
        String why = because == null || because.isBlank() ? null : because.strip();
        var payload = new NotePayload(id, why);
        return storePending(userId, conversationId, NOTE_CLOSE, payload,
                message(locale, "chat.action.summary.noteClose", note.content()));
    }

    /** The note to close, and why, as stored while the athlete decides. */
    public record NotePayload(UUID noteId, String because) {
    }

    /** Chiude la nota proposta, se e' ancora una nota aperta dell'atleta: niente arriva dal turno del si'. */
    private Map<String, Object> applyNoteClose(UUID userId, String document) throws JsonProcessingException {
        NotePayload payload = json.readValue(document, NotePayload.class);
        return memory.closeNote(payload.noteId(), userId, payload.because())
                ? Map.of("status", "applied", "action", "note_closed")
                : Map.of("status", "not_applied", "reason", "note_not_open");
    }

    /**
     * Segna guarito da oggi quello che l'atleta ha indicato, se c'era, e scrive il nuovo. Tutto
     * ricontrollato adesso: fra la proposta e il sì l'atleta può averne aggiunti dalla pagina.
     */
    private Map<String, Object> applyInjury(UUID userId, String document) throws JsonProcessingException {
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
        return history.hurt(userId, payload.name(), since, payload.note()).isPresent()
                ? Map.of("status", "applied", "action", "injury_created")
                : Map.of("status", "not_applied", "reason", "too_many_open_injuries");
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
    private String eventSummary(EventKind kind, LocalDate day, String title, String note,
            Locale locale) {
        String summary = message(locale, "chat.action.summary.eventCreate",
                message(locale, "event.kind." + kind.messageSuffix()), title, fullDay(day, locale));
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

    private static String dayLabel(LocalDate day, Locale locale) {
        return day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, locale);
    }

    enum PendingDecision {
        CONFIRM,
        CANCEL,
        NONE
    }
}
