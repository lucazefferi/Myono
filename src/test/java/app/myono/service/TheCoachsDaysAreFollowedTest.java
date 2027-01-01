package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DisciplineMix;
import app.myono.dto.PlanReview;
import app.myono.dto.PlanReview.Role;
import app.myono.dto.PlanReview.Slot;
import app.myono.dto.PlanWishes;
import app.myono.model.Experience;
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;
import app.myono.service.PlanWriter.Session;

/**
 * The days the coach gives the sessions after reading the plan (28/12, {@link PlanReviewer}): the weeks go there, every week,
 * and never against the rules that keep the legs fresh. The coach may be wrong too: whatever order it answers, a week that
 * could be right stays right.
 */
class TheCoachsDaysAreFollowedTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 28);
    private static final Slot LONG = new Slot(SportType.RUNNING, Role.LONG);
    private static final Slot HARD = new Slot(SportType.RUNNING, Role.HARD);
    private static final Slot LEGS = new Slot(SportType.STRENGTH, Role.LEGS);
    private static final Slot UPPER = new Slot(SportType.STRENGTH, Role.UPPER);

    private static List<MixedWeeks.Week> plan(String mix, Set<DayOfWeek> off, PlanReview review) {
        return plan(mix, off, review, List.of(), false);
    }

    private static List<MixedWeeks.Week> plan(String mix, Set<DayOfWeek> off, PlanReview review, List<MixedWeeks.Card> cards,
            boolean saidYes) {
        PlanWriter.Spec spec = new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, MONDAY, MONDAY,
                MONDAY.plusWeeks(6).minusDays(1), null, 5, off, Set.of(), new BigDecimal("25"), 330, false, Map.of(),
                new PlanWriter.Levels(null, null, null, Experience.TWO_TO_FOUR), List.of());
        return MixedWeeks.write(spec, DisciplineMix.read(mix), new MixedWeeks.Extras(List.of(), saidYes, cards,
                PlanWishes.NONE, false, List.of(), false, List.of(), review));
    }

    private static Map<DayOfWeek, Slot> days(MixedWeeks.Week week) {
        Map<DayOfWeek, Slot> days = new EnumMap<>(DayOfWeek.class);
        week.sessions().forEach(one -> days.put(one.session().day().getDayOfWeek(), MixedWeeks.slotOf(one.session())));
        return days;
    }

    /** Every way to put these slots on the days, one each. */
    private static List<Map<DayOfWeek, Slot>> orders(List<Slot> slots, List<DayOfWeek> open) {
        List<Map<DayOfWeek, Slot>> all = new ArrayList<>();
        orders(slots, 0, open, new EnumMap<>(DayOfWeek.class), all);
        return all;
    }

    private static void orders(List<Slot> slots, int i, List<DayOfWeek> open, Map<DayOfWeek, Slot> so,
            List<Map<DayOfWeek, Slot>> all) {
        if (i == slots.size()) {
            all.add(new EnumMap<>(so));
            return;
        }
        for (DayOfWeek day : open) {
            if (!so.containsKey(day)) {
                so.put(day, slots.get(i));
                orders(slots, i + 1, open, so, all);
                so.remove(day);
            }
        }
    }

    /** Leg work or a key run the day before a key run, Sunday to Monday too. */
    private static boolean comesTired(Session before, Session today) {
        if (before == null || today == null || slot(today) != LONG && slot(today) != HARD) {
            return false;
        }
        Role role = MixedWeeks.slotOf(before).role();
        return slot(before) == LONG || slot(before) == HARD
                || before.sport() == SportType.STRENGTH && (role == Role.LEGS || role == Role.WHOLE);
    }

    private static Slot slot(Session one) {
        Slot slot = MixedWeeks.slotOf(one);
        return slot.equals(LONG) ? LONG : slot.equals(HARD) ? HARD : null;
    }

    /** Two gyms on the same muscles on consecutive days. */
    private static long alike(MixedWeeks.Week week) {
        List<Session> gyms = week.sessions().stream().map(MixedWeeks.Placed::session)
                .filter(one -> one.sport() == SportType.STRENGTH).toList();
        return gyms.stream().filter(one -> gyms.stream().anyMatch(other -> other.day().equals(one.day().plusDays(1))
                && MixedWeeks.alikeAgain(one, other))).count();
    }

    private static long tired(MixedWeeks.Week week, MixedWeeks.Week before) {
        List<Session> sessions = week.sessions().stream().map(MixedWeeks.Placed::session).toList();
        List<Session> all = new ArrayList<>(before == null ? List.of()
                : before.sessions().stream().map(MixedWeeks.Placed::session).toList());
        all.addAll(sessions);
        return sessions.stream().filter(today -> comesTired(all.stream()
                .filter(one -> one.day().equals(today.day().minusDays(1))).findFirst().orElse(null), today)).count();
    }

    @Test
    @DisplayName("il coach mette le gambe il giorno dopo la seduta dura e il lungo la domenica: una settimana sì e una no è così, e le altre girano")
    void theWeeksGoWhereTheCoachPutsThem() {
        List<MixedWeeks.Week> ours = plan("RUNNING:2,STRENGTH:2", Set.of(), PlanReview.NONE);
        Map<DayOfWeek, Slot> wanted = new EnumMap<>(Map.of(DayOfWeek.TUESDAY, HARD, DayOfWeek.WEDNESDAY, LEGS,
                DayOfWeek.FRIDAY, UPPER, DayOfWeek.SUNDAY, LONG));
        assertThat(days(ours.get(1)).values()).as("le stesse sedute").containsExactlyInAnyOrderElementsOf(wanted.values());
        assertThat(days(ours.get(1))).as("Java aveva scelto un altro ordine").isNotEqualTo(wanted);

        List<MixedWeeks.Week> theirs = plan("RUNNING:2,STRENGTH:2", Set.of(), new PlanReview(wanted, List.of()));

        int full = 0;
        int turned = 0;
        for (MixedWeeks.Week week : theirs.subList(1, theirs.size())) {
            if (counts(days(week)).equals(counts(wanted))) {
                if (week.number() % 2 == 0) {
                    assertThat(days(week)).as("settimana %d", week.number()).isEqualTo(wanted);
                }
                turned += days(week).equals(wanted) ? 0 : 1;
                full++;
            }
        }
        assertThat(full).as("le settimane con le stesse sedute").isGreaterThan(2);
        assertThat(turned).as("01/01: fra una e l'altra i giorni cambiano").isPositive();
        assertThat(theirs.stream().mapToInt(week -> week.sessions().size()).sum()).as("nessuna seduta persa")
                .isEqualTo(ours.stream().mapToInt(week -> week.sessions().size()).sum());
    }

    private static Map<Slot, Long> counts(Map<DayOfWeek, Slot> days) {
        return days.values().stream().collect(java.util.stream.Collectors.groupingBy(slot -> slot,
                java.util.stream.Collectors.counting()));
    }

    @Test
    @DisplayName("e qualunque ordine risponda, le gambe restano fresche prima di una corsa dura o lunga, e gli stessi muscoli non"
            + " vanno in palestra due giorni di fila, dove Java ci riusciva")
    void noAnswerOfTheCoachTiresTheLegs() {
        int tried = 0;
        for (String mix : List.of("RUNNING:2,STRENGTH:2", "RUNNING:1,STRENGTH:3", "RUNNING:3,STRENGTH:1")) {
            for (Set<DayOfWeek> off : List.of(EnumSet.of(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY),
                    EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))) {
                List<MixedWeeks.Week> ours = plan(mix, off, PlanReview.NONE);
                for (Map<DayOfWeek, Slot> order : orders(List.copyOf(days(ours.get(1)).values()),
                        List.copyOf(EnumSet.complementOf(EnumSet.copyOf(off))))) {
                    List<MixedWeeks.Week> theirs = plan(mix, off, new PlanReview(order, List.of()));
                    for (int w = 0; w < theirs.size(); w++) {
                        if (tired(ours.get(w), w == 0 ? null : ours.get(w - 1)) == 0) {
                            assertThat(tired(theirs.get(w), w == 0 ? null : theirs.get(w - 1)))
                                    .as("%s, no %s, il coach dice %s, settimana %d: %s", mix, off, order, w + 1,
                                            days(theirs.get(w))).isZero();
                        }
                        assertThat(alike(theirs.get(w))).as("%s, no %s, il coach dice %s, settimana %d", mix, off, order, w + 1)
                                .isLessThanOrEqualTo(alike(ours.get(w)));
                    }
                    tried++;
                }
            }
        }
        assertThat(tried).as("gli ordini provati").isGreaterThan(500);
    }

    /** The reported week, with the athlete's own cards and their yes to two gyms in a row: the recall next to the leg day. */
    @Test
    @DisplayName("nemmeno con il sì a due palestre di fila il coach rimette il richiamo delle gambe accanto alle gambe")
    void theCoachDoesNotPutTheRecallNextToTheLegs() {
        Slot recall = new Slot(SportType.STRENGTH, Role.WHOLE);
        for (Map<DayOfWeek, Slot> order : List.of(
                Map.of(DayOfWeek.MONDAY, recall, DayOfWeek.WEDNESDAY, HARD, DayOfWeek.THURSDAY, UPPER, DayOfWeek.SATURDAY, LONG,
                        DayOfWeek.SUNDAY, LEGS),
                Map.of(DayOfWeek.MONDAY, HARD, DayOfWeek.TUESDAY, LEGS, DayOfWeek.WEDNESDAY, recall, DayOfWeek.THURSDAY, UPPER,
                        DayOfWeek.SATURDAY, LONG))) {
            List<MixedWeeks.Week> weeks = plan("RUNNING:2,STRENGTH:3", Set.of(), new PlanReview(order, List.of()),
                    TheWeekKeepsItsRulesTest.OWN_CARDS, true);
            for (int w = 2; w < weeks.size() - 1; w++) {
                List<Session> two = new ArrayList<>(weeks.get(w - 1).sessions().stream().map(MixedWeeks.Placed::session).toList());
                two.addAll(weeks.get(w).sessions().stream().map(MixedWeeks.Placed::session).toList());
                assertThat(two).as("%s, settimana %d: %s", order, w + 1, days(weeks.get(w))).noneMatch(one -> two.stream()
                        .anyMatch(next -> next.day().equals(one.day().plusDays(1)) && MixedWeeks.legsInTheGymAgain(one, next)));
            }
        }
    }
}
