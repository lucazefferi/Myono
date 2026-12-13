package app.myono.service;

import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteProfile;
import app.myono.dto.HeartPreview;
import app.myono.dto.LastSessionCard;
import app.myono.dto.MuscleMap;
import app.myono.dto.Person;
import app.myono.dto.ProfileRecap;
import app.myono.model.Sex;
import app.myono.model.SportType;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.TelemetryQueryRepository;
import app.myono.repository.UserDisciplineRepository;

/**
 * What a follower sees of another athlete's training (13/12): the age, the declared disciplines and the newest workouts,
 * with the muscle map of a gym session and the heart-rate line of the rest. Only for someone who follows them: the
 * decision is here, on the {@link Person} the viewer may see, and every read below is by the athlete's own id.
 */
@Service
public class ProfileRecapService {

    /** One page of «Tutti gli allenamenti», like every list of the app. */
    public static final int A_PAGE = HistoryAndRecordsService.A_PAGE;

    /** One page of a followed athlete's workouts. */
    public record WorkoutsPage(List<LastSessionCard> workouts, int page, boolean more) {

        public WorkoutsPage {
            workouts = List.copyOf(workouts);
        }
    }

    private final ActivityQueryRepository activities;
    private final TelemetryQueryRepository telemetry;
    private final UserDisciplineRepository disciplines;
    private final UserService users;
    private final MuscleWork muscles;
    private final AthleteClock clock;

    public ProfileRecapService(ActivityQueryRepository activities, TelemetryQueryRepository telemetry,
            UserDisciplineRepository disciplines, UserService users, MuscleWork muscles, AthleteClock clock) {
        this.activities = activities;
        this.telemetry = telemetry;
        this.disciplines = disciplines;
        this.users = users;
        this.muscles = muscles;
        this.clock = clock;
    }

    /** Whether the viewer may see the person's training: they follow them, and neither blocked the other. */
    public static boolean mayWatch(Person person) {
        return person.iFollow() && !person.iBlocked();
    }

    /** The profile's recap for the viewer: hidden for anybody who does not follow the person. */
    public ProfileRecap recap(UUID viewer, Person person) {
        if (!mayWatch(person) || person.id().equals(viewer)) {
            return ProfileRecap.hidden();
        }
        AthleteProfile profile = profileOf(person.id());
        Integer age = profile == null ? null : ageOn(profile.birthDate(), clock.today(viewer));
        List<String> sports = new ArrayList<>();
        for (AthleteDiscipline discipline : disciplines.findFor(person.id())) {
            sports.add(discipline.sport().name());
        }
        WorkoutsPage newest = read(person.id(), profile, 0, ProfileRecap.SHOWN);
        return new ProfileRecap(true, age, sports, newest.workouts(), newest.more());
    }

    /** One page of «Tutti gli allenamenti»; empty for anybody who does not follow the person. */
    public WorkoutsPage workouts(UUID viewer, Person person, int page) {
        if (!mayWatch(person) || person.id().equals(viewer)) {
            return new WorkoutsPage(List.of(), 0, false);
        }
        int from = Math.max(0, page);
        return read(person.id(), profileOf(person.id()), from, A_PAGE);
    }

    /** One page of workouts with their muscle maps and heart-rate lines: three reads, whatever the page holds. */
    private WorkoutsPage read(UUID athlete, AthleteProfile profile, int page, int size) {
        List<ActivitySummary> rows = activities.findNewestPage(athlete, page * size, size + 1);
        boolean more = rows.size() > size;
        if (more) {
            rows = rows.subList(0, size);
        }
        List<UUID> gym = new ArrayList<>();
        List<UUID> others = new ArrayList<>();
        for (ActivitySummary row : rows) {
            if (row.inAppSessionId() != null && isGym(row)) {
                gym.add(row.inAppSessionId());
            } else {
                others.add(row.id());
            }
        }
        Map<UUID, MuscleMap> maps = gym.isEmpty() ? Map.of()
                : muscles.ofSessions(athlete, gym, profile == null ? null : profile.weightKg(),
                        profile != null && profile.sex() == Sex.FEMALE);
        Map<UUID, List<TelemetryQueryRepository.Sample>> beats = others.isEmpty() ? Map.of()
                : telemetry.heartRatesOf(athlete, others);
        List<LastSessionCard> cards = new ArrayList<>();
        for (ActivitySummary row : rows) {
            LastSessionCard card = new LastSessionCard(row, null, null, null);
            MuscleMap map = row.inAppSessionId() == null ? null : maps.get(row.inAppSessionId());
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
        return new WorkoutsPage(cards, page, more);
    }

    private static boolean isGym(ActivitySummary row) {
        return SportType.normalize(row.sportType()) == SportType.STRENGTH;
    }

    /** The person's profile, for the age and the muscle map's body; null if it cannot be read. */
    private AthleteProfile profileOf(UUID athlete) {
        try {
            return users.getProfile(athlete);
        } catch (RuntimeException noProfile) {
            return null;
        }
    }

    /** The age on a day, or null without a birth date. */
    static Integer ageOn(LocalDate birthDate, LocalDate day) {
        return birthDate == null ? null : Period.between(birthDate, day).getYears();
    }
}
