package app.myono.dto;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import app.myono.model.EventKind;

/**
 * One week of «Le prossime settimane», the sessions the week grid does not draw (11/12, Luca, from the mock after Bevel's
 * plan: «l'elenco delle attività nel piano di allenamento [...] fa schifo, soprattutto graficamente»): a head with the dates,
 * a bar with a segment per session and the totals, then a row per day - a session, or a rest day for a week still to come.
 *
 * @param monday the Monday of the week
 * @param offset weeks from the athlete's current week: 1 is next week, -1 last week
 * @param rows the days, in order
 * @param open whether it arrives unfolded
 */
public record OutsideWeek(LocalDate monday, int offset, List<Row> rows, boolean open) {

    public OutsideWeek {
        rows = rows == null ? null : Collections.unmodifiableList(new ArrayList<>(rows));
    }

    /**
     * A day of the week: a session with the sign of the date it falls on, or a rest day.
     *
     * @param session the session, or null on a rest day
     * @param day the day
     * @param sign "race" or "test" when a marked date of the session's discipline falls on it, else null
     * @param eventTitle that date's title, or null
     */
    public record Row(PlannedSessionView session, LocalDate day, String sign, String eventTitle) {

        public boolean isRest() {
            return session == null;
        }

        /** «martedì 15»: the day as the row says it, in the page's language. */
        public String dayLabel(Locale locale) {
            return java.time.format.DateTimeFormatter.ofPattern("EEEE d", locale == null ? Locale.ROOT : locale).format(day);
        }

        /** How long the session is planned to last, «1h 05m», or null. */
        public String timeLabel() {
            return session == null || session.durationMin() == null || session.durationMin() <= 0 ? null
                    : clock(session.durationMin());
        }
    }

    /**
     * The weeks of the given sessions, in order. A week still to come gets a rest row for every day without a session up to
     * {@code reachesTo}, the end of the list's window; a week gone by shows only what was left behind. The first week to come
     * arrives open, and so does the week of {@code openSession}.
     */
    public static List<OutsideWeek> group(List<PlannedSessionView> sessions, LocalDate today, LocalDate reachesTo,
            List<AthleteEventView> marked, UUID openSession) {
        LocalDate thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Map<LocalDate, List<PlannedSessionView>> byWeek = new TreeMap<>();
        for (PlannedSessionView session : sessions) {
            LocalDate monday = session.plannedOn().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            byWeek.computeIfAbsent(monday, m -> new ArrayList<>()).add(session);
        }
        List<OutsideWeek> weeks = new ArrayList<>();
        boolean firstAhead = true;
        for (Map.Entry<LocalDate, List<PlannedSessionView>> week : byWeek.entrySet()) {
            LocalDate monday = week.getKey();
            int offset = (int) ChronoUnit.WEEKS.between(thisMonday, monday);
            List<PlannedSessionView> those = new ArrayList<>(week.getValue());
            those.sort(java.util.Comparator.comparing(PlannedSessionView::plannedOn)
                    .thenComparing(s -> s.plannedAt() == null ? java.time.LocalTime.MAX : s.plannedAt()));
            List<Row> rows = new ArrayList<>();
            for (int d = 0; d < 7; d++) {
                LocalDate day = monday.plusDays(d);
                boolean any = false;
                for (PlannedSessionView session : those) {
                    if (session.plannedOn().equals(day)) {
                        any = true;
                        AthleteEventView event = eventOf(marked, session);
                        rows.add(new Row(session, day, event == null ? null : signOf(event.kind()),
                                event == null ? null : event.title()));
                    }
                }
                if (!any && offset > 0 && !day.isAfter(reachesTo)) {
                    rows.add(new Row(null, day, null, null));
                }
            }
            boolean holdsTheOpen = openSession != null && those.stream().anyMatch(s -> openSession.equals(s.id()));
            weeks.add(new OutsideWeek(monday, offset, rows, holdsTheOpen || (offset > 0 && firstAhead)));
            if (offset > 0) {
                firstAhead = false;
            }
        }
        return weeks;
    }

    private static AthleteEventView eventOf(List<AthleteEventView> marked, PlannedSessionView session) {
        if (marked == null) {
            return null;
        }
        for (AthleteEventView event : marked) {
            if (event.eventOn().equals(session.plannedOn()) && signOf(event.kind()) != null
                    && (event.sport() == null || event.sport() == session.sport())) {
                return event;
            }
        }
        return null;
    }

    private static String signOf(EventKind kind) {
        return switch (kind) {
            case RACE -> "race";
            case TEST -> "test";
            default -> null;
        };
    }

    public LocalDate sunday() {
        return monday.plusDays(6);
    }

    /** «14 – 20 dicembre», «28 dicembre – 3 gennaio»: the dates of the head. */
    public String rangeLabel(Locale locale) {
        return range(monday, sunday(), locale);
    }

    /**
     * A week as it is read: the month once when the seven days are in it, twice when the week crosses it («29 settembre – 5
     * ottobre»: without it, «29 – 5 ottobre» is a date that does not exist). Also the head of the agenda's week.
     */
    public static String range(LocalDate monday, LocalDate sunday, Locale locale) {
        var withMonth = java.time.format.DateTimeFormatter.ofPattern("d MMMM", locale);
        var dayOnly = java.time.format.DateTimeFormatter.ofPattern("d", locale);
        return (monday.getMonth() == sunday.getMonth() ? dayOnly : withMonth).format(monday)
                + " – " + withMonth.format(sunday);
    }

    /** The sessions of the week, without the rest days. */
    public List<PlannedSessionView> sessions() {
        return rows.stream().filter(row -> !row.isRest()).map(Row::session).toList();
    }

    public int count() {
        return sessions().size();
    }

    public int doneCount() {
        return (int) sessions().stream().filter(PlannedSessionView::isDone).count();
    }

    /** One segment per session, lit when done. */
    public List<Boolean> segments() {
        return sessions().stream().map(PlannedSessionView::isDone).toList();
    }

    /** The planned time of the week, «4h 05m» or «55m», or null when no session says how long. */
    public String timeLabel() {
        int minutes = sessions().stream().mapToInt(s -> s.durationMin() == null ? 0 : s.durationMin()).sum();
        return minutes <= 0 ? null : clock(minutes);
    }

    /** The planned kilometres of the week, «21,5», or null when no session has a distance. */
    public String kmLabel(Locale locale) {
        BigDecimal km = sessions().stream().map(PlannedSessionView::distanceKm)
                .filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        return km.signum() == 0 ? null : PlannedSessionView.kilometres(km, locale);
    }

    /** «1h 05m», «55m»: the length of a session or a week. */
    public static String clock(int minutes) {
        return minutes < 60 ? minutes + "m" : (minutes / 60) + "h " + String.format(Locale.ROOT, "%02dm", minutes % 60);
    }

    /** The key of the head's kicker: this week (never in the list today, the grid has it), next, in N weeks, last, N ago. */
    public String kickerKey() {
        if (offset == 0) {
            return "planned.weeks.this";
        }
        if (offset == 1) {
            return "planned.weeks.next";
        }
        if (offset > 1) {
            return "planned.weeks.ahead";
        }
        return offset == -1 ? "planned.weeks.last" : "planned.weeks.ago";
    }

    /** How many weeks away, for the kicker, always positive. */
    public int distance() {
        return Math.abs(offset);
    }
}
