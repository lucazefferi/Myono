package app.myono.service;

import app.myono.dto.TextLimits;

import app.myono.dto.ManualActivityForm;
import app.myono.event.ActivityImportedEvent;
import app.myono.dto.NewActivity;
import app.myono.model.Activity;
import app.myono.model.SorenessArea;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.util.IdGenerator;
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
 * <p>The gap this closes: a run tracked on a watch arrives through the phone or a .FIT file, and a gym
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

    /**
     * What the form offers: every discipline an athlete can declare, and «something else». Anything else is a
     * request this application did not draw. Erano quattro - corsa, camminata, palestra, altro - e un atleta che
     * aveva dichiarato il nuoto non poteva segnare una nuotata (03/10: <i>«aggiungi le discipline»</i>).
     */
    private static final Set<SportType> OFFERED = java.util.Collections.unmodifiableSet(offered());

    /** Le discipline del foglio, anche per il coach che propone un allenamento scritto in chat ({@code CoachGestures}). */
    public static Set<SportType> recordable() {
        return OFFERED;
    }

    /** Modificabile: la vista che non si cambia la fa chi lo mette nel campo, dove SpotBugs la vede (13/11). */
    private static Set<SportType> offered() {
        Set<SportType> all = java.util.EnumSet.copyOf(SportType.declarable());
        all.add(SportType.OTHER);
        return all;
    }

    /** Bounds a session may plausibly fall inside; past them it is a typo, not a workout. */
    private static final int MAX_SECONDS = 12 * 60 * 60;
    private static final BigDecimal MAX_KM = new BigDecimal("300");

    /** As long as the column behind the title, so a description is cut rather than failing a write. */
    private static final int MAX_DESCRIPTION = TextLimits.MANUAL_ACTIVITY_DESCRIPTION;

    private final ActivityRepository activities;
    private final IdGenerator ids;
    private final ManualEffort effort;
    private final UserService users;
    private final AthleteLanguage language;
    private final org.springframework.context.MessageSource messages;
    private final ApplicationEventPublisher events;
    private final DuplicateWorkoutMerge merge;

    public ManualActivityService(ActivityRepository activities, IdGenerator ids,
            ManualEffort effort, UserService users, AthleteLanguage language,
            org.springframework.context.MessageSource messages,
            ApplicationEventPublisher events, DuplicateWorkoutMerge merge) {
        this.activities = activities;
        this.ids = ids;
        this.effort = effort;
        this.users = users;
        this.language = language;
        this.messages = messages;
        this.events = events;
        this.merge = merge;
    }

    /**
     * Records one session and hands back what it worked out about it.
     *
     * @return a {@link Recorded} carrying the refusal to show, or the figures the session yielded
     */
    @Transactional
    public Recorded record(UUID userId, ManualActivityForm form) {
        SportType sport = sportOf(form == null ? null : form.sport());
        if (sport == null) {
            return Recorded.refused("manual.error.sport");
        }

        Integer durationSeconds = form.totalSeconds();
        if (durationSeconds == null || durationSeconds <= 0 || durationSeconds > MAX_SECONDS) {
            return Recorded.refused("manual.error.duration");
        }

        BigDecimal km = null;
        if (sport.isDistanceBased()) {
            // Two columns, one distance. Either may be left at zero - "5 km" and "800 m" are both
            // whole answers - so they are added and the sum is what has to be a real distance.
            Integer wholeKm = wholeNumber(form.distanceKm());
            Integer metres = wholeNumber(form.distanceM());
            km = BigDecimal.valueOf(wholeKm == null ? 0 : wholeKm)
                    .add(BigDecimal.valueOf(metres == null ? 0 : metres, 3));
            if (km.signum() <= 0 || km.compareTo(MAX_KM) > 0) {
                return Recorded.refused("manual.error.distance");
            }
        }

        String description = null;
        if (sport == SportType.OTHER) {
            description = clean(form.description());
            if (description.isBlank()) {
                return Recorded.refused("manual.error.description");
            }
        }

        Set<SorenessArea> areas = sport == SportType.STRENGTH ? areasOf(form.areas()) : Set.of();

        BigDecimal meters = km == null ? null
                : km.multiply(BigDecimal.valueOf(1000)).setScale(1, RoundingMode.HALF_UP);

        UUID activityId = ids.newId();
        Activity activity = new Activity(activityId, userId, Instant.now(), sport.id());
        activity.setSource(Activity.SOURCE_MANUAL);
        // An id of its own, so a merge has something to write down as "this recording is accounted
        // for". Every other source gets one from the provider; this row had none, and a row with no
        // id cannot be recorded as merged - which is how the same workout came back on the next sync.
        activity.setExternalId(activityId.toString());
        activity.setDurationSeconds(durationSeconds);
        activity.setMovingTimeSeconds(durationSeconds);
        activity.setTitle(titleFor(userId, sport, areas, description));
        activity.setDistanceMeters(meters);

        // What the session cost, worked out from what was typed: the pace where there is one, the
        // calories against this athlete's own resting metabolism, and a training load on the same
        // scale as an imported workout's.
        //
        // The load is the one that changed. It used to be left empty on the honest grounds that
        // TRIMP needs a heart rate - and the consequence was that an athlete could run ten
        // kilometres, write it down, and watch the readiness ring not move at all. See ManualEffort
        // for how the intensity is derived instead of guessed. Deleting the row takes it all back
        // out again: the ratio is recomputed from the rows that remain, never accumulated.
        ManualEffort.Effort cost = effort.of(sport, meters, durationSeconds,
                profileOf(userId), sport == SportType.OTHER
                        ? WorkoutEnergyEstimate.metForDescription(description) : null);
        activity.setCalories(cost.kcal());
        activity.setAvgPaceSecondsPerKm(cost.paceSecondsPerKm());
        if (cost.trainingLoad() != null) {
            activity.setTrainingLoad(BigDecimal.valueOf(cost.trainingLoad())
                    .setScale(1, RoundingMode.HALF_UP));
        }

        // Through the same funnel as every import, which is what this path never did. Reported as
        // "ho fatto sei sedute questa settimana, non tre": a run recorded by the watch and then
        // written down here was two rows, and WeekProgressRepository counts rows - so the week said
        // three runs where there had been two, and the coach advised on a week that had not happened.
        //
        // Merging rather than refusing. The athlete typing it is not making a mistake: they cannot
        // know whether the sync has already happened, and a box that answers "you already logged
        // that" when nothing is on screen yet is worse than the duplicate. What comes back is the
        // surviving row, so the event below still names an activity that exists.
        UUID merged = merge.mergeInto(userId, asImport(activity, sport));
        if (merged == null) {
            activities.save(activity);
        }
        events.publishEvent(new ActivityImportedEvent(userId, merged == null ? activityId : merged));
        log.info("Recorded a manual {} activity for user {}{}", sport.id(), userId,
                merged == null ? "" : " (merged into an activity already on file)");
        return Recorded.saved(cost);
    }

    /**
     * The row as the merge reads it: the same figures, in the shape every importer hands over.
     *
     * <p>Only the fields the merge looks at. It is not a general conversion and should not become
     * one - the title, for instance, is composed here in the athlete's language and has no place in
     * an importer's vocabulary.
     */
    private static NewActivity asImport(Activity activity, SportType sport) {
        return new NewActivity(
                activity.getStartTime(),
                sport.id(),
                activity.getDurationSeconds(),
                activity.getMovingTimeSeconds(),
                activity.getDistanceMeters() == null ? null
                        : activity.getDistanceMeters().doubleValue(),
                null, null,
                activity.getAvgPaceSecondsPerKm() == null ? null
                        : activity.getAvgPaceSecondsPerKm().doubleValue(),
                null, null, null, null,
                activity.getCalories(),
                activity.getTrainingLoad() == null ? null
                        : activity.getTrainingLoad().doubleValue(),
                activity.getExternalId(),
                Activity.SOURCE_MANUAL);
    }

    /**
     * The outcome of one attempt: what to fix, or what the session came to.
     *
     * <p>The figures travel back because the athlete asked to see them — <i>"il box deve restituire
     * la velocità media e calcolare il dispendio calorico"</i> — and because the alternative was the
     * page reading them back out of the database it had just written to.
     *
     * @param errorKey the message to show and nothing written, or null
     * @param effort   what the session cost, when it was written
     */
    public record Recorded(String errorKey, ManualEffort.Effort effort) {

        static Recorded refused(String errorKey) {
            return new Recorded(errorKey, null);
        }

        static Recorded saved(ManualEffort.Effort effort) {
            return new Recorded(null, effort);
        }

        public boolean isSaved() {
            return errorKey == null;
        }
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

    /**
     * The athlete's profile, or null when it cannot be read.
     *
     * <p>Every figure this class estimates degrades on its own when a field is missing — no weight
     * means no calories, no profile at all means no training load — so a missing profile is a
     * quieter row, never a failed save.
     */
    private app.myono.dto.AthleteProfile profileOf(UUID userId) {
        try {
            return users.getProfile(userId);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
