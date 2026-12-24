package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import app.myono.dto.ActivityFilter;
import app.myono.dto.ActivityLaps;
import app.myono.dto.ActivitySummary;
import app.myono.dto.Cadence;
import app.myono.dto.DashboardSummary;
import app.myono.dto.MemoryEntry;
import app.myono.model.AppSection;
import app.myono.model.SportType;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.WorkoutSessionRepository;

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
     * Presente, e vero, quando il turno è detto a voce (08/12): una modifica chiesta a voce non si fa da sola alla fine del
     * turno, chiede «Confermo» come una proposta dell'app - il microfono si riapre da solo, e la parola l'ha sentita lui
     * ({@code CoachOperations.asked}).
     */
    public static final String SPOKEN_KEY = "spoken";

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
     * Key under which the server places the list that collects the days this turn's tools read in full.
     *
     * <p>Like {@link #SECTIONS_KEY}, a mutable list handed in by the caller. The chat writes under its
     * answer what the coach looked at ({@link LookedAt}, 04/10: <i>«ci deve essere scritto sempre in che
     * periodo il bot ha guardato»</i>), and only the tools know which days they read.
     */
    public static final String READ_KEY = "read";

    /**
     * Key under which the chat places the list of the sentences the athlete must read this turn, word for word (15/11):
     * a tool that refuses with a sentence Luca asked for «specificatamente» - «Posso caricare allenamenti solo fino a 7
     * giorni fa.» - puts it here, and the chat adds it to the model's answer when the model left it out
     * ({@code CoachTopicPolicy.withTheSentences}). Like {@link #SECTIONS_KEY}, a mutable list handed in by the caller.
     */
    public static final String SAY_KEY = "say";

    /**
     * Writes down a sentence the athlete must read this turn ({@link #SAY_KEY}), when the caller supplied a list for it.
     * Absent on the surfaces that reuse the tools without a chat answer, where it does nothing - like
     * {@link #collectorFrom}.
     */
    @SuppressWarnings("unchecked")
    static void mustSay(ToolContext context, String sentence) {
        Object toSay = context == null ? null : context.getContext().get(SAY_KEY);
        if (toSay instanceof List<?> list && sentence != null) {
            ((List<String>) list).add(sentence);
        }
    }

    /**
     * Quante foto ha il messaggio di adesso, messo dal server (10/10). Uno strumento che scrive un allenamento letto da
     * uno screen ({@code proposeWorkoutFromPhoto}) lo chiede: senza una foto nel messaggio i numeri non vengono da uno
     * screen ma dalla conversazione, o dal modello.
     */
    public static final String PHOTOS_KEY = "photos";

    /** L'allenamento scelto dal «+» della sua riga per uno screenshot (13/10): la lettura va su di lui. */
    public static final String ONTO_KEY = "onto";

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

    /**
     * Most workouts one read of a period lists. Fifteen rows with every chart figure are about a
     * thousand tokens, paid only by the question that asks; past that, the answer says there are
     * more and the coach narrows the dates.
     */
    static final int MAX_IN_PERIOD = 15;

    /** «Gli ultimi N mesi» fino a tre anni: oltre, è una domanda per date, da… a…. */
    static final int MAX_LAST_MONTHS = 36;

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

    /** Quanti allenamenti di un giorno si leggono da dentro: di solito uno, con una doppia due. */
    static final int MOST_READ_INSIDE = 3;

    private final ActivityQueryService activities;
    private final DashboardService dashboard;
    private final MemoryService memory;
    private final WorkoutSessionRepository workoutSessions;
    private final AthleteClock clock;

    public CoachTools(
            ActivityQueryService activities,
            DashboardService dashboard,
            MemoryService memory,
            WorkoutSessionRepository workoutSessions,
            AthleteClock clock) {
        this.clock = clock;
        this.activities = activities;
        this.dashboard = dashboard;
        this.memory = memory;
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
        java.time.ZoneId zone = clock.zoneOf(userId);

        // The day in the athlete's zone at both ends: the date was right and the query read it at
        // midnight UTC, so the run at half past midnight was still missing (scan, giro 3, S-165).
        List<ActivitySummary> todays = activities
                .newest(userId, new ActivityFilter(null, today, today, zone));

        log.debug("Tool getTodayWorkout for user {} returned {} rows", userId, todays.size());
        return Map.of("workouts", withLaps(userId, todays, zone));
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

        List<ActivitySummary> recent = activities.newest(userId, ActivityFilter.none())
                .stream().limit(safeLimit).toList();
        java.time.ZoneId zone = clock.zoneOf(userId);
        if (!recent.isEmpty()) {
            noteTheDays(context, recent.get(recent.size() - 1).startTime().atZone(zone).toLocalDate(),
                    recent.get(0).startTime().atZone(zone).toLocalDate());
        }

        return Map.of("workouts", withLapCount(userId, recent, zone));
    }

    /**
     * Gli allenamenti fra due giorni, dal più recente, o dal più vecchio quando la domanda è sull'inizio: dal primo
     * registrato quando l'inizio manca.
     *
     * <p>Dal più recente dal 28/11 (Luca, sui quindici elencati: <i>«ha senso prendere i più vecchi 15 o i più recenti
     * del periodo?»</i>): fino ad allora sempre dal più vecchio, e a «com'è andata la corsa negli ultimi tre mesi» con
     * sessanta corse il coach leggeva una per una le quindici di tre mesi fa, e nessuna di questo mese. I totali contavano
     * comunque tutto. Dal più vecchio resta per le domande sull'inizio, che sono quelle da cui lo strumento è nato.
     *
     * <p>Luca, 04/10, con la risposta della chat a <i>«come era la cadenza quando ho iniziato a
     * correre?»</i>: <i>«non ho accesso ai dati specifici»</i>. Era vero, e i dati c'erano: ogni
     * strumento partiva dal più nuovo e si fermava a dieci, e quello del giorno voleva la data, che
     * il coach non sapeva. Questo legge da una data qualunque, o dal principio - in avanti con
     * {@code oldestFirst} -, con ogni cifra dei grafici (<i>«deve valere per tutti i dati presenti nei grafici»</i>).
     * Senza la fine del periodo la lista si ferma a oggi, come i totali: dal più recente, un allenamento con una data
     * futura (un orologio sfasato) sarebbe stato il primo della lista.
     *
     * <p>Le date le scrive il modello e si leggono soltanto, come in {@link #getWorkoutLaps}: una che
     * non si capisce è un errore da ridire, non un giorno indovinato. Al più {@value #MAX_IN_PERIOD}
     * allenamenti, e {@code more} dice se il periodo ne ha altri: si restringe e si rilegge.
     */
    public Map<String, Object> getWorkoutsBetween(String from, String to, String sport, Integer lastMonths,
            Boolean oldestFirst, ToolContext context) {
        UUID userId = userIdFrom(context);
        LocalDate first;
        LocalDate last;
        if (lastMonths != null) {
            // «Negli ultimi tre mesi»: i mesi li conta Java, non il modello.
            if (lastMonths < 1 || lastMonths > MAX_LAST_MONTHS) {
                return Map.of("error", "lastMonths must be between 1 and " + MAX_LAST_MONTHS + ".");
            }
            LocalDate today = clock.today(userId);
            first = today.minusMonths(lastMonths);
            last = today;
        } else {
            try {
                first = isBlank(from) ? null : LocalDate.parse(from.strip());
                last = isBlank(to) ? null : LocalDate.parse(to.strip());
            } catch (java.time.format.DateTimeParseException notADate) {
                return Map.of("error", "Dates must be written as yyyy-MM-dd, for example 2026-04-12.");
            }
        }
        if (first != null && last != null && first.isAfter(last)) {
            return Map.of("error", "The first day comes after the last one.");
        }
        String sportId = null;
        if (!isBlank(sport)) {
            SportType wanted = SportType.normalize(sport.strip());
            if (wanted == SportType.OTHER && !SportType.OTHER.id().equalsIgnoreCase(sport.strip())) {
                return Map.of("error", "Unknown sport: use RUNNING, TRAIL, WALKING, HIKING, CYCLING, "
                        + "SWIMMING, STRENGTH or leave it empty for every sport.");
            }
            sportId = wanted.id();
        }
        java.time.ZoneId zone = clock.zoneOf(userId);
        boolean fromTheStart = Boolean.TRUE.equals(oldestFirst);
        LocalDate until = last == null ? clock.today(userId) : last;
        ActivityFilter filter = new ActivityFilter(sportId, first, until, zone);
        List<ActivitySummary> found = fromTheStart ? activities.oldest(userId, filter, MAX_IN_PERIOD + 1)
                : activities.newest(userId, filter, MAX_IN_PERIOD + 1);
        boolean more = found.size() > MAX_IN_PERIOD;
        noteTheDays(context, first, until);

        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("from", first == null ? "the first workout on record" : first.toString());
        answer.put("to", last == null ? "today" : last.toString());
        answer.put("sport", sportId == null ? "every sport" : sportId);
        answer.put("order", fromTheStart ? "oldest first" : "newest first");
        // I totali del periodo intero, contati dal database su TUTTI gli allenamenti e non sui quindici
        // elencati (04/10, «la ricerca si deve adattare»): per «la mia cadenza media negli ultimi otto
        // mesi» il modello legge una media, invece di farla su righe che possono essere solo una parte.
        java.time.Instant periodStart = first == null ? java.time.Instant.EPOCH : first.atStartOfDay(zone).toInstant();
        java.time.Instant periodEnd = until.plusDays(1).atStartOfDay(zone).toInstant();
        String onlySport = sportId;
        answer.put("periodTotals", activities.periodBySport(userId, periodStart, periodEnd).stream()
                .filter(row -> onlySport == null || onlySport.equals(row.sportType()))
                .map(this::periodRow)
                .toList());
        answer.put("periodTotalsNote", "Totals and averages of EVERY workout of the period, by discipline, counted by"
                + " the server: quote them for any question about the period. Never average the listed workouts,"
                + " which are at most " + MAX_IN_PERIOD + ".");
        answer.put("workouts", withLapCount(userId, found.subList(0, Math.min(found.size(), MAX_IN_PERIOD)), zone));
        answer.put("more", more);
        return answer;
    }

    /**
     * Gli allenamenti nella forma dello strumento, ognuno con quanti lap ha quando ne ha più di uno.
     *
     * <p>Quanti lap, non i lap: dieci allenamenti con i loro lap sarebbero centinaia di righe a ogni
     * domanda. La domanda che li vuole li legge con {@link #getWorkoutLaps}. Una query sola per tutti.
     */
    private List<Map<String, Object>> withLapCount(UUID userId, List<ActivitySummary> workouts,
            java.time.ZoneId zone) {
        List<UUID> ids = workouts.stream().map(ActivitySummary::id).toList();
        Map<UUID, ActivityLaps> laps = activities.lapsOf(userId, ids);
        Map<UUID, app.myono.dto.RunningForm> forms = activities.runningForms(userId, ids);
        return workouts.stream().map(row -> {
            Map<String, Object> shape = toToolShape(row, zone);
            ActivityLaps these = laps.get(row.id());
            if (these != null && these.laps().size() > 1) {
                shape.put("lapCount", these.laps().size());
            }
            putForm(shape, forms.get(row.id()));
            return shape;
        }).toList();
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    /**
     * Gli allenamenti di un giorno, nel fuso dell'atleta, con i loro lap (Luca, 25/09: <i>«E il coach
     * deve leggerli»</i>). Per la domanda su un allenamento che non è di oggi: «com'è andata la corsa
     * di martedì?». La data la scrive il modello, e si legge soltanto: una che non si capisce è un
     * errore da ridire, non un giorno indovinato.
     */
    public Map<String, Object> getWorkoutLaps(String date, ToolContext context) {
        UUID userId = userIdFrom(context);
        LocalDate day;
        try {
            day = LocalDate.parse(date == null ? "" : date.strip());
        } catch (java.time.format.DateTimeParseException notADate) {
            return Map.of("error", "The date must be written as yyyy-MM-dd, for example 2026-09-23.");
        }
        java.time.ZoneId zone = clock.zoneOf(userId);
        List<ActivitySummary> thatDay = activities.newest(userId, new ActivityFilter(null, day, day, zone));
        noteTheDays(context, day, day);
        return Map.of("date", day.toString(), "workouts", withLaps(userId, thatDay, zone));
    }

    /**
     * Gli allenamenti nella forma dello strumento, ognuno con i suoi lap quando ne ha più di uno
     * ({@link LapsForTheCoach}); una query sola per tutti, e l'atleta è nella query.
     */
    private List<Map<String, Object>> withLaps(UUID userId, List<ActivitySummary> workouts,
            java.time.ZoneId zone) {
        List<UUID> ids = workouts.stream().map(ActivitySummary::id).toList();
        Map<UUID, ActivityLaps> laps = activities.lapsOf(userId, ids);
        Map<UUID, app.myono.dto.RunningForm> forms = activities.runningForms(userId, ids);
        return workouts.stream().map(row -> {
            Map<String, Object> shape = toToolShape(row, zone);
            Map<String, Object> these = LapsForTheCoach.toolShape(laps.get(row.id()));
            if (!these.isEmpty()) {
                shape.put("laps", these);
            }
            putForm(shape, forms.get(row.id()));
            return shape;
        }).toList();
    }

    /**
     * Il tempo di contatto, l'oscillazione e il rapporto verticale di una corsa, accanto alle sue altre cifre (15/10):
     * c'erano dal 14/10, e la riga del coach non li portava. Su ogni riga, perché il confronto che spiega una corsa è
     * fra corse - 280 millisecondi a terra al passo lento, 230 a quello veloce.
     */
    private static void putForm(Map<String, Object> shape, app.myono.dto.RunningForm form) {
        Map<String, Object> averages = WorkoutStretches.formShape(form);
        if (!averages.isEmpty()) {
            shape.put("runningForm", averages);
        }
    }

    /**
     * Un allenamento letto da dentro (Luca, 15/10: <i>«il coach deve andare nel dettaglio e analizzare i dati di
     * corsa importati o caricati»</i>): le cifre di ogni riga, i lap, e poi le zone del cuore, le tre misure della
     * corsa e l'allenamento a tratti, con la prima metà contro la seconda ({@link WorkoutStretches}). Gli
     * allenamenti di un giorno, al più {@link #MOST_READ_INSIDE} letti da dentro: ognuno sono sette serie.
     */
    public Map<String, Object> getWorkoutAnalysis(String date, ToolContext context) {
        UUID userId = userIdFrom(context);
        LocalDate day;
        try {
            day = LocalDate.parse(date == null ? "" : date.strip());
        } catch (java.time.format.DateTimeParseException notADate) {
            return Map.of("error", "The date must be written as yyyy-MM-dd, for example 2026-09-23.");
        }
        java.time.ZoneId zone = clock.zoneOf(userId);
        List<ActivitySummary> thatDay = activities.newest(userId, new ActivityFilter(null, day, day, zone));
        noteTheDays(context, day, day);
        List<Map<String, Object>> workouts = withLaps(userId, thatDay, zone);
        List<Map<String, Object>> read = new ArrayList<>();
        for (int i = 0; i < workouts.size(); i++) {
            Map<String, Object> shape = new LinkedHashMap<>(workouts.get(i));
            if (i < MOST_READ_INSIDE) {
                shape.putAll(WorkoutStretches.toolShape(activities.inside(thatDay.get(i).id(), userId)));
            }
            read.add(shape);
        }
        // E le sedute di palestra dell'app di quel giorno lette per intero (07/11, Luca: «Il coach deve leggere anche contenuto
        // allenamento del passato» e «allarga un giorno letto da dentro a 6 mesi»): ogni esercizio con le serie fatte, chili per
        // ripetizioni, e il recupero. Fino ad allora una palestra arrivava con le sole cifre dell'attività, e in chat il coach
        // diceva di non poter leggere i carichi del test di forza. Entro i sei mesi della memoria lunga; più indietro no.
        List<Map<String, Object>> gym = List.of();
        if (workoutSessions != null && !day.isBefore(clock.today(userId).minusDays(LongMemory.DAYS))) {
            gym = workoutSessions.findByUserIdAndFinishedAtIsNotNullAndStartedAtBetweenOrderByStartedAtAsc(userId,
                    day.atStartOfDay(zone).toInstant(), day.plusDays(1).atStartOfDay(zone).toInstant()).stream()
                    .limit(MOST_READ_INSIDE).map(CoachTools::gymInside).toList();
        }
        return gym.isEmpty() ? Map.of("date", day.toString(), "workouts", read)
                : Map.of("date", day.toString(), "workouts", read, "gymSessions", gym);
    }

    /**
     * Una seduta di palestra dell'app letta da dentro (07/11): la scheda, e ogni esercizio con le serie fatte come le legge un
     * allenatore - «80×5», il recupero, la nota. Le serie non fatte non ci sono, e un esercizio senza serie fatte nemmeno. Corta
     * apposta: un esercizio è una riga, non un oggetto per serie, perché sei mesi di domande non devono pagare il formato.
     */
    static Map<String, Object> gymInside(WorkoutSession session) {
        List<String> exercises = new ArrayList<>();
        for (WorkoutExerciseLog exercise : session.getExercises()) {
            List<String> done = exercise.getSets().stream().filter(WorkoutSetLog::isCompleted)
                    .map(CoachTools::setOf).toList();
            if (done.isEmpty()) {
                continue;
            }
            Short rest = exercise.getSets().stream().map(WorkoutSetLog::getRestSeconds).filter(java.util.Objects::nonNull)
                    .findFirst().orElse(exercise.getSets().stream().map(WorkoutSetLog::getPlannedRestSeconds)
                            .filter(java.util.Objects::nonNull).findFirst().orElse(null));
            String note = trim(exercise.getNote());
            exercises.add(app.myono.model.ExerciseVariant.named(exercise.getExerciseName(), exercise.getVariant())
                    + ": " + String.join(", ", done)
                    + (rest == null ? "" : " · rest " + rest + "s") + (note.isEmpty() ? "" : " · note: " + note));
        }
        Map<String, Object> shape = new LinkedHashMap<>();
        shape.put("schedule", session.getPlanName());
        shape.put("exercises", exercises);
        String note = trim(session.getNotes());
        if (!note.isEmpty()) {
            shape.put("sessionNote", note);
        }
        return shape;
    }

    /** Una serie fatta: «80×5», «×12» a corpo libero, «80 kg» senza ripetizioni scritte. */
    private static String setOf(WorkoutSetLog set) {
        String kg = set.getWeightKg() == null || set.getWeightKg().signum() == 0 ? ""
                : set.getWeightKg().stripTrailingZeros().toPlainString();
        String reps = set.getReps() == null ? "" : set.getReps().strip();
        if (reps.isEmpty()) {
            return kg.isEmpty() ? "done" : kg + " kg";
        }
        return kg + "×" + reps;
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
        java.time.ZoneId zone = clock.zoneOf(userId);
        noteTheDays(context, previousStart.atZone(zone).toLocalDate(), now.atZone(zone).toLocalDate());

        return Map.of(
                "periodDays", window,
                "current", current,
                "previous", previous,
                "deltaDistancePercent", percentChange(previous.get("distanceKm"), current.get("distanceKm")),
                "deltaRunningPacePercent",
                percentChange(previous.get("runningPaceSecPerKm"), current.get("runningPaceSecPerKm")));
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

    /** Le parole di tre lettere o più, senza punteggiatura e senza maiuscole. */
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
                "sessionsLast7Days", sessionsInTheLastWeek(userId));
    }

    /**
     * The workouts of the last seven days, counted by the database.
     *
     * <p>It was the length of the home's list - the five most recent workouts, of any date: an
     * athlete idle for two months had «5 sessions in the last 7 days», and one with nine had five
     * (scan round 3, C-4). The same query as {@link #comparePeriods}, over seven days.
     */
    private int sessionsInTheLastWeek(UUID userId) {
        Instant now = Instant.now();
        return activities.periodBySport(userId, now.minus(Duration.ofDays(7)), now).stream()
                .mapToInt(ActivityQueryRepository.SportPeriod::sessions)
                .sum();
    }

    public Map<String, Object> getGymTrainingContext(ToolContext context) {
        UUID userId = userIdFrom(context);
        List<WorkoutSession> recent = workoutSessions.findByUserIdAndSportOrderByStartedAtDesc(
                userId, app.myono.model.SportType.STRENGTH, PageRequest.of(0, MAX_RECENT_GYM_SESSIONS));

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

    /**
     * Writes down the days a tool read in full, when the caller supplied a list for them
     * ({@link #READ_KEY}). Absent on the surfaces that write nothing under an answer, where it does
     * nothing - like {@link #collectorFrom}.
     *
     * @param from the first day, or null for the first workout on record
     */
    @SuppressWarnings("unchecked")
    static void noteTheDays(ToolContext context, LocalDate from, LocalDate to) {
        Object read = context == null ? null : context.getContext().get(READ_KEY);
        if (read instanceof List<?> list && to != null) {
            ((List<LookedAt.Days>) list).add(new LookedAt.Days(from, to));
        }
    }

    /**
     * Reads the athlete's id from the execution context.
     *
     * @throws IllegalStateException when it is missing, which would mean a tool ran outside a
     *     properly prepared request. Failing loudly is the only safe response: continuing would
     *     mean running a query with no idea whose data it touches
     */
    static UUID userIdFrom(ToolContext context) {
        Object userId = context == null ? null : context.getContext().get(USER_ID_KEY);
        if (!(userId instanceof UUID id)) {
            throw new IllegalStateException("Tool executed without an athlete in the context");
        }
        return id;
    }

    /**
     * One period, counted by the database: all its workouts, their distance, and one row per
     * discipline. The pace compared is running's alone - a walk has a pace too, and averaged with the
     * runs it made faster running read as a slower athlete (scan round 3, C-2).
     */
    private Map<String, Object> summarise(UUID userId, Instant from, Instant to) {
        List<ActivityQueryRepository.SportPeriod> sports = activities.periodBySport(userId, from, to);
        Double runningPace = sports.stream()
                .filter(sport -> "RUNNING".equals(sport.sportType()))
                .map(ActivityQueryRepository.SportPeriod::paceSecondsPerKm)
                .filter(java.util.Objects::nonNull)
                .findFirst().orElse(null);

        Map<String, Object> period = new java.util.LinkedHashMap<>();
        period.put("sessions", sports.stream().mapToInt(ActivityQueryRepository.SportPeriod::sessions).sum());
        period.put("distanceKm", round(sports.stream()
                .mapToDouble(ActivityQueryRepository.SportPeriod::distanceMeters).sum() / 1000.0));
        period.put("runningPaceSecPerKm", runningPace == null ? "unknown" : round(runningPace));
        period.put("bySport", sports.stream().map(this::periodRow).toList());
        return period;
    }

    /**
     * One discipline over a period, as the tools hand it over: the totals, and the averages of every
     * figure the workout page charts that some workout of the period recorded - absent rather than
     * "unknown" for those, as on a single workout. One shape for the comparison of two periods and for
     * the totals of a period read with {@link #getWorkoutsBetween} (04/10), so the two cannot say the
     * same month in two ways.
     */
    private Map<String, Object> periodRow(ActivityQueryRepository.SportPeriod sport) {
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("sport", sport.sportType());
        row.put("sessions", sport.sessions());
        row.put("distanceKm", round(sport.distanceMeters() / 1000.0));
        // Niente passo per uno sport «Altro» (15/11): dal vivo puo' avere i km del GPS - un motocross a 50 km/h -, e
        // «72 secondi al chilometro» il coach lo leggerebbe come una corsa. Ha i km e il tempo.
        if (SportType.normalize(sport.sportType()) != SportType.OTHER) {
            row.put("paceSecPerKm", sport.paceSecondsPerKm() == null ? "unknown" : round(sport.paceSecondsPerKm()));
        }
        row.put("avgHeartRateBpm", sport.avgHeartRate() == null ? "unknown" : sport.avgHeartRate());
        if (sport.movingSeconds() != null && sport.movingSeconds() > 0) {
            row.put("movingTime", Durations.asWritten((int) Math.min(Integer.MAX_VALUE, sport.movingSeconds())));
        }
        if (sport.maxHeartRate() != null) {
            row.put("maxHeartRateBpm", sport.maxHeartRate());
        }
        Double cadence = Cadence.asRead(sport.sportType(), sport.avgCadence());
        if (cadence != null && cadence > 0) {
            long read = Math.round(cadence);
            switch (Cadence.unitFor(sport.sportType())) {
                case STEPS -> row.put("avgCadenceStepsPerMinute", read);
                case RPM -> row.put("avgCadenceRpm", read);
                case PER_MINUTE -> row.put("avgCadencePerMinute", read);
            }
        }
        if (sport.avgPowerWatts() != null) {
            row.put("avgPowerWatts", sport.avgPowerWatts());
        }
        if (sport.maxPowerWatts() != null) {
            row.put("maxPowerWatts", sport.maxPowerWatts());
        }
        if (sport.climbMeters() != null && sport.climbMeters() >= 1) {
            row.put("elevationGainMetres", Math.round(sport.climbMeters()));
        }
        return row;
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

    /** One workout as every tool hands it to the coach; also the race's own run in {@link CoachLongView}. */
    static Map<String, Object> toToolShape(ActivitySummary row, java.time.ZoneId zone) {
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

        // Every other figure the workout page charts, when the device recorded it: the maximum heart
        // rate, the cadence, the power and the climb (Luca, 04/10: «deve valere per tutti i dati
        // presenti nei grafici»).
        //
        // The cadence was first, reported by Davide, who asked the chat to read his and was told it
        // had no access to it. It was telling the truth: the number was in the database and on the
        // dashboard's comment about the same run, and this shape - which is everything the chat's
        // coach is ever shown about a workout - carried date, sport, distance, duration, pace and
        // heart rate. Two paths to one coach, and only one of them could see it.
        //
        // Absent rather than "unknown" when there is nothing: a key present on every row teaches the
        // model that the figure exists for every workout, and it then explains its absence to the
        // athlete on rides and swims where it was never expected.
        if (row.maxHeartRate() != null && row.maxHeartRate() > 0) {
            shape.put("maxHeartRateBpm", row.maxHeartRate());
        }
        addCadence(shape, row);
        if (row.avgPowerWatts() != null && row.avgPowerWatts() > 0) {
            shape.put("avgPowerWatts", row.avgPowerWatts());
        }
        if (row.maxPowerWatts() != null && row.maxPowerWatts() > 0) {
            shape.put("maxPowerWatts", row.maxPowerWatts());
        }
        if (row.elevationGainMeters() != null && row.elevationGainMeters() >= 1) {
            shape.put("elevationGainMetres", Math.round(row.elevationGainMeters()));
        }
        return shape;
    }

    /**
     * The cadence as the athlete reads it, in the unit of the sport, and the stride where it means
     * something.
     *
     * <p>Through {@link Cadence}, the only place the per-leg doubling lives: a device stores 88 for a
     * runner turning over at 176, and a coach handed 88 against a 170–180 target gives precise,
     * confident, wrong advice. The workout page and its chart read it from the same class, so the
     * chat and the page cannot disagree about one run.
     *
     * <p>Every sport on foot is stored per leg, not only running. This handed a trail run's 82 to the
     * coach as {@code avgCadenceRpm: 82}, half of what the chart beside it showed (04/10, with «tutti
     * i dati presenti nei grafici»): the unit now comes from the sport, as it does for the chart.
     */
    private static void addCadence(Map<String, Object> shape, ActivitySummary row) {
        Integer read = Cadence.asRead(row.sportType(), row.avgCadence());
        if (read == null) {
            return;
        }
        switch (Cadence.unitFor(row.sportType())) {
            case STEPS -> {
                shape.put("cadenceStepsPerMinute", read);
                Double stride = RunningForm.strideMetres(read, row.distanceMeters(), row.durationSeconds());
                if (stride != null) {
                    shape.put("strideLengthMetres", round(stride * 100) / 100.0);
                }
            }
            case RPM -> shape.put("avgCadenceRpm", read);
            case PER_MINUTE -> shape.put("avgCadencePerMinute", read);
        }
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
