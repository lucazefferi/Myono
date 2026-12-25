package app.myono.service;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.Person;
import app.myono.dto.WorkoutFires;
import app.myono.event.FlameGiven;
import app.myono.repository.WorkoutFireRepository;
import app.myono.util.RateLimiter;

/**
 * The flames on an athlete's workout (14/12, Luca: «le fiammelle tipo like, tu e altri 11»): a tap gives one, a second tap
 * takes it back. Since 16/12 whoever may see the workout gives one, as on Instagram ({@link ProfileRecapService#mayView}),
 * and the INSERT checks it again with the workout's owner. Past the hour's taps nothing is written, so the owner is checked
 * on its own before the flames are read: else any workout's could be (security audit, 25/12).
 */
@Service
public class WorkoutFireService {

    /** Taps on flames in an hour, at most: a finger on a list does not reach it, a script does. */
    public static final long PER_HOUR = 120;

    /** What a tap came to. */
    public enum Tapped {
        DONE, NOT_THERE, TOO_MANY
    }

    /** The answer to a tap: what it came to and the flames as they are now. */
    public record Tap(Tapped tapped, WorkoutFires fires) {
    }

    private final WorkoutFireRepository fires;
    private final RateLimiter limits;
    private final ApplicationEventPublisher events;

    public WorkoutFireService(WorkoutFireRepository fires, RateLimiter limits, ApplicationEventPublisher events) {
        this.fires = fires;
        this.limits = limits;
        this.events = events;
    }

    /** Gives the viewer's flame to the person's workout, or takes it back if it was there; a flame given tells the owner. */
    @Transactional
    public Tap tap(UUID viewer, Person person, UUID activityId) {
        if (!ProfileRecapService.mayView(person) || person.id().equals(viewer)) {
            return new Tap(Tapped.NOT_THERE, WorkoutFires.NONE);
        }
        if (!limits.tryConsumeFor(viewer, "workout-fire", PER_HOUR, Duration.ofHours(1))) {
            return fires.isOf(person.id(), activityId) ? new Tap(Tapped.TOO_MANY, of(viewer, activityId))
                    : new Tap(Tapped.NOT_THERE, WorkoutFires.NONE);
        }
        if (!fires.take(viewer, person.id(), activityId)) {
            if (!fires.give(viewer, person.id(), activityId)) {
                return new Tap(Tapped.NOT_THERE, WorkoutFires.NONE);
            }
            events.publishEvent(new FlameGiven(person.id(), viewer, activityId));
        }
        return new Tap(Tapped.DONE, of(viewer, activityId));
    }

    /** The flames of each workout as the viewer sees them, in one read; a workout with none is not in the map. */
    public Map<UUID, WorkoutFires> of(UUID viewer, Collection<UUID> activityIds) {
        return fires.of(viewer, activityIds);
    }

    private WorkoutFires of(UUID viewer, UUID activityId) {
        return Optional.ofNullable(fires.of(viewer, List.of(activityId)).get(activityId)).orElse(WorkoutFires.NONE);
    }
}
