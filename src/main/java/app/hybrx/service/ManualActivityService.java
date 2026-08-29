package app.hybrx.service;

import app.hybrx.dto.ManualActivityForm;
import app.hybrx.event.ActivityImportedEvent;
import app.hybrx.model.Activity;
import app.hybrx.model.SorenessArea;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.util.IdGenerator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Training the athlete writes down themselves, because nothing recorded it.
 *
 * <p>The gap this closes: a run tracked on a watch arrives through Strava or a .FIT file, and a gym
 * session opened in the tracker records itself. Everything else — the walk to work, the weights done
 * without opening the app, an hour of padel — existed only in the athlete's head. It was missing from
 * the week strip, from the weekly targets, from the energy figure and from everything the coach reads.
 *
 * <p><b>One discipline per entry.</b> The form offers a single dropdown, so two disciplines cannot
 * arrive as one row; this service does not have to defend against it, and that is the point of the
 * shape. A row carrying "run and then weights" would have one duration to split between two sports,
 * a distance meaningless to half of it, and would settle two different weekly targets at once.
 *
 * <p>What it writes is an ordinary {@link Activity}, with {@code source = MANUAL} so it is always
 * distinguishable from something a device measured, and the same {@link ActivityImportedEvent} the
 * importers publish — which is what makes a manual entry tick off the planned session for the day,
 * refresh the dashboard and reach the coach, without any of them knowing this feature exists.
 */
@Service
public class ManualActivityService {

    private static final Logger log = LoggerFactory.getLogger(ManualActivityService.class);

    /** The four the form offers. Anything else is a request this application did not draw. */
    private static final Set<SportType> OFFERED =
            Set.of(SportType.RUNNING, SportType.WALKING, SportType.STRENGTH, SportType.OTHER);

    /** Bounds a session may plausibly fall inside; past them it is a typo, not a workout. */
    private static final int MAX_MINUTES = 12 * 60;
    private static final BigDecimal MAX_KM = new BigDecimal("300");

    /** As long as the column behind the title, so a description is cut rather than failing a write. */
    private static final int MAX_DESCRIPTION = 120;

    private final ActivityRepository activities;
    private final IdGenerator ids;
    private final WorkoutEnergyEstimate energy;
    private final UserService users;
    private final AthleteLanguage language;
    private final org.springframework.context.MessageSource messages;
    private final ApplicationEventPublisher events;

    public ManualActivityService(ActivityRepository activities, IdGenerator ids,
            WorkoutEnergyEstimate energy, UserService users, AthleteLanguage language,
            org.springframework.context.MessageSource messages,
            ApplicationEventPublisher events) {
        this.activities = activities;
        this.ids = ids;
        this.energy = energy;
        this.users = users;
        this.language = language;
        this.messages = messages;
        this.events = events;
    }

    /**
     * Records one session.
     *
     * @return null when it was written, or a message key saying what the athlete needs to change
     */
    @Transactional
    public String record(UUID userId, ManualActivityForm form) {
        SportType sport = sportOf(form == null ? null : form.sport());
        if (sport == null) {
            return "manual.error.sport";
        }

        Integer minutes = wholeNumber(form.durationMin());
        if (minutes == null || minutes <= 0 || minutes > MAX_MINUTES) {
            return "manual.error.duration";
        }

        BigDecimal km = null;
        if (sport.isDistanceBased()) {
            km = decimal(form.distanceKm());
            if (km == null || km.signum() <= 0 || km.compareTo(MAX_KM) > 0) {
                return "manual.error.distance";
            }
        }

        String description = null;
        if (sport == SportType.OTHER) {
            description = clean(form.description());
            if (description.isBlank()) {
                return "manual.error.description";
            }
        }

        Set<SorenessArea> areas = sport == SportType.STRENGTH ? areasOf(form.areas()) : Set.of();

        int durationSeconds = minutes * 60;
        BigDecimal bodyMass = bodyMassOf(userId);

        Activity activity = new Activity(ids.newId(), userId, Instant.now(), sport.id());
        activity.setSource(Activity.SOURCE_MANUAL);
        activity.setDurationSeconds(durationSeconds);
        activity.setMovingTimeSeconds(durationSeconds);
        activity.setTitle(titleFor(userId, sport, areas, description));
        if (km != null) {
            activity.setDistanceMeters(km.multiply(BigDecimal.valueOf(1000))
                    .setScale(1, RoundingMode.HALF_UP));
        }
        // Estimated from the duration, never invented: with no weight on file there is no honest
        // figure, and the field stays empty rather than carrying a made-up one.
        activity.setCalories(sport == SportType.OTHER
                ? energy.estimateKcalFor(description, durationSeconds, bodyMass)
                : energy.estimateKcal(sport, durationSeconds, bodyMass));

        // Deliberately no training load. TRIMP needs a heart rate and this has none; a number
        // invented here would land in the acute:chronic ratio the athlete is asked to act on.

        activities.save(activity);
        events.publishEvent(new ActivityImportedEvent(userId, activity.getId()));
        log.info("Recorded a manual {} activity for user {}", sport.id(), userId);
        return null;
    }

    /**
     * What the row will be called: "Palestra — Petto, Spalle", "Padel", or the discipline's own name.
     *
     * <p>Written in the athlete's language and stored as it is, the same way the coach's notes are:
     * this string is shown in their history and read back to the coach, and both want words rather
     * than an enum. Composed here rather than at render time because a title is a fact about the
     * session, and re-deriving it on every page would mean a row that renames itself if somebody
     * switches language.
     */
    private String titleFor(UUID userId, SportType sport, Set<SorenessArea> areas,
            String description) {
        if (sport == SportType.OTHER) {
            return description;
        }
        Locale locale = language.of(userId).toLocale();
        String name = messages.getMessage(
                "sport." + sport.id().toLowerCase(Locale.ROOT), null, locale);
        if (sport != SportType.STRENGTH || areas.isEmpty()) {
            return name;
        }
        List<String> labels = new ArrayList<>();
        areas.forEach(area -> labels.add(messages.getMessage(area.messageKey(), null, locale)));
        return name + " — " + String.join(", ", labels);
    }

    /** Only the four the form draws, and only by their own names. */
    private static SportType sportOf(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            SportType sport = SportType.valueOf(raw.strip().toUpperCase(Locale.ROOT));
            return OFFERED.contains(sport) ? sport : null;
        } catch (IllegalArgumentException notASport) {
            return null;
        }
    }

    /** The muscle groups, ignoring anything not on the list the check-in already uses. */
    private static Set<SorenessArea> areasOf(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return Set.of();
        }
        Set<SorenessArea> areas = new LinkedHashSet<>();
        for (String name : raw) {
            if (name == null || name.isBlank()) {
                continue;
            }
            try {
                areas.add(SorenessArea.valueOf(name.strip().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException notAnArea) {
                // A value this application never drew. Dropped rather than refused: the athlete
                // still trained, and the entry is worth more than the label.
                log.debug("Ignoring unknown muscle area on a manual activity: {}", name);
            }
        }
        return areas;
    }

    private static Integer wholeNumber(String raw) {
        try {
            return raw == null || raw.isBlank() ? null : Integer.valueOf(raw.strip());
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    /** "7,5" and "7.5" are the same distance; which one arrives depends on the keyboard. */
    private static BigDecimal decimal(String raw) {
        try {
            return raw == null || raw.isBlank()
                    ? null : new BigDecimal(raw.strip().replace(',', '.'));
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    /**
     * One plain line, cut to the column.
     *
     * <p>Free text the athlete typed, which is later read back to the coach as part of their history,
     * so it is stripped of the control characters that let one value pose as several lines of a
     * prompt — the same rule {@code AiPhotoRules.sanitize} applies to what a model reads out of a
     * photograph, for the same reason.
     */
    private static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        String line = raw.replace('<', '(').replace('>', ')')
                .replaceAll("\\p{Cntrl}", " ")
                .replaceAll("\\s+", " ")
                .strip();
        return line.length() <= MAX_DESCRIPTION ? line : line.substring(0, MAX_DESCRIPTION);
    }

    private BigDecimal bodyMassOf(UUID userId) {
        try {
            return users.getProfile(userId).weightKg();
        } catch (RuntimeException e) {
            // A missing profile is not a reason to lose the session; the estimate is simply absent.
            return null;
        }
    }
}
