package app.myono.service;

import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteProfile;
import app.myono.dto.LastSessionCard;
import app.myono.dto.Person;
import app.myono.dto.ProfileRecap;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.ActivityQueryRepository.Owned;
import app.myono.repository.UserDisciplineRepository;

/**
 * What another athlete sees of somebody's training (13/12): the age, the declared disciplines and the newest workouts,
 * with the muscle map of a gym session, the heart-rate line of the rest, the time and the distance or the kilos lifted.
 * Since 14/12 (the feed) for whoever follows them and for everybody else too, unless they keep their workouts from
 * strangers ({@link #mayView}). The decision is here, on the {@link Person} the viewer may see, and every read below is
 * by the athlete's own id.
 */
@Service
public class ProfileRecapService {

    /** One page of «Tutti gli allenamenti», like every list of the app. */
    public static final int A_PAGE = HistoryAndRecordsService.A_PAGE;

    /** One page of an athlete's workouts. */
    public record WorkoutsPage(List<LastSessionCard> workouts, int page, boolean more) {

        public WorkoutsPage {
            workouts = List.copyOf(workouts);
        }
    }

    private final ActivityQueryRepository activities;
    private final UserDisciplineRepository disciplines;
    private final UserService users;
    private final AthleteClock clock;
    private final WorkoutPreviews previews;

    public ProfileRecapService(ActivityQueryRepository activities, UserDisciplineRepository disciplines, UserService users,
            AthleteClock clock, WorkoutPreviews previews) {
        this.activities = activities;
        this.disciplines = disciplines;
        this.users = users;
        this.clock = clock;
        this.previews = previews;
    }

    /** Whether the viewer follows the person and neither blocked the other: who may give a flame (14/12). */
    public static boolean mayWatch(Person person) {
        return person.iFollow() && !person.iBlocked();
    }

    /**
     * Whether the viewer may see the person's training (14/12): neither blocked the other, and the viewer follows them or
     * they do not keep their workouts from strangers - the same rule as «Tutti» in the feed.
     */
    public static boolean mayView(Person person) {
        return !person.iBlocked() && (person.iFollow() || !person.hidesWorkouts());
    }

    /** The profile's recap for the viewer: hidden for anybody who may not see the person's training. */
    public ProfileRecap recap(UUID viewer, Person person) {
        if (!mayView(person) || person.id().equals(viewer)) {
            return ProfileRecap.hidden();
        }
        AthleteProfile profile = profileOf(person.id());
        Integer age = profile == null ? null : ageOn(profile.birthDate(), clock.today(viewer));
        List<String> sports = new ArrayList<>();
        for (AthleteDiscipline discipline : disciplines.findFor(person.id())) {
            sports.add(discipline.sport().name());
        }
        WorkoutsPage newest = read(person.id(), 0, ProfileRecap.SHOWN);
        return new ProfileRecap(true, age, sports, newest.workouts(), newest.more());
    }

    /** One page of «Tutti gli allenamenti»; empty for anybody who may not see the person's training. */
    public WorkoutsPage workouts(UUID viewer, Person person, int page) {
        if (!mayView(person) || person.id().equals(viewer)) {
            return new WorkoutsPage(List.of(), 0, false);
        }
        return read(person.id(), Math.max(0, page), A_PAGE);
    }

    /** One page of workouts with their previews and figures. */
    private WorkoutsPage read(UUID athlete, int page, int size) {
        List<ActivitySummary> rows = activities.findNewestPage(athlete, page * size, size + 1);
        boolean more = rows.size() > size;
        if (more) {
            rows = rows.subList(0, size);
        }
        List<Owned> owned = new ArrayList<>();
        for (ActivitySummary row : rows) {
            owned.add(new Owned(athlete, row));
        }
        return new WorkoutsPage(previews.of(owned), page, more);
    }

    /** The person's profile, for the age; null if it cannot be read. */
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
