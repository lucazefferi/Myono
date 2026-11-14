package app.myono.service;

import java.time.format.DateTimeFormatter;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.ActivityFilter;
import app.myono.dto.ActivitySummary;
import app.myono.dto.GymCoachReply;
import app.myono.dto.WorkoutRating;
import app.myono.model.Activity;
import app.myono.model.WorkoutEffectiveness;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.ActivityRepository;

/**
 * How good a workout was <em>for this athlete</em>, as a word on the last-session card.
 *
 * <p>The request, in the athlete's own example: their best 5 km is under 6:00/km, the run on the
 * card averaged 6:32/km, and it went 6 km — a kilometre further than they usually run. Slower in
 * absolute terms and a good session for them. Distance, pace and heart rate cannot say that on their
 * own; it takes their recent sessions in the same sport and the direction those are heading, which is
 * a judgement. So the coach makes it, and it is one word from a fixed ladder rather than a sentence:
 * the card has room for a figure, not a paragraph, and the paragraph is already under it.
 *
 * <p><b>Once per workout, and then never again.</b> The grade is stored on the activity row. A
 * session that is over cannot change, so a grade that moved between two page loads would be telling
 * the athlete something about our arithmetic rather than about their training — and a dashboard
 * opened ten times a day would cost ten completions. It is written on the first visit that sees the
 * card, from the advice allowance rather than the athlete's own interactions (they did not ask for
 * it), and recorded in the daily ledger like every other call.
 *
 * <p><b>No history, no grade.</b> Fewer than two comparable sessions and there is nothing to judge
 * against, so nothing is asked and nothing is shown: the card leaves a metric out rather than
 * printing a dash, and that rule is what keeps this honest for a new account. The same applies when
 * the coach answers with something that is not one of the five words — see
 * {@link WorkoutEffectiveness#readFrom}.
 */
@Service
public class WorkoutEffectivenessService {

    /** The wording used when the grade cannot be produced. Shared with the box comments' page. */
    private static final OneShotCoach.ErrorKeys ERRORS =
            OneShotCoach.ErrorKeys.under("dashboard.comment.error");

    /** The feature tag this call is recorded under, for the metric breakdown and the ledger. */
    private static final String FEATURE = "effectiveness";

    /**
     * How many earlier sessions in the same sport the coach is shown.
     *
     * <p>Eight is about a month for somebody training twice a week and about a fortnight for
     * somebody training four times. Enough for a direction to be visible, few enough that the prompt
     * does not grow with the account.
     */
    static final int COMPARISON_SESSIONS = 8;

    /**
     * The fewest earlier sessions this will grade against.
     *
     * <p>Two, because one is not a trend. With a single previous run the only available judgement is
     * against a general standard, and a general standard is exactly what the athlete said the grade
     * must not be.
     */
    static final int MIN_HISTORY = 2;

    /**
     * The rules. Short on purpose: the answer is one word, and every extra sentence here is an
     * invitation to write a paragraph instead.
     *
     * <p>"Against this athlete" is the whole instruction. A model handed a 6:32/km run with no other
     * framing grades it against runners in general and answers POOR, which is the wrong answer to
     * the question the card is asking.
     */
    private static final String RULES = app.myono.util.TextTemplate.fill("""
            You are Myono, the coach in the Myono app, grading how effective ONE training session
            was for this athlete.

            Answer with exactly one word from this ladder and nothing else:
            %s

            RULES
            - Judge the session against THIS athlete's own recent sessions in the same sport and the
              direction those are heading. Never against a general standard, and never against what
              some other athlete could do.
            - Further than usual at a slightly easier pace is progress, not a worse session. Shorter
              and slower than usual is not progress. Weigh distance, pace and heart rate together.
            - A session in line with a rising trend is worth more than the same session in a
              stalling one.
            - Do not explain, do not add punctuation, do not write a sentence. One word.
            """, WorkoutEffectiveness.ladder()) + TrailReading.INSTRUCTIONS;

    private final ActivityRepository activities;
    private final ActivityQueryRepository history;
    private final OneShotCoach coach;
    private final AthleteClock clock;
    /** Le note aperte: una corsa lenta con la gamba dolorante non è una corsa andata male. */
    private final AthleteNotes notes;

    /** Chi è l'atleta (07/11), o null nelle prove che costruiscono il servizio a mano. */
    private final AthleteBasics basics;

    /**
     * Workouts whose grade came back unreadable or withheld in the last day, by athlete and workout.
     *
     * <p>Scan S-054: a reply that is none of the five words was not stored and not remembered, so
     * the card offered to ask on every load of the home and every load cost a completion, until the
     * advice allowance ran out - S-001's shape, in small. Remembered for a day, in memory: cheap to
     * lose (a restart costs one more question), bounded in size and time like every cache here, and
     * the key names the athlete.
     */
    private final com.github.benmanes.caffeine.cache.Cache<String, Boolean> unreadable =
            com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
                    .maximumSize(10_000)
                    .expireAfterWrite(java.time.Duration.ofDays(1))
                    .build();

    /** Senza il blocco del profilo: le prove che costruiscono il servizio a mano. */
    public WorkoutEffectivenessService(ActivityRepository activities,
            ActivityQueryRepository history, OneShotCoach coach, AthleteClock clock,
            AthleteNotes notes) {
        this(activities, history, coach, clock, notes, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public WorkoutEffectivenessService(ActivityRepository activities,
            ActivityQueryRepository history, OneShotCoach coach, AthleteClock clock,
            AthleteNotes notes, AthleteBasics basics) {
        this.basics = basics;
        this.notes = notes;
        this.activities = activities;
        this.history = history;
        this.coach = coach;
        this.clock = clock;
    }

    /**
     * What the card should show for one workout: the grade on file, or whether to ask for one.
     *
     * <p>The "whether" is decided here rather than on the page, and it costs the history query only
     * while a workout is ungraded. A tile that posted on every load to be told there is not enough
     * history would be a request on every visit for the rest of the account's life.
     */
    @Transactional(readOnly = true)
    public WorkoutRating ratingFor(UUID userId, ActivitySummary workout) {
        if (userId == null || workout == null) {
            return WorkoutRating.none();
        }
        // The grade travels on the row the caller already read. It used to be fetched with
        // findByIdAndUserId - a second read, by primary key, of the row this summary was built from -
        // and the last-session card does this for every workout it draws. Two queries a workout on
        // the busiest page in the application, for a column that was already in the result set.
        if (workout.effectiveness() != null) {
            return WorkoutRating.of(workout.effectiveness());
        }
        // Only for an ungraded workout, which is the case that ends the first time it is looked at.
        return comparableTo(userId, workout.sportType(), workout.startTime()).size() >= MIN_HISTORY
                ? WorkoutRating.worthAsking()
                : WorkoutRating.none();
    }

    /**
     * The grade for one workout, asking the coach for it if it has not been written yet.
     *
     * <p>Not transactional, deliberately. The model call takes seconds, and holding a database
     * connection open across it is how a handful of dashboards exhausts the pool. The read and the
     * one-column write are each their own short transaction.
     *
     * @return the grade, or null when there is nothing to show — an id that is not this athlete's, a
     *     session with too little history behind it, or a coach who could not answer
     */
    public WorkoutEffectiveness grade(UUID userId, UUID activityId) {
        if (userId == null || activityId == null) {
            return null;
        }
        // By id *and* user. The id arrives in a URL, so this is the line that stops one athlete
        // grading - and paying for - another athlete's workout.
        Activity workout = activities.findByIdAndUserId(activityId, userId).orElse(null);
        if (workout == null) {
            return null;
        }
        if (workout.getEffectiveness() != null) {
            return workout.getEffectiveness();
        }
        String askedToday = userId + ":" + activityId;
        if (unreadable.getIfPresent(askedToday) != null) {
            return null;
        }

        List<ActivitySummary> earlier = comparableTo(userId, workout);
        if (earlier.size() < MIN_HISTORY) {
            return null;
        }

        GymCoachReply reply = coach.askForAdvice(
                userId, FEATURE, RULES, contextFor(userId, workout, earlier), ERRORS);
        if (!reply.isAnswered()) {
            // A withheld answer was paid for, and whatever made the check withhold it is still there
            // on the next visit: remembered like an unreadable one, or every load of the home paid
            // again (scan, giro 5). A refusal of the budget or a provider that is down costs nothing,
            // and is asked again.
            if (CoachTopicPolicy.WITHHELD_KEY.equals(reply.messageKey())) {
                unreadable.put(askedToday, Boolean.TRUE);
            }
            return null;
        }
        // The model's own words never reach the page: they are matched against the ladder and what
        // is rendered is our message for the step that matched. So an answer that is a sentence, a
        // refusal or a word in the wrong language costs the tile and nothing else.
        WorkoutEffectiveness grade = WorkoutEffectiveness.readFrom(reply.safeHtml()).orElse(null);
        if (grade != null) {
            activities.recordEffectiveness(activityId, userId, grade);
        } else {
            unreadable.put(askedToday, Boolean.TRUE);
        }
        return grade;
    }

    /**
     * The athlete's earlier sessions in the same sport, newest first.
     *
     * <p>Strictly earlier by start time rather than "everything but this row". Workouts do not
     * arrive in the order they happened — an imported history lands a fortnight at once, and a file
     * uploaded today can be last month's race — so "the rows above this one in the list" is not the
     * same set as "what this session came after", and only the second one is a trend.
     */
    private List<ActivitySummary> comparableTo(UUID userId, Activity workout) {
        return comparableTo(userId, workout.getSportType(), workout.getStartTime());
    }

    /**
     * The same earlier sessions, for a caller holding a summary rather than the entity.
     *
     * <p>Two callers, one query, and only the two fields it actually reads: the discipline it filters
     * by and the moment it compares against. Taking an {@code Activity} here would mean loading one
     * to ask a question about a row already in hand.
     */
    private List<ActivitySummary> comparableTo(UUID userId, String sportType, Instant startTime) {
        // Lo sport e il suo gemello (13/10): un trail si paragona anche con le corse, un trekking con le camminate. Di
        // trail Luca ne aveva pochi, e il voto non arrivava mai. Due letture limitate, unite per data.
        List<String> sports = new java.util.ArrayList<>(List.of(sportType));
        app.myono.model.SportType twin = app.myono.model.SportType.normalize(sportType).twin();
        if (twin != null) {
            sports.add(twin.id());
        }
        return sports.stream()
                .flatMap(sport -> history.findNewest(userId, new ActivityFilter(sport, null, null, null),
                        COMPARISON_SESSIONS + 1).stream())
                .filter(row -> row.startTime().isBefore(startTime))
                .distinct()
                .sorted(java.util.Comparator.comparing(ActivitySummary::startTime).reversed())
                .limit(COMPARISON_SESSIONS)
                .toList();
    }

    /** The session being graded, then the ones it is being graded against. */
    private String contextFor(UUID userId, Activity workout, List<ActivitySummary> earlier) {
        StringBuilder text = new StringBuilder("THE SESSION TO GRADE\n");
        appendWorkout(text, userId, workout);
        text.append("\nTHEIR EARLIER ").append(workout.getSportType())
                .append(app.myono.model.SportType.normalize(workout.getSportType()).twin() == null ? ""
                        : " AND " + app.myono.model.SportType.normalize(workout.getSportType()).twin().id())
                .append(" SESSIONS, newest first\n");
        earlier.forEach(row -> appendEarlier(text, userId, row));
        // "Tutti devono leggere tutte le note": il voto e' un giudizio su QUESTO atleta, e «ho mal
        // di gamba» cambia che cosa vuol dire un passo lento. Vedi AthleteNotes.
        notes.appendTo(text, userId, clock.today(userId), clock.zoneOf(userId));
        // E chi è (07/11): lo stesso passo è un'altra cosa a 25 e a 55 anni, da sedentario o da atleta.
        if (basics != null) {
            basics.appendTo(text, userId, clock.today(userId));
        }
        return text.toString();
    }

    private void appendWorkout(StringBuilder text, UUID userId, Activity workout) {
        text.append("- Sport: ").append(workout.getSportType()).append('\n');
        text.append("- When: ").append(onDay(userId, workout.getStartTime())).append('\n');
        if (workout.getWorkSeconds() != null) {
            text.append("- Duration: ").append(workout.getWorkSeconds() / 60)
                    .append(" minutes\n");
        }
        if (workout.getDistanceMeters() != null
                && workout.getDistanceMeters().signum() > 0) {
            text.append("- Distance: ").append(kilometres(workout.getDistanceMeters().doubleValue()))
                    .append(" km\n");
        }
        if (workout.getAvgPaceSecondsPerKm() != null
                && workout.getAvgPaceSecondsPerKm().signum() > 0) {
            text.append("- Average pace: ")
                    .append(pace(workout.getAvgPaceSecondsPerKm().doubleValue()))
                    .append(" per km\n");
        }
        if (workout.getAvgHr() != null) {
            text.append("- Average heart rate: ").append(workout.getAvgHr()).append(" bpm\n");
        }
        // La salita, per il trail (16/10): il passo di un trail si legge con lei, non contro quello della strada.
        if (workout.getElevationGainMeters() != null && workout.getElevationGainMeters().signum() > 0) {
            text.append("- Climb: ").append(workout.getElevationGainMeters().setScale(0, java.math.RoundingMode.HALF_UP)
                    .toPlainString()).append(" m\n");
        }
    }

    private void appendEarlier(StringBuilder text, UUID userId, ActivitySummary row) {
        // Lo sport su ogni riga (16/10): da quando il trail si paragona anche con le corse, l'elenco ha i due, e senza
        // dire quale il modello leggeva un trail lento contro una corsa su strada.
        text.append("- ").append(row.sportType()).append(", ").append(onDay(userId, row.startTime()));
        if (row.distanceMeters() != null && row.distanceMeters() > 0) {
            text.append(", ").append(kilometres(row.distanceMeters())).append(" km");
        }
        if (row.durationSeconds() != null) {
            text.append(", ").append(row.durationSeconds() / 60).append(" min");
        }
        if (row.describePace() != null) {
            text.append(", ").append(row.describePace()).append(" per km");
        }
        if (row.avgHeartRate() != null) {
            text.append(", ").append(row.avgHeartRate()).append(" bpm");
        }
        if (row.elevationGainMeters() != null && row.elevationGainMeters() >= 1) {
            text.append(", climb ").append(Math.round(row.elevationGainMeters())).append(" m");
        }
        text.append('\n');
    }

    /** The date as the athlete lived it, so "yesterday" in the prompt means what they think it does. */
    private String onDay(UUID userId, java.time.Instant when) {
        return DateTimeFormatter.ISO_LOCAL_DATE.format(when.atZone(clock.zoneOf(userId)));
    }

    private static String kilometres(double metres) {
        return String.format(Locale.ROOT, "%.1f", metres / 1000);
    }

    /** "6:32" — the same shape the card prints, so the coach and the athlete read one figure. */
    private static String pace(double secondsPerKm) {
        return app.myono.dto.Pace.perKm(secondsPerKm);
    }
}
