package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteProfile;
import app.myono.dto.HeartPreview;
import app.myono.dto.LastSessionCard;
import app.myono.dto.MuscleMap;
import app.myono.model.Sex;
import app.myono.model.SportType;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.ActivityQueryRepository.Owned;
import app.myono.repository.TelemetryQueryRepository;

/**
 * Other athletes' workouts as a follower or the feed shows them (14/12): the card of each with the muscle map of a gym
 * session, the heart-rate line of the rest and the kilos lifted. One place for the profile and the feed, so the two
 * never say a workout differently. The reads go by the owner of each workout: one read of the tonnage for the page, and
 * per athlete on the page one of the heart rates and, for a gym session, one of the muscles - a page has ten workouts.
 */
@Service
public class WorkoutPreviews {

    private final ActivityQueryRepository activities;
    private final TelemetryQueryRepository telemetry;
    private final UserService users;
    private final MuscleWork muscles;

    public WorkoutPreviews(ActivityQueryRepository activities, TelemetryQueryRepository telemetry, UserService users,
            MuscleWork muscles) {
        this.activities = activities;
        this.telemetry = telemetry;
        this.users = users;
        this.muscles = muscles;
    }

    /** The cards of the workouts, in their order. */
    public List<LastSessionCard> of(List<Owned> rows) {
        Map<UUID, List<ActivitySummary>> byOwner = new LinkedHashMap<>();
        List<UUID> sessions = new ArrayList<>();
        List<UUID> owners = new ArrayList<>();
        for (Owned row : rows) {
            byOwner.computeIfAbsent(row.owner(), owner -> new ArrayList<>()).add(row.activity());
            if (row.activity().inAppSessionId() != null) {
                sessions.add(row.activity().inAppSessionId());
                owners.add(row.owner());
            }
        }
        Map<UUID, BigDecimal> lifted = activities.liftedIn(sessions, owners);
        Map<UUID, MuscleMap> maps = new HashMap<>();
        Map<UUID, List<TelemetryQueryRepository.Sample>> beats = new HashMap<>();
        for (Map.Entry<UUID, List<ActivitySummary>> one : byOwner.entrySet()) {
            List<UUID> gym = new ArrayList<>();
            List<UUID> others = new ArrayList<>();
            for (ActivitySummary row : one.getValue()) {
                if (row.inAppSessionId() != null && isGym(row)) {
                    gym.add(row.inAppSessionId());
                } else {
                    others.add(row.id());
                }
            }
            if (!gym.isEmpty()) {
                AthleteProfile profile = profileOf(one.getKey());
                maps.putAll(muscles.ofSessions(one.getKey(), gym, profile == null ? null : profile.weightKg(),
                        profile != null && profile.sex() == Sex.FEMALE));
            }
            if (!others.isEmpty()) {
                beats.putAll(telemetry.heartRatesOf(one.getKey(), others));
            }
        }
        List<LastSessionCard> cards = new ArrayList<>();
        for (Owned owned : rows) {
            ActivitySummary row = owned.activity();
            UUID session = row.inAppSessionId();
            Integer kilos = session == null || !lifted.containsKey(session) ? null
                    : lifted.get(session).setScale(0, RoundingMode.HALF_UP).intValue();
            LastSessionCard card = new LastSessionCard(row, null, null, kilos);
            MuscleMap map = session == null ? null : maps.get(session);
            List<TelemetryQueryRepository.Sample> samples = beats.get(row.id());
            if (map != null) {
                card = card.withMuscles(map);
            } else if (samples != null) {
                card = card.withHeart(HeartPreview.of(
                        samples.stream().map(TelemetryQueryRepository.Sample::offsetSeconds).toList(),
                        samples.stream().map(TelemetryQueryRepository.Sample::value).toList()));
            }
            cards.add(card);
        }
        return cards;
    }

    private static boolean isGym(ActivitySummary row) {
        return SportType.normalize(row.sportType()) == SportType.STRENGTH;
    }

    /** The athlete's profile, for the muscle map's body; null if it cannot be read. */
    private AthleteProfile profileOf(UUID athlete) {
        try {
            return users.getProfile(athlete);
        } catch (RuntimeException noProfile) {
            return null;
        }
    }
}
