package app.myono.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.PlannedSessionRepository;

/**
 * Where a test goes back in the plan, for any discipline (26/12, on the 5 km test that came out slower: «Il test deve sempre
 * proporre di metterlo al posto di una seduta dura, e deve dirlo, e deve essere messo in modo da non andare in conflitto con le
 * altre sedute», and «per qualsiasi test di qualsiasi disciplina»). The test takes the place of a hard session of its own
 * discipline, still to do, in one of the given plans: the first one, from {@code from} on, whose day has no other hard session
 * and where the test clashes with nothing the day before or the day after, by the rules the plans lay their weeks out with
 * ({@link MixedWeeks#clashes}: fresh legs after a session heavy on the legs, the upper body after one heavy on it, never two
 * hard ones in a row). Without such a session in the window there is nowhere to put it, and nothing is proposed.
 */
@Service
public class TestPlacement {

    /** How far ahead a hard session to replace is looked for: three weeks. */
    static final int LOOK_AHEAD_DAYS = 21;

    /** The session the test would replace: its day, its id and its kind, to say on the card what goes. */
    public record Placement(LocalDate day, UUID sessionId, SessionKind kind) {

        /** «gio 31 dic»: the day as the card says it, in the page's language. */
        public String dayLabel(java.util.Locale locale) {
            return day.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", locale));
        }
    }

    private final PlannedSessionRepository sessions;
    private final PlanCalendar calendar;

    public TestPlacement(PlannedSessionRepository sessions, PlanCalendar calendar) {
        this.sessions = sessions;
        this.calendar = calendar;
    }

    /**
     * The hard session a test of {@code sport} would take the place of, from {@code from} for {@link #LOOK_AHEAD_DAYS} days.
     *
     * @param plans the plans the test belongs to; empty for a test of no plan, and then any plan's session will do
     */
    @Transactional(readOnly = true)
    public Optional<Placement> placeFor(UUID userId, SportType sport, Collection<UUID> plans, LocalDate from) {
        if (sport == null || from == null) {
            return Optional.empty();
        }
        LocalDate to = from.plusDays(LOOK_AHEAD_DAYS - 1L);
        List<PlannedSession> around = sessions.between(userId, from.minusDays(1), to.plusDays(1)).stream()
                .filter(one -> one.getStatus() != PlannedStatus.SKIPPED).toList();
        List<PlanWriter.Session> read = calendar.sessionsOf(userId, around);
        for (int i = 0; i < around.size(); i++) {
            PlannedSession one = around.get(i);
            if (isReplaceable(one, sport, plans, from, to) && !clashes(read, i, sport)) {
                return Optional.of(new Placement(one.getPlannedOn(), one.getId(), one.getSessionKind()));
            }
        }
        return Optional.empty();
    }

    /** A hard session of the test's discipline, still to do, in one of its plans and inside the window; never a race. */
    private static boolean isReplaceable(PlannedSession one, SportType sport, Collection<UUID> plans, LocalDate from,
            LocalDate to) {
        return one.getStatus() == PlannedStatus.PLANNED && one.getSport() == sport
                && one.getSessionKind() != SessionKind.RACE
                && !one.getPlannedOn().isBefore(from) && !one.getPlannedOn().isAfter(to)
                && (plans.isEmpty() || plans.contains(one.getMacroCycleId()))
                && PlanCalendar.workoutOf(one).hard();
    }

    /**
     * Whether the test, on the day of session {@code at} and in its place, clashes with the sessions around it: another hard
     * one the same day, or a clash with the day before or the day after ({@link MixedWeeks#clashes}).
     */
    static boolean clashes(List<PlanWriter.Session> read, int at, SportType sport) {
        PlanWriter.Session replaced = read.get(at);
        LocalDate day = replaced.day();
        PlanWriter.Session test = new PlanWriter.Session(day, sport, replaced.kind(), MixedWeeks.testOf(sport), null, null,
                List.of(), null, null);
        for (int i = 0; i < read.size(); i++) {
            if (i == at) {
                continue;
            }
            PlanWriter.Session other = read.get(i);
            if (other.day().equals(day) && MixedWeeks.hard(other)
                    || other.day().equals(day.minusDays(1)) && MixedWeeks.clashes(other, test)
                    || other.day().equals(day.plusDays(1)) && MixedWeeks.clashes(test, other)) {
                return true;
            }
        }
        return false;
    }
}
