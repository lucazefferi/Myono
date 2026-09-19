package app.hybrx.service;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.DistanceProgress;
import app.hybrx.dto.HistoryRow;
import app.hybrx.dto.StoryCard;
import app.hybrx.dto.StoryFacts;
import app.hybrx.exception.NotFoundException;
import app.hybrx.repository.ActivityQueryRepository;
import app.hybrx.repository.StoryFactsRepository;

/**
 * Turns one workout into the words and numbers a share card prints.
 *
 * <p><b>Why the formatting happens here and not in the browser.</b> The card is painted on a
 * canvas, so the last thing to touch these figures is a script — and a script that divides, rounds
 * or converts is a second place where a pace can come out different from the one on the workout's
 * own page. The application already paid for that once: dividing an elapsed duration by a distance
 * told an athlete they had raced at 5:11 when they had run 4:49. So the server sends strings and
 * the script paints them, which is the same rule the coach's prompt follows.
 *
 * <p><b>Two or three figures, never a fixed three.</b> A walk with no measured pace, or a gym
 * session finished before the calorie estimate existed, has one fewer, and the card centres what
 * it has. A column reading "—" on a picture somebody is about to post is worse than no column.
 */
@Service
public class StoryCardService {

    /** The units are written the same way in every language the application speaks. */
    private static final String KM = " km";
    private static final String PER_KM = "/km";
    private static final String KCAL = " kcal";
    private static final String BPM = " bpm";

    private final StoryFactsRepository facts;
    private final ActivityQueryRepository activities;
    private final MessageSource messages;

    public StoryCardService(StoryFactsRepository facts, ActivityQueryRepository activities,
            MessageSource messages) {
        this.facts = facts;
        this.activities = activities;
        this.messages = messages;
    }

    /**
     * The card for one workout of either kind.
     *
     * @throws NotFoundException when the workout does not exist <em>or</em> belongs to somebody
     *     else — the two collapse into one answer on purpose, so a changed id in the address bar
     *     cannot confirm that another athlete's workout exists
     */
    @Transactional(readOnly = true)
    public StoryCard card(HistoryRow.Kind kind, UUID id, UUID userId, Locale locale) {
        StoryFacts found = (kind == HistoryRow.Kind.GYM
                ? facts.gymSession(id, userId)
                : facts.activity(id, userId))
                .orElseThrow(() -> new NotFoundException("No workout " + id + " to share"));

        return new StoryCard(
                found.gym() ? gymStats(found, locale) : activityStats(found, locale),
                found.avgHeartRate() == null ? null : found.avgHeartRate() + BPM,
                !found.gym() && isPersonalBest(id, userId));
    }

    /** Time, sets, calories: what a gym session actually knows about itself. */
    private List<StoryCard.Stat> gymStats(StoryFacts found, Locale locale) {
        List<StoryCard.Stat> stats = new ArrayList<>(3);
        if (found.durationSeconds() != null && found.durationSeconds() > 0) {
            stats.add(stat("story.label.time", DistanceProgress.clock(found.durationSeconds()), locale));
        }
        if (found.setsDone() != null && found.setsDone() > 0) {
            stats.add(stat("story.label.sets", String.valueOf(found.setsDone()), locale));
        }
        if (found.calories() != null && found.calories() > 0) {
            stats.add(stat("story.label.calories", found.calories() + KCAL, locale));
        }
        return List.copyOf(stats);
    }

    /** Distance, time, pace: what a run, a ride or a swim arrives with. */
    private List<StoryCard.Stat> activityStats(StoryFacts found, Locale locale) {
        List<StoryCard.Stat> stats = new ArrayList<>(3);
        if (found.distanceMeters() != null && found.distanceMeters() > 0) {
            stats.add(stat("story.label.distance", kilometres(found.distanceMeters(), locale), locale));
        }
        if (found.durationSeconds() != null && found.durationSeconds() > 0) {
            stats.add(stat("story.label.time", DistanceProgress.clock(found.durationSeconds()), locale));
        }
        if (found.paceSecondsPerKm() != null && found.paceSecondsPerKm() > 0) {
            stats.add(stat("story.label.pace",
                    DistanceProgress.clock((int) Math.round(found.paceSecondsPerKm())) + PER_KM, locale));
        }
        return List.copyOf(stats);
    }

    /**
     * "10,0 km" in Italian and "10.0 km" in English.
     *
     * <p>The separator follows the athlete's language, exactly as the same figure does on the
     * history page — a card that writes it the other way round looks like somebody else's.
     */
    private static String kilometres(double meters, Locale locale) {
        NumberFormat format = NumberFormat.getNumberInstance(locale);
        format.setMinimumFractionDigits(1);
        format.setMaximumFractionDigits(1);
        return format.format(meters / 1000.0) + KM;
    }

    /**
     * Whether this workout is the athlete's fastest at a classic distance.
     *
     * <p>One statement over the account, the same one the history page uses to put the crown on a
     * row: an athlete with a thousand activities has at most four records, and the window functions
     * do the counting in the database. Asking "is this one of them" by id is a lookup in a map of
     * four, not a query of its own.
     */
    private boolean isPersonalBest(UUID activityId, UUID userId) {
        return activities.personalBests(userId).containsKey(activityId);
    }

    private StoryCard.Stat stat(String key, String value, Locale locale) {
        return new StoryCard.Stat(messages.getMessage(key, null, locale), value);
    }
}
