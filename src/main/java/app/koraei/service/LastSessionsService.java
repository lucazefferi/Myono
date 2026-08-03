package app.koraei.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.ActivitySummary;
import app.koraei.dto.AthleteProfile;
import app.koraei.dto.LastSessionCard;
import app.koraei.repository.ActivityQueryRepository;
import app.koraei.repository.WorkoutSessionRepository;

/**
 * The blocks of the last-session card: the newest workout in each discipline the athlete trains.
 *
 * <p>One block was half an answer. An athlete who lifts and runs opened the app the morning after a
 * gym session and saw the gym session; the run their weekly kilometres are measured against was two
 * taps away inside a list. They asked to see both, and "both" is really "one per discipline" — the
 * card cannot know in advance whether that is two, three or one.
 *
 * <p>Here rather than in the controller because a block is four figures from four places — the
 * workout, the athlete's heart-rate zones, the coach's grade, and the sets ticked off in the tracker —
 * and a template that fetches those itself is a page that issues a query per tile.
 */
@Service
public class LastSessionsService {

    /**
     * How far back a discipline counts as one the athlete trains.
     *
     * <p>Thirty days. Without a window a single hike in April would sit on the dashboard for ever
     * under "last session", which is the opposite of what the card is for; with one, a sport that has
     * been dropped drops off by itself and nothing has to be un-declared by hand.
     */
    static final int WINDOW_DAYS = 30;

    /**
     * How many disciplines to draw.
     *
     * <p>Four. Two is the common case (weights and running), three is a triathlete, and beyond four
     * the card stops being "what did I just do" and becomes the history page that is already one tap
     * below it.
     */
    static final int MAX_DISCIPLINES = 4;

    private final ActivityQueryRepository activities;
    private final WorkoutSessionRepository sessions;
    private final WorkoutEffectivenessService effectiveness;
    private final HeartRateZoneCalculator zones;
    private final UserService users;

    public LastSessionsService(ActivityQueryRepository activities,
            WorkoutSessionRepository sessions, WorkoutEffectivenessService effectiveness,
            HeartRateZoneCalculator zones, UserService users) {
        this.activities = activities;
        this.sessions = sessions;
        this.effectiveness = effectiveness;
        this.zones = zones;
        this.users = users;
    }

    /** One block per discipline trained in the last month, the most recently trained one first. */
    @Transactional(readOnly = true)
    public List<LastSessionCard> forAthlete(UUID userId) {
        Instant since = Instant.now().minus(Duration.ofDays(WINDOW_DAYS));
        // The maximum is read once for the whole card rather than per block: it is the same athlete
        // in every one of them, and the zones are derived from their profile rather than stored, so
        // correcting the maximum corrects every figure on the page at once.
        int[] zoneBounds = zoneBoundsFor(userId);

        return activities.latestPerSport(userId, since, MAX_DISCIPLINES).stream()
                .map(workout -> new LastSessionCard(
                        workout,
                        zoneBounds == null ? null : workout.zoneOf(zoneBounds),
                        effectiveness.ratingFor(userId, workout.id()),
                        setsIn(userId, workout)))
                .toList();
    }

    /** The zone floors for this athlete's own maximum, or null when they have not given one. */
    private int[] zoneBoundsFor(UUID userId) {
        try {
            Integer maxHr = users.getProfile(userId).effectiveMaxHr();
            return maxHr == null ? null : zones.zoneBounds(maxHr);
        } catch (RuntimeException noProfile) {
            return null;
        }
    }

    /** The sets ticked off, for a workout tracked here; null for one that arrived from a watch. */
    private Integer setsIn(UUID userId, ActivitySummary workout) {
        if (workout.inAppSessionId() == null) {
            return null;
        }
        return (int) sessions.countCompletedSets(workout.inAppSessionId(), userId);
    }
}
