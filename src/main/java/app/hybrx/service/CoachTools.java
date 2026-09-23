package app.hybrx.service;

import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import app.hybrx.dto.ActivityFilter;
import app.hybrx.dto.ActivitySummary;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.dto.MemoryEntry;
import app.hybrx.model.AppSection;
import app.hybrx.model.MemorySource;
import app.hybrx.model.SportType;
import app.hybrx.model.WorkoutExerciseLog;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.WorkoutSessionRepository;

/**
 * Internal coach business logic for reading and shaping athlete data.
 *
 * <p>This service is deliberately not an AI tool catalogue and declares no Spring AI
 * {@code @Tool} methods. The model-facing allowlist lives exclusively in
 * {@link AiCoachToolCatalog}; keeping that boundary separate prevents an internal method from
 * becoming an AI capability just because it exists here.
 */
@Service
public class CoachTools {

    private static final Logger log = LoggerFactory.getLogger(CoachTools.class);

    /** Key under which the server places the athlete's id. Never exposed to the model. */
    public static final String USER_ID_KEY = "userId";

    /**
     * Key under which the server places an id for this single model turn.
     *
     * <p>Read by {@link BoundedToolRounds}, never by a tool: it is how the rounds of one turn are
     * counted separately from everybody else's, on a service shared by every athlete talking at the
     * same moment. A call that does not set it is simply not bounded and not counted, which is the
     * right answer for the surfaces that call the model with no tools at all.
     */
    public static final String TURN_KEY = "turnId";

    /**
     * The athlete's current message, supplied by the server and not by the model.
     *
     * <p>Write-capable tools use it as a deterministic evidence boundary: a stored memory or other
     * indirect prompt injection cannot make the model alter memory unless the text it wants to save,
     * rewrite or use as the reason for closing a note is actually present in what the athlete just
     * said. The model can choose an excerpt; it cannot invent the evidence.
     */
    public static final String USER_MESSAGE_KEY = "userMessage";

    /**
     * Key under which the server places the list that collects the sections offered this turn.
     *
     * <p>A mutable list handed in by the caller, like the athlete's id: the tool has nowhere else to
     * put its answer, because what it produces is not for the model to read back. The alternative
     * was a field on this service, and this service is a singleton shared by every athlete talking
     * at the same moment.
     */
    public static final String SECTIONS_KEY = "sections";

    /**
     * Mutable, request-local set of memory ids returned by {@code searchTrainingMemory}.
     *
     * <p>A destructive memory call must prove that its id came from a search in the same model
     * turn. Keeping the set in {@link ToolContext}, rather than on this singleton service, prevents
     * one athlete's concurrent chat from authorising another athlete's deletion.
     */
    public static final String SEARCHED_MEMORY_IDS_KEY = "searchedMemoryIds";

    /**
     * Most links offered under one reply.
     *
     * <p>Three is already generous. "Voglio perdere 4kg" has two right answers - the goals and the
     * eating plan - and a reply that ends in six buttons is a menu, which is the thing these exist
     * to spare the athlete.
     */
    private static final int MAX_SECTIONS = 3;

    /** Bounds for the {@code days} arguments, as declared in the tool descriptions. */
    private static final int MIN_DAYS = 7;
    private static final int MAX_DAYS = 90;

    /** Most workouts a single call may list. */
    private static final int MAX_RECENT = 10;

    /** Most gym sessions a single call may list — a handful is enough to spot a pattern. */
    private static final int MAX_RECENT_GYM_SESSIONS = 5;

    /**
     * How much of one free-text note reaches the prompt.
     *
     * <p>Five workouts of unbounded notes would be the largest thing in the request, and the
     * athlete pays for every token. Three hundred characters is a couple of sentences - enough for
     * "spalla dolorante, scesa a 40" and everything else anybody types between two sets.
     */
    private static final int MAX_NOTE_CHARS = 300;

    private static final Pattern AMBIGUOUS_RESOLUTION = Pattern.compile(
            "\\b(?:non|not)\\b(?:\\s+[a-z0-9]+){0,5}\\s+"
                    + "(?:risolto|risolta|guarito|guarita|passato|passata|sparito|sparita"
                    + "|resolved|healed|gone|recovered)\\b"
                    + "|\\b(?:ancora (?:dolore|fastidio|male)"
                    + "|continua|persiste|rimane|quasi|migliorat[oa]?"
                    + "|still (?:hurts|painful|sore)"
                    + "|pain (?:continues|persists|remains)"
                    + "|almost|improving)\\b"
                    + "|\\b(?:ma|pero|but)\\b.*\\b(?:dolore|fastidio|male|hurts|pain|sore"
                    + "|tornat[oa]|ritornat[oa]|returned|back|recurred)\\b"
                    + "|\\b(?:ora|adesso|now)\\b.*\\b(?:dolore|fastidio|male|hurts|pain|sore"
                    + "|tornat[oa]|ritornat[oa]|returned|back|recurred)\\b");

    private static final Pattern EXPLICIT_RESOLUTION = Pattern.compile(
            "\\b(?:risolto|risolta|guarito|guarita|passato|passata|sparito|sparita"
                    + "|resolved|healed|gone|recovered|pain free)\\b"
                    + "|\\bnon (?:mi )?(?:fa|da) piu (?:male|fastidio)\\b"
                    + "|\\bnon ho piu (?:dolore|fastidio)\\b"
                    + "|\\bno longer (?:hurts|painful)\\b"
                    + "|\\bno (?:more )?pain\\b"
                    + "|\\bdoesn t hurt anymore\\b");

    private final ActivityQueryService activities;
    private final DashboardService dashboard;
    private final MemoryService memory;
    private final UserService users;
    private final WorkoutSessionRepository workoutSessions;
    private final AthleteClock clock;

    public CoachTools(
            ActivityQueryService activities,
            DashboardService dashboard,
            MemoryService memory,
            UserService users,
            WorkoutSessionRepository workoutSessions,
            AthleteClock clock) {
        this.clock = clock;
        this.activities = activities;
        this.dashboard = dashboard;
        this.memory = memory;
        this.users = users;
        this.workoutSessions = workoutSessions;
    }

    /**
     * Today, in the athlete's own day.
     *
     * <p>This asked UTC what day it was. For an athlete in Rome that is the previous date for the
     * first two hours of every morning, and the first hour in winter - so a run at seven, logged at
     * half past midnight, was yesterday's as far as the coach was concerned, and a session at one in
     * the morning did not exist at all. Reported as the coach saying nothing had been recorded on a
     * day the dashboard was listing training, which is the shape this bug takes: two parts of the
     * same screen disagreeing about what day it is.
     *
     * <p>{@link AthleteClock} is the one place that answers this question, and every other surface
     * already uses it - the nutrition counter, the daily energy figure, the morning advice. This was
     * the last caller still asking the server what time it was.
     */
    public Map<String, Object> getTodayWorkout(ToolContext context) {
        UUID userId = userIdFrom(context);
        LocalDate today = clock.today(userId);

        List<ActivitySummary> todays = activities
                .list(userId, new ActivityFilter(null, today, today), 0);

        log.debug("Tool getTodayWorkout for user {} returned {} rows", userId, todays.size());
        java.time.ZoneId zone = clock.zoneOf(userId);
        return Map.of("workouts",
                todays.stream().map(row -> toToolShape(row, zone)).toList());
    }

    // The description names cadence and stride on purpose. A model picks a tool by reading these
    // lines, and asked "analizza la mia cadenza" against a description that says only "recent
    // training" it answered that it had no access to the figure - which was true of the old shape and
    // is no longer true of this one.
    public Map<String, Object> getRecentWorkouts(
            int limit,
            ToolContext context) {

        UUID userId = userIdFrom(context);
        int safeLimit = clamp(limit, 1, MAX_RECENT);

        List<ActivitySummary> recent = activities.list(userId, ActivityFilter.none(), 0)
                .stream().limit(safeLimit).toList();

        java.time.ZoneId zone = clock.zoneOf(userId);
        return Map.of("workouts",
                recent.stream().map(row -> toToolShape(row, zone)).toList());
    }

    public Map<String, Object> comparePeriods(
            int days,
            ToolContext context) {

        UUID userId = userIdFrom(context);
        int window = clamp(days, MIN_DAYS, MAX_DAYS);

        Instant now = Instant.now();
        Instant currentStart = now.minus(Duration.ofDays(window));
        Instant previousStart = now.minus(Duration.ofDays(2L * window));

        var current = summarise(userId, currentStart, now);
        var previous = summarise(userId, previousStart, currentStart);

        return Map.of(
                "periodDays", window,
                "current", current,
                "previous", previous,
                "deltaDistancePercent", percentChange(previous.get("distanceKm"), current.get("distanceKm")),
                "deltaPacePercent", percentChange(previous.get("avgPaceSecPerKm"), current.get("avgPaceSecPerKm")));
    }

    /**
     * How hard this week has been against the athlete's usual week, as a percentage.
     *
     * <p>Not "load points". The tool used to hand back two totals in an internal unit and their
     * ratio, and the model quoted the points straight back — a quantity that appears nowhere in the
     * interface and means nothing to anybody reading it. The percentage is the same fact in the
     * words the page uses, so the coach and the screen say one thing.
     */
    public Map<String, Object> getTrainingLoad(ToolContext context) {
        UUID userId = userIdFrom(context);
        DashboardSummary summary = dashboard.summaryFor(userId);

        return Map.of(
                "percentOfUsualWeek",
                summary.weekPercent() == null ? "unknown" : summary.weekPercent(),
                "isSharpIncrease", summary.isLoadSpiking());
    }

    public Map<String, Object> getWeeklyVolumes(ToolContext context) {
        UUID userId = userIdFrom(context);

        var weeks = dashboard.summaryFor(userId).weeklyVolumes().stream()
                .map(week -> Map.of(
                        "weekStarting", week.weekLabel(),
                        "distanceKm", round(week.distanceKm()),
                        "sessions", week.sessions()))
                .toList();

        return Map.of("weeks", weeks);
    }

    public Map<String, Object> searchTrainingMemory(
            String query,
            ToolContext context) {

        UUID userId = userIdFrom(context);
        List<MemoryEntry> found = memory.recall(userId, query);
        java.time.ZoneId zone = clock.zoneOf(userId);
        LocalDate today = clock.today(userId);

        Set<UUID> searchedIds = searchedMemoryIdsFrom(context);
        if (searchedIds != null) {
            found.stream().map(MemoryEntry::id).forEach(searchedIds::add);
        }

        return Map.of("memories", found.stream()
                .map(entry -> Map.of(
                        "id", entry.id().toString(),
                        "date", dayOf(entry.createdAt(), zone),
                        "updatedDate", dayOf(entry.updatedAt(), zone),
                        "ageDays", Math.max(
                                0,
                                ChronoUnit.DAYS.between(
                                        entry.createdAt().atZone(zone).toLocalDate(),
                                        today)),
                        "updatedAgeDays", Math.max(
                                0,
                                ChronoUnit.DAYS.between(
                                        entry.updatedAt().atZone(zone).toLocalDate(),
                                        today)),
                        "note", entry.content()))
                .toList());
    }

    /**
     * Rewrites a note that has changed rather than ended.
     *
     * <p>The note must be one of the caller's own, and the replacement text must be a verbatim
     * excerpt from the athlete's current message. The second condition is deliberate: a model
     * steered by a poisoned historical note can choose to call this tool, but it cannot manufacture
     * the server-supplied current message needed to make the write happen.
     */
    public Map<String, Object> updateAthleteNote(
            String noteId,
            String note,
            ToolContext context) {

        UUID userId = userIdFrom(context);
        if (!isCurrentUserEvidence(note, context)) {
            return Map.of("updated", false, "reason", "not confirmed by the current athlete message");
        }
        UUID id;
        try {
            id = UUID.fromString(noteId.strip());
        } catch (IllegalArgumentException notAnId) {
            return Map.of("updated", false, "reason", "no such note");
        }
        String refusal = memory.editNote(userId, id, note.strip());
        return refusal == null ? Map.of("updated", true)
                : Map.of("updated", false, "reason", refusal);
    }

    public Map<String, Object> closeAthleteNote(
            String noteId,
            String because,
            ToolContext context) {

        UUID userId = userIdFrom(context);
        if (!isCurrentUserEvidence(because, context)) {
            return Map.of("closed", false, "reason", "not confirmed by the current athlete message");
        }
        UUID id;
        try {
            id = UUID.fromString(noteId.strip());
        } catch (IllegalArgumentException notAnId) {
            return Map.of("closed", false, "reason", "no such note");
        }
        boolean closed = memory.resolve(id, userId, because.strip());
        return Map.of("closed", closed);
    }

    public Map<String, Object> saveAthleteNote(
            String note,
            ToolContext context) {

        UUID userId = userIdFrom(context);
        String toStore = isCurrentUserEvidence(note, context) ? note.strip() : rephrasedFrom(note, context);
        if (toStore == null) {
            // Mai il testo: e' una nota dell'atleta, e nei log non ci va. Il motivo si', perche' una
            // nota che non si salva senza lasciare traccia e' il difetto da cui viene questo metodo.
            log.info("Athlete note not stored for user {}: not taken from the current message", userId);
            return Map.of("stored", false, "reason", "not present in the current athlete message");
        }

        boolean stored = memory.remember(userId, toStore, MemorySource.CHAT_NOTE);
        if (!stored) {
            log.warn("Athlete note not stored for user {}: the memory store refused it", userId);
        }
        return Map.of("stored", stored);
    }

    /**
     * Il messaggio dell'atleta, quando il modello lo ha riscritto invece di copiarlo.
     *
     * <p>Riportato con uno screenshot: <i>«Ricorda che oggi ho mal di gamba»</i>, e il coach ha
     * risposto <i>«Non sono riuscito a salvare la nota»</i>. Il modello passa «Ho mal di gamba oggi»
     * o «L'atleta ha mal di gamba oggi»: parole dell'atleta in un altro ordine, che il controllo
     * letterale rifiutava. Il controllo esiste perché il modello non possa scrivere una nota che
     * l'atleta non ha detto - un'istruzione nascosta in una vecchia risposta, un'invenzione - e quello
     * resta vero: qui non si salva il testo del modello, si salva <b>il messaggio dell'atleta</b>, e
     * solo quando almeno tre parole su cinque di quello che il modello voleva salvare stanno nel
     * messaggio. Contano le parole di tre lettere o più: «di», «ho», «ha» ci sono in ogni frase.
     *
     * @return il messaggio corrente da salvare, o null quando il testo del modello non gli somiglia
     */
    private String rephrasedFrom(String note, ToolContext context) {
        Object current = context == null ? null : context.getContext().get(USER_MESSAGE_KEY);
        if (!(current instanceof String message) || message.isBlank()
                || message.strip().length() > MemoryService.MAX_CONTENT_LENGTH) {
            return null;
        }
        List<String> wanted = words(note);
        if (wanted.isEmpty()) {
            return null;
        }
        Set<String> said = Set.copyOf(words(message));
        long found = wanted.stream().filter(said::contains).count();
        return found * 5 >= wanted.size() * 3L ? message.strip() : null;
    }

    /** Le parole di tre lettere o più, senza punteggiatura e senza maiuscole. */
    private static List<String> words(String text) {
        return java.util.Arrays.stream(normalizeEvidence(text).split(" "))
                .filter(word -> word.length() >= 3)
                .toList();
    }

    /**
     * Deletes one note only after current-message confirmation and a same-turn memory search.
     *
     * <p>Age never authorises deletion. A note id must have been returned by
     * {@link #searchTrainingMemory(String, ToolContext)} in this exact request, the confirmation
     * must be a literal excerpt of the athlete's current message, and that excerpt must be an
     * unambiguous resolution statement. Any missing or ambiguous evidence fails closed.
     */
    public Map<String, Object> deleteUserNote(String noteId, String confirmation, ToolContext context) {
        UUID userId = userIdFrom(context);
        Object currentMessage = context == null
                ? null
                : context.getContext().get(USER_MESSAGE_KEY);
        if (!isCurrentUserEvidence(confirmation, context)
                || !explicitlyConfirmsResolution(confirmation)
                || !(currentMessage instanceof String message)
                || !explicitlyConfirmsResolution(message)) {
            return Map.of(
                    "deleted",
                    false,
                    "reason",
                    "resolution not confirmed by current athlete message");
        }

        UUID id;
        try {
            id = UUID.fromString(noteId == null ? "" : noteId.strip());
        } catch (IllegalArgumentException invalidId) {
            return Map.of("deleted", false, "reason", "no such note");
        }

        Set<UUID> searchedIds = searchedMemoryIdsFrom(context);
        if (searchedIds == null || !searchedIds.contains(id)) {
            return Map.of(
                    "deleted",
                    false,
                    "reason",
                    "note was not returned by a current-turn memory search");
        }

        boolean deleted = memory.forget(id, userId);
        return Map.of("deleted", deleted);
    }

    private static boolean explicitlyConfirmsResolution(String text) {
        String value = normalizeResolutionEvidence(text);
        return !value.isBlank()
                && !AMBIGUOUS_RESOLUTION.matcher(value).find()
                && EXPLICIT_RESOLUTION.matcher(value).find();
    }

    private static String normalizeResolutionEvidence(String value) {
        if (value == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD);
        return decomposed
                .replaceAll("\\p{M}+", "")
                .toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ")
                .strip()
                .replaceAll("\\s+", " ");
    }

    public Map<String, Object> getWeeklyPlanContext(ToolContext context) {
        UUID userId = userIdFrom(context);
        DashboardSummary summary = dashboard.summaryFor(userId);

        // No goals here any more. They used to come from a free-text box on the profile, which is
        // gone: the athlete's goals are the structured set on /goals and they already travel in
        // every prompt, so returning a second, contradictory answer from a tool was a way for the
        // coach to plan around the wrong one.
        return Map.of(
                "percentOfUsualWeek",
                summary.weekPercent() == null ? "unknown" : summary.weekPercent(),
                "measuredAgainst", summary.isAgainstPlan() ? "their planned sessions" : "their usual week",
                "isSharpIncrease", summary.isLoadSpiking(),
                "sessionsLast7Days", summary.recentActivities().size());
    }

    public Map<String, Object> getGymTrainingContext(ToolContext context) {
        UUID userId = userIdFrom(context);
        List<WorkoutSession> recent = workoutSessions.findByUserIdOrderByStartedAtDesc(
                userId, PageRequest.of(0, MAX_RECENT_GYM_SESSIONS));

        log.debug("Tool getGymTrainingContext for user {} returned {} rows", userId, recent.size());
        java.time.ZoneId zone = clock.zoneOf(userId);
        return Map.of("gymSessions",
                recent.stream().map(session -> toToolShape(session, zone)).toList());
    }

    /**
     * One logged workout as the coach reads it.
     *
     * <p>The notes are the point of including them. "Modificato rispetto al piano" says a weight
     * changed; "spalla dolorante, scesa a 40" says why, and only one of those is worth adjusting
     * next week's training over. They were stored from the first day of the tracker and read by
     * nothing — the closing analysis saw them once, at "Termina Allenamento", and after that they
     * existed only in the database.
     *
     * <p>Trimmed to {@link #MAX_NOTE_CHARS}. Ten workouts of unbounded free text would be the
     * largest thing in the prompt, and the athlete pays for every token of it.
     *
     * <p>The coach's own cached summary is deliberately not here: it is the model's words, so
     * feeding them back costs tokens to tell it what it already said.
     */
    private Map<String, Object> toToolShape(WorkoutSession session, java.time.ZoneId zone) {
        List<String> deviatedExercises = session.getExercises().stream()
                .filter(WorkoutExerciseLog::hasDeviation)
                .map(WorkoutExerciseLog::getExerciseName)
                .toList();

        // "Panca piana: spalla dolorante" - the exercise is what makes the note actionable.
        List<String> exerciseNotes = session.getExercises().stream()
                .filter(exercise -> exercise.getNote() != null && !exercise.getNote().isBlank())
                .map(exercise -> exercise.getExerciseName() + ": " + trim(exercise.getNote()))
                .toList();

        Map<String, Object> shape = new LinkedHashMap<>();
        shape.put("date", dayOf(session.getStartedAt(), zone));
        shape.put("schedule", session.getPlanName());
        shape.put("finished", session.isFinished());
        shape.put("setsCompleted", session.completedSets());
        shape.put("setsTotal", session.totalSets());
        shape.put("exercisesChangedFromPlan", deviatedExercises);
        shape.put("exerciseNotes", exerciseNotes);
        shape.put("sessionNote", trim(session.getNotes()));
        return shape;
    }

    /** Free text on its way into a prompt: one line, bounded length, never null. */
    private static String trim(String note) {
        if (note == null || note.isBlank()) {
            return "";
        }
        String oneLine = note.strip().replaceAll("\\s+", " ");
        return oneLine.length() <= MAX_NOTE_CHARS ? oneLine : oneLine.substring(0, MAX_NOTE_CHARS);
    }

    /**
     * Offers the athlete the screens where what they just said gets acted on.
     *
     * <p>Asked for by Davide: "ho in programma una gara a ottobre" should leave a note and offer the
     * related sections; "voglio perdere 4kg" should answer and put two links, to the goals and to
     * the eating plan. What the athlete says in the chat is usually a decision, and the screen that
     * carries it out is behind a menu they have to remember exists.
     *
     * <p>The model chooses from a fixed list of constants and never writes a destination. Its output
     * is untrusted and part of what it reads is text the athlete pasted in, so a model that could
     * name its own URL could be talked into rendering somebody else's link inside this athlete's
     * conversation. {@link AppSection} holds the paths; anything not on that list is dropped here.
     *
     * <p>It writes nothing to the athlete's data. It fills in a list the server handed to it, which
     * the caller reads after the answer is complete.
     */
    public Map<String, Object> suggestSections(
            List<String> sections,
            ToolContext context) {

        List<String> collector = collectorFrom(context);
        List<String> offered = new ArrayList<>();
        for (String name : sections == null ? List.<String>of() : sections) {
            AppSection section = AppSection.named(name).orElse(null);
            if (section == null) {
                // Un nome inventato non e' una sezione. Non si corregge e non si indovina: si lascia
                // cadere, e il modello vede quali sono stati accettati.
                log.debug("Coach asked for an unknown section: {}", name);
                continue;
            }
            if (!offered.contains(section.name()) && offered.size() < MAX_SECTIONS) {
                offered.add(section.name());
            }
        }
        if (collector != null) {
            collector.clear(); // l'ultima parola e' l'ultima chiamata, non la somma di tutte
            collector.addAll(offered);
        }
        return Map.of("offered", offered);
    }

    /**
     * Reads the list that collects this turn's sections, when the caller supplied one.
     *
     * <p>Absent on the surfaces that reuse these tools without a thread to draw links under - the
     * dashboard comments, the gym coach. There the call simply has no effect, which is better than
     * refusing it: the model is not made to reason about which surface it is on.
     */
    @SuppressWarnings("unchecked")
    private List<String> collectorFrom(ToolContext context) {
        Object collector = context == null ? null : context.getContext().get(SECTIONS_KEY);
        return collector instanceof List<?> list ? (List<String>) list : null;
    }

    @SuppressWarnings("unchecked")
    private Set<UUID> searchedMemoryIdsFrom(ToolContext context) {
        Object ids = context == null
                ? null
                : context.getContext().get(SEARCHED_MEMORY_IDS_KEY);
        return ids instanceof Set<?> set ? (Set<UUID>) set : null;
    }

    /**
     * Verifies that a write-capable tool is grounded in what the athlete just said.
     *
     * <p>This is deliberately a literal check, not another model call. Whitespace and case are
     * normalised; meaning is not guessed. Short facts such as "vegan" and "5 km" remain valid because
     * the security boundary is their verbatim presence in the current message, not their length.
     * Blank text is rejected so an empty substring can never count as evidence.
     */
    private boolean isCurrentUserEvidence(String evidence, ToolContext context) {
        Object current = context == null ? null : context.getContext().get(USER_MESSAGE_KEY);
        if (!(current instanceof String message)) {
            return false;
        }
        String candidate = normalizeEvidence(evidence);
        if (candidate.isBlank()) {
            return false;
        }
        return normalizeEvidence(message).contains(candidate);
    }

    /**
     * Il testo ridotto a parole: senza punteggiatura, senza virgolette, senza maiuscole.
     *
     * <p>La punteggiatura è quello che il modello aggiunge di suo - il punto finale, le virgolette
     * intorno a una citazione - e bastava un punto per rifiutare una nota dell'atleta. Le parole
     * restano quelle del messaggio, quindi il controllo dice ancora la stessa cosa.
     */
    private static String normalizeEvidence(String value) {
        return value == null ? "" : value.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    /**
     * Reads the athlete's id from the execution context.
     *
     * @throws IllegalStateException when it is missing, which would mean a tool ran outside a
     *     properly prepared request. Failing loudly is the only safe response: continuing would
     *     mean running a query with no idea whose data it touches
     */
    private UUID userIdFrom(ToolContext context) {
        Object userId = context == null ? null : context.getContext().get(USER_ID_KEY);
        if (!(userId instanceof UUID id)) {
            throw new IllegalStateException("Tool executed without an athlete in the context");
        }
        return id;
    }

    /**
     * Totals for one time window, in the units the model should quote.
     *
     * <p>The window's ends are turned into dates in the athlete's zone, like every other date here:
     * a period that starts "seven days ago" must start at their midnight, not at UTC's, or the two
     * periods being compared are each shifted by a couple of hours against the days they name.
     */
    private Map<String, Object> summarise(UUID userId, Instant from, Instant to) {
        java.time.ZoneId zone = clock.zoneOf(userId);
        List<ActivitySummary> rows = activities.list(
                        userId,
                        new ActivityFilter(null,
                                from.atZone(zone).toLocalDate(),
                                to.atZone(zone).toLocalDate()),
                        0);

        double distanceKm = rows.stream()
                .filter(row -> row.distanceMeters() != null)
                .mapToDouble(ActivitySummary::distanceMeters).sum() / 1000.0;
        var paces = rows.stream().filter(row -> row.paceSecondsPerKm() != null)
                .mapToDouble(ActivitySummary::paceSecondsPerKm).average();
        var heartRates = rows.stream().filter(row -> row.avgHeartRate() != null)
                .mapToInt(ActivitySummary::avgHeartRate).average();

        return Map.of(
                "sessions", rows.size(),
                "distanceKm", round(distanceKm),
                "avgPaceSecPerKm", paces.isPresent() ? round(paces.getAsDouble()) : "unknown",
                "avgHeartRateBpm", heartRates.isPresent() ? (int) Math.round(heartRates.getAsDouble()) : "unknown");
    }

    /**
     * Percentage change between two periods.
     *
     * @return the change, or "unknown" when either side is missing — the model is told to say so
     *     rather than presenting a made-up comparison
     */
    private Object percentChange(Object before, Object after) {
        if (!(before instanceof Number from) || !(after instanceof Number to) || from.doubleValue() == 0) {
            return "unknown";
        }
        return round((to.doubleValue() - from.doubleValue()) / from.doubleValue() * 100.0);
    }

    /**
     * The day a moment fell on, for the athlete who lived it.
     *
     * <p>Every date handed to the coach used to be the UTC one. For an athlete in Rome that is the
     * previous date until two in the morning, so an evening run could be reported as yesterday's and
     * a late session as one that never happened - while the dashboard, which has always used the
     * athlete's own zone, showed it correctly. Two parts of the same screen disagreeing about what
     * day it is, which is what was reported.
     */
    private static String dayOf(java.time.Instant moment, java.time.ZoneId zone) {
        return moment.atZone(zone).toLocalDate().toString();
    }

    private Map<String, Object> toToolShape(ActivitySummary row, java.time.ZoneId zone) {
        Map<String, Object> shape = new LinkedHashMap<>();
        shape.put("date", dayOf(row.startTime(), zone));
        shape.put("sport", row.sportType());
        shape.put("distanceKm",
                row.distanceMeters() == null ? "unknown" : round(row.distanceMeters() / 1000.0));
        shape.put("durationMin",
                row.durationSeconds() == null ? "unknown" : row.durationSeconds() / 60);
        shape.put("avgPaceSecPerKm",
                row.paceSecondsPerKm() == null ? "unknown" : round(row.paceSecondsPerKm()));
        // No training load. It is an internal quantity in an arbitrary unit, and every time it
        // reached the model the model quoted it back - a number the athlete then reads and cannot
        // interpret, and which appears nowhere in the interface. The duration, the distance and the
        // heart rate beside it carry the same meaning in units anybody owns.
        shape.put("avgHeartRateBpm", row.avgHeartRate() == null ? "unknown" : row.avgHeartRate());

        // Cadence and stride, when the device recorded them.
        //
        // Reported by Davide, who asked the chat to read his cadence and was told it had no access
        // to it. It was telling the truth: the number was in the database and on the dashboard's
        // comment about the same run, and this shape - which is everything the chat's coach is ever
        // shown about a workout - carried date, sport, distance, duration, pace and heart rate. Two
        // paths to one coach, and only one of them could see it.
        //
        // Absent rather than "unknown" when there is nothing: a key present on every row teaches the
        // model that the figure exists for every workout, and it then explains its absence to the
        // athlete on rides and swims where it was never expected.
        addRunningForm(shape, row);
        return shape;
    }

    /**
     * Cadence in steps per minute, and the stride it implies.
     *
     * <p>Through {@link RunningForm}, which is the only place the per-leg doubling lives: a device
     * stores 88 for a runner turning over at 176, and a coach handed 88 against a 170–180 target
     * gives precise, confident, wrong advice. The dashboard says it the same way from the same
     * class, so the chat and the card cannot disagree about one run.
     */
    private void addRunningForm(Map<String, Object> shape, ActivitySummary row) {
        Integer steps = RunningForm.stepsPerMinute(row.avgCadence());
        if (steps == null) {
            return;
        }
        if (!SportType.RUNNING.id().equals(row.sportType())) {
            // Per crank, and already the figure it appears to be.
            shape.put("avgCadenceRpm", row.avgCadence());
            return;
        }
        shape.put("cadenceStepsPerMinute", steps);
        Double stride = RunningForm.strideMetres(steps, row.distanceMeters(), row.durationSeconds());
        if (stride != null) {
            shape.put("strideLengthMetres", round(stride * 100) / 100.0);
        }
    }

    private double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
