package app.koraei.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.PlannedSessionForm;
import app.koraei.dto.PlannedSessionView;
import app.koraei.dto.TrainingPlanView;
import app.koraei.event.ActivityImportedEvent;
import app.koraei.model.PlannedSession;
import app.koraei.model.PlannedStatus;
import app.koraei.model.SportType;
import app.koraei.repository.ActivityRepository;
import app.koraei.repository.PlannedSessionRepository;

/**
 * What the athlete has written down for the days ahead.
 *
 * <p>The application could say what happened, and what a week still owed in total. It could not say
 * "Thursday, easy 8 km" — so every card that wanted to talk about the future inferred it from a
 * weekly subtraction, and the coach was explicitly forbidden from naming a day, because a sentence
 * about "your session at six" built out of arithmetic is the coach telling the athlete something
 * nobody told it. This service is where somebody actually tells it.
 *
 * <p><b>Nothing here costs a completion.</b> Writing down Thursday is not a question for a model, and
 * a form that billed the athlete for saving a row would be indefensible. The AI interaction counter
 * is untouched by everything in this class.
 *
 * <p><b>Nothing is ticked off by hand.</b> A workout that lands on a day a session was planned for,
 * in the same discipline, fulfils it — imported from Strava, or finished in the app. An athlete who
 * has to mark their own plan complete stops doing it within a week, and then the plan is a list of
 * things that never happened.
 */
@Service
public class PlannedSessionService {

    /**
     * How far ahead somebody can plan, and how far back a plan can be entered.
     *
     * <p>A year forward covers a marathon build and the race itself. Backwards is for the athlete
     * who writes up last week on Sunday evening, which is a real habit — but a session planned three
     * years ago is a typo in the year field, and accepting it puts a row in the list that nothing
     * will ever resolve.
     */
    private static final int MOST_DAYS_AHEAD = 366;
    private static final int MOST_DAYS_BEHIND = 31;

    /** Bounds on the two figures, matching the CHECK constraints in the migration. */
    private static final BigDecimal SHORTEST_KM = new BigDecimal("0.1");
    private static final BigDecimal LONGEST_KM = new BigDecimal("500");
    private static final int SHORTEST_MINUTES = 5;
    private static final int LONGEST_MINUTES = 600;

    /** Longest note, matching the column. Long enough for "portati le scarpe da trail". */
    private static final int LONGEST_NOTE = 300;

    /**
     * How many open sessions one athlete may hold.
     *
     * <p>Not a business rule — a bound. Every page that reads this list reads all of it, and a
     * script filling the table would make the dashboard slow for the one account and the database
     * larger for everybody.
     */
    private static final int MOST_OPEN_SESSIONS = 200;

    /** The window the agenda page shows: last week, so nothing missed disappears, and a month ahead. */
    private static final int AGENDA_DAYS_BEHIND = 7;
    private static final int AGENDA_DAYS_AHEAD = 31;

    private final PlannedSessionRepository sessions;
    private final ActivityRepository activities;
    private final TrainingPlanService plans;
    private final AthleteClock clock;
    private final DashboardService dashboard;

    public PlannedSessionService(PlannedSessionRepository sessions, ActivityRepository activities,
            TrainingPlanService plans, AthleteClock clock, DashboardService dashboard) {
        this.sessions = sessions;
        this.activities = activities;
        this.plans = plans;
        this.clock = clock;
        this.dashboard = dashboard;
    }

    // ---------- reading ----------

    /**
     * The agenda: last week and the month ahead, in the order the athlete reads it.
     *
     * <p>A week backwards on purpose. A session nobody did and nobody skipped is the most useful line
     * on this page, and a list that started at today would quietly become a record of successes.
     */
    @Transactional(readOnly = true)
    public List<PlannedSessionView> agenda(UUID userId) {
        LocalDate today = clock.today(userId);
        return view(userId, sessions.between(userId,
                today.minusDays(AGENDA_DAYS_BEHIND), today.plusDays(AGENDA_DAYS_AHEAD)));
    }

    /**
     * The next session still ahead of them, for the dashboard.
     *
     * <p>One, never a list: the card answers "what do I do now", and three answers to that is no
     * answer. Counted from today rather than from this minute, so a session planned for this morning
     * is still the next one at eleven o'clock.
     */
    @Transactional(readOnly = true)
    public Optional<PlannedSessionView> next(UUID userId) {
        List<PlannedSession> open = sessions.nextOpen(userId, clock.today(userId));
        return open.isEmpty() ? Optional.empty() : Optional.of(view(userId, open).get(0));
    }

    /**
     * The open sessions from today through the end of the coming week, for the coach's context.
     *
     * <p>Seven days rather than the whole agenda: advice is about now, and a race in November is
     * something the goals already say. Overdue sessions are deliberately excluded here — they are
     * about the past, and {@link #missed(UUID)} states them as what they are.
     */
    @Transactional(readOnly = true)
    public List<PlannedSessionView> weekAhead(UUID userId) {
        LocalDate today = clock.today(userId);
        return view(userId, sessions.between(userId, today, today.plusDays(7))).stream()
                .filter(PlannedSessionView::isOpen)
                .toList();
    }

    /**
     * Sessions whose day has passed with nothing recorded and nothing skipped.
     *
     * <p>Its own read because it is its own fact. "Planned three, did none" is a different
     * conversation from "planned nothing", and the coach can only have it if somebody says so.
     */
    @Transactional(readOnly = true)
    public List<PlannedSessionView> missed(UUID userId) {
        LocalDate today = clock.today(userId);
        return view(userId, sessions.between(userId, today.minusDays(AGENDA_DAYS_BEHIND), today))
                .stream()
                .filter(session -> session.isOverdue(today))
                .toList();
    }

    /**
     * A digest of everything the coach is told about the days ahead.
     *
     * <p>What makes the advice refresh when a session is planned, moved or done. The rule the
     * fingerprints follow is that a box's fingerprint has to cover exactly the facts its prompt was
     * built from — so this covers every field the context block states, and nothing else: change the
     * day, the discipline, the distance or the status and the advice is rewritten; change nothing and
     * no completion is spent.
     *
     * <p>Also the answer to "why is the advice still talking about a session I already did": the
     * status is in here, so fulfilling one moves the digest.
     */
    @Transactional(readOnly = true)
    public String fingerprint(UUID userId) {
        LocalDate today = clock.today(userId);
        StringBuilder digest = new StringBuilder();
        for (PlannedSession session : sessions.between(userId,
                today.minusDays(AGENDA_DAYS_BEHIND), today.plusDays(AGENDA_DAYS_AHEAD))) {
            digest.append(session.getPlannedOn()).append('@').append(session.getPlannedAt())
                    .append(':').append(session.getSport())
                    .append(':').append(session.getDistanceKm())
                    .append('/').append(session.getDurationMin())
                    .append(':').append(session.getStatus())
                    .append('|');
        }
        return digest.isEmpty() ? "none" : digest.toString();
    }

    // ---------- writing ----------

    /**
     * Writes down a session.
     *
     * @return null when it was saved, or a message key naming what was wrong with it
     */
    @Transactional
    public String schedule(UUID userId, PlannedSessionForm form) {
        Parsed parsed = parse(userId, form);
        if (parsed.errorKey() != null) {
            return parsed.errorKey();
        }
        if (sessions.countByUserIdAndStatus(userId, PlannedStatus.PLANNED) >= MOST_OPEN_SESSIONS) {
            return "planned.error.tooMany";
        }
        PlannedSession session = new PlannedSession(userId);
        session.describe(parsed.sport(), parsed.day(), parsed.time(), parsed.distanceKm(),
                parsed.durationMin(), parsed.planId(), parsed.note());
        sessions.save(session);
        trainingChanged(userId);
        return null;
    }

    /**
     * Moves or re-describes one.
     *
     * <p>An id that is not this athlete's changes nothing and reports nothing in particular: there is
     * no answer here worth guessing for.
     */
    @Transactional
    public String update(UUID userId, UUID sessionId, PlannedSessionForm form) {
        Optional<PlannedSession> found = sessions.findByIdAndUserId(sessionId, userId);
        if (found.isEmpty()) {
            return "planned.error.gone";
        }
        Parsed parsed = parse(userId, form);
        if (parsed.errorKey() != null) {
            return parsed.errorKey();
        }
        found.get().describe(parsed.sport(), parsed.day(), parsed.time(), parsed.distanceKm(),
                parsed.durationMin(), parsed.planId(), parsed.note());
        trainingChanged(userId);
        return null;
    }

    /** Removes one entirely: the athlete deciding it should never have been written down. */
    @Transactional
    public void remove(UUID userId, UUID sessionId) {
        sessions.findByIdAndUserId(sessionId, userId).ifPresent(session -> {
            sessions.delete(session);
            trainingChanged(userId);
        });
    }

    /**
     * The athlete deciding not to do it — kept, not deleted.
     *
     * <p>Three skipped strength sessions is something a coach needs to see. A deleted row is a week
     * that looks like it was never planned.
     */
    @Transactional
    public void skip(UUID userId, UUID sessionId) {
        sessions.findByIdAndUserId(sessionId, userId).ifPresent(session -> {
            session.skip();
            trainingChanged(userId);
        });
    }

    /** Back to planned, for the athlete who skipped by mistake or did it after all. */
    @Transactional
    public void reopen(UUID userId, UUID sessionId) {
        sessions.findByIdAndUserId(sessionId, userId).ifPresent(session -> {
            session.reopen();
            trainingChanged(userId);
        });
    }

    // ---------- fulfilment ----------

    /**
     * Marks a planned session done when a workout lands that matches it.
     *
     * <p>Every route in: an upload, a Strava sync, a webhook, a session finished in the app. They all
     * publish {@link ActivityImportedEvent} already, so this needed no new plumbing — and listening
     * rather than being called means the importers do not have to know this feature exists.
     *
     * <p>Matched on the athlete's own calendar day and the discipline, never on the clock. Somebody
     * who planned 07:00 and ran at 09:30 did the session; requiring the hour to agree would leave the
     * plan permanently unfulfilled and teach the athlete to stop planning.
     *
     * <p>The oldest open match, one workout to one session. Two runs on a day with two planned close
     * one each; two runs on a day with one planned close it once, and the second run is training on
     * top of the plan — which is a fact worth keeping distinct rather than double-counting.
     */
    @EventListener
    @Transactional
    public void onWorkoutRecorded(ActivityImportedEvent event) {
        activities.findByIdAndUserId(event.activityId(), event.userId()).ifPresent(activity -> {
            ZoneId zone = clock.zoneOf(event.userId());
            LocalDate day = activity.getStartTime().atZone(zone).toLocalDate();
            SportType sport = SportType.normalize(activity.getSportType());
            List<PlannedSession> open = sessions.findByUserIdAndPlannedOnAndSportAndStatus(
                    event.userId(), day, sport, PlannedStatus.PLANNED);
            if (open.isEmpty()) {
                return;
            }
            open.get(0).fulfilledBy(activity.getId());
            // No dashboard eviction here: the event that brought us in already evicts it, and the
            // advice fingerprint is read fresh on the next page load.
        });
    }

    // ---------- the plumbing ----------

    /**
     * Everything that has to happen because the athlete's training changed.
     *
     * <p>The standing rule for this application is that every piece of AI advice takes a change of
     * training into account. Planning Thursday is such a change, so the cached dashboard figures go —
     * the summary is what the freshness check reads — and the advice is then rewritten on the next
     * page load because {@link #fingerprint} has moved. No completion is spent here; one is spent
     * when the athlete next looks at the page, which is the only time it can be read.
     */
    private void trainingChanged(UUID userId) {
        dashboard.invalidate(userId);
    }

    /**
     * The rows as the pages want them, with the gym routines' names filled in.
     *
     * <p>One lookup for the whole list rather than one per row: a week of sessions all pointing at
     * the same routine would otherwise be seven reads of the same record, which is the shape of
     * slowness that only appears once somebody uses the feature properly.
     */
    private List<PlannedSessionView> view(UUID userId, List<PlannedSession> rows) {
        Map<UUID, String> names = new HashMap<>();
        boolean anyPlan = rows.stream().anyMatch(session -> session.getPlanId() != null);
        if (anyPlan) {
            for (TrainingPlanView plan : plans.all(userId)) {
                names.put(plan.id(), plan.name());
            }
        }
        List<PlannedSessionView> views = new ArrayList<>(rows.size());
        for (PlannedSession session : rows) {
            views.add(PlannedSessionView.of(session, names.get(session.getPlanId())));
        }
        return views;
    }

    /** A form that has been believed, or the reason it was not. */
    private record Parsed(LocalDate day, LocalTime time, SportType sport, BigDecimal distanceKm,
            Short durationMin, UUID planId, String note, String errorKey) {

        static Parsed rejected(String errorKey) {
            return new Parsed(null, null, null, null, null, null, null, errorKey);
        }
    }

    /**
     * Turns what the athlete typed into something worth storing, or says what was wrong with it.
     *
     * <p>Every check returns a key rather than throwing, because none of these is an exceptional
     * condition — they are all things a person does while filling in a form on a phone, and each one
     * deserves a sentence above the field rather than an error page.
     */
    private Parsed parse(UUID userId, PlannedSessionForm form) {
        LocalDate day;
        try {
            day = LocalDate.parse(form.day().strip());
        } catch (RuntimeException notADate) {
            return Parsed.rejected("planned.error.day");
        }
        LocalDate today = clock.today(userId);
        if (day.isBefore(today.minusDays(MOST_DAYS_BEHIND))
                || day.isAfter(today.plusDays(MOST_DAYS_AHEAD))) {
            return Parsed.rejected("planned.error.dayRange");
        }

        LocalTime time = null;
        if (isFilled(form.time())) {
            try {
                time = LocalTime.parse(form.time().strip());
            } catch (DateTimeParseException notATime) {
                return Parsed.rejected("planned.error.time");
            }
        }

        SportType sport;
        try {
            sport = SportType.valueOf(form.sport().strip().toUpperCase(java.util.Locale.ROOT));
        } catch (RuntimeException notASport) {
            return Parsed.rejected("planned.error.sport");
        }
        if (!SportType.selectable().contains(sport)) {
            // OTHER is where unrecognised imports land; nobody sets out to do it on a Tuesday.
            return Parsed.rejected("planned.error.sport");
        }

        BigDecimal distanceKm = null;
        if (isFilled(form.distanceKm())) {
            try {
                // A comma is what an Italian keyboard offers for a decimal point, and rejecting it
                // would be rejecting the athlete's own numbers.
                distanceKm = new BigDecimal(form.distanceKm().strip().replace(',', '.'))
                        .setScale(1, java.math.RoundingMode.HALF_UP);
            } catch (NumberFormatException notANumber) {
                return Parsed.rejected("planned.error.distance");
            }
            if (distanceKm.compareTo(SHORTEST_KM) < 0 || distanceKm.compareTo(LONGEST_KM) > 0) {
                return Parsed.rejected("planned.error.distance");
            }
        }

        Short durationMin = null;
        if (isFilled(form.durationMin())) {
            int minutes;
            try {
                minutes = Integer.parseInt(form.durationMin().strip());
            } catch (NumberFormatException notANumber) {
                return Parsed.rejected("planned.error.duration");
            }
            if (minutes < SHORTEST_MINUTES || minutes > LONGEST_MINUTES) {
                return Parsed.rejected("planned.error.duration");
            }
            durationMin = (short) minutes;
        }

        UUID planId = null;
        if (isFilled(form.planId())) {
            try {
                planId = UUID.fromString(form.planId().strip());
            } catch (IllegalArgumentException notAnId) {
                return Parsed.rejected("planned.error.plan");
            }
            // Checked against this athlete's own routines, so an id from anywhere else is refused
            // rather than stored and then rendered as a name they never wrote (spec §7.6).
            if (plans.find(userId, planId).isEmpty()) {
                return Parsed.rejected("planned.error.plan");
            }
        }

        String note = isFilled(form.note()) ? form.note().strip() : null;
        if (note != null && note.length() > LONGEST_NOTE) {
            note = note.substring(0, LONGEST_NOTE);
        }

        return new Parsed(day, time, sport, distanceKm, durationMin, planId, note, null);
    }

    private static boolean isFilled(String value) {
        return value != null && !value.isBlank();
    }
}
