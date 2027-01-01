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
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import app.myono.dto.DisciplineMix;
import app.myono.dto.PlanWishes;
import app.myono.model.Experience;
import app.myono.model.PlanPurpose;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.service.PlanWriter.Session;
import app.myono.service.PlanWriter.Workout;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The rules of the week hold on every plan, not on the one that was reported (28/12: «non devi sistemare le singole istanze,
 * devono esserci delle regole che le disciplinano», after a proposal with the legs on Tuesday, a quads recall on Thursday and
 * the long run on Friday). For every mix of sessions, with the athlete's own cards and with Myono's, and for every couple of
 * days off, this test tries all the orders of each week by itself: when one keeps the legs fresh, the plan's week does too.
 */
class TheWeekKeepsItsRulesTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 28);

    private static final Set<Workout> KEY_RUNS = EnumSet.of(Workout.RUN_THRESHOLD, Workout.RUN_INTERVALS,
            Workout.RUN_FARTLEK, Workout.RUN_HILLS, Workout.RUN_PROGRESSIVE, Workout.RUN_TEST, Workout.RUN_LONG,
            Workout.RUN_LONG_BUILD);
    private static final Set<Workout> LEG_GYMS = EnumSet.of(Workout.GYM_HEAVY, Workout.GYM_HEAVY_LOWER, Workout.GYM_TEST,
            Workout.GYM_LEGS, Workout.GYM_VOLUME);

    private static final Set<Workout> ARM_GYMS = EnumSet.of(Workout.GYM_HEAVY, Workout.GYM_HEAVY_UPPER, Workout.GYM_TEST,
            Workout.GYM_VOLUME);
    private static final Set<Workout> HARD_SWIMS = EnumSet.of(Workout.SWIM_PACE, Workout.SWIM_SPEED, Workout.SWIM_TEST,
            Workout.SWIM_LONG);

    private static final List<String> MIXES = List.of("RUNNING:2,STRENGTH:3", "RUNNING:2,STRENGTH:2", "RUNNING:1,STRENGTH:3",
            "RUNNING:3,STRENGTH:2", "RUNNING:3,STRENGTH:3", "RUNNING:4,STRENGTH:2", "RUNNING:2,STRENGTH:2,SWIMMING:1");

    /** The reported cards: legs, back with a quads recall, back. */
    static final List<MixedWeeks.Card> OWN_CARDS = List.of(
            card(SessionLoads.Intensity.HEAVY, SessionLoads.Intensity.LIGHT),
            card(SessionLoads.Intensity.MODERATE, SessionLoads.Intensity.HEAVY),
            card(SessionLoads.Intensity.LIGHT, SessionLoads.Intensity.HEAVY));

    private static MixedWeeks.Card card(SessionLoads.Intensity legs, SessionLoads.Intensity upper) {
        Map<SessionLoads.Region, SessionLoads.Intensity> regions = new EnumMap<>(SessionLoads.Region.class);
        regions.put(SessionLoads.Region.LOWER, legs);
        regions.put(SessionLoads.Region.UPPER, upper);
        return new MixedWeeks.Card(UUID.randomUUID(), new SessionLoads.Load(regions, Map.of(), List.of(), true), true, 2, 20);
    }

    private static List<MixedWeeks.Week> plan(String mix, Set<DayOfWeek> off, List<MixedWeeks.Card> cards, boolean saidNo) {
        return plan(mix, off, cards, saidNo, false);
    }

    private static List<MixedWeeks.Week> plan(String mix, Set<DayOfWeek> off, List<MixedWeeks.Card> cards, boolean saidNo,
            boolean saidYes) {
        return planFrom(MONDAY, mix, off, cards, saidNo, saidYes);
    }

    private static List<MixedWeeks.Week> planFrom(LocalDate start, String mix, Set<DayOfWeek> off, List<MixedWeeks.Card> cards,
            boolean saidNo, boolean saidYes) {
        PlanWriter.Spec spec = new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, start, start,
                MONDAY.plusWeeks(6).minusDays(1), null, 5, off, Set.of(), new BigDecimal("20"), 330, false, Map.of(),
                new PlanWriter.Levels(null, null, null, Experience.TWO_TO_FOUR), List.of());
        return MixedWeeks.write(spec, DisciplineMix.read(mix),
                new MixedWeeks.Extras(List.of(), saidYes, cards, PlanWishes.NONE, saidNo));
    }

    private static List<Set<DayOfWeek>> daysOff() {
        List<Set<DayOfWeek>> all = new ArrayList<>();
        all.add(EnumSet.noneOf(DayOfWeek.class));
        for (DayOfWeek one : DayOfWeek.values()) {
            for (DayOfWeek two : DayOfWeek.values()) {
                if (one.compareTo(two) <= 0) {
                    all.add(EnumSet.of(one, two));
                }
            }
        }
        return all;
    }

    private static boolean legWork(Session one) {
        return one.sport() == SportType.STRENGTH && (one.load() == null ? LEG_GYMS.contains(one.workout())
                : one.load().of(SessionLoads.Region.LOWER).compareTo(SessionLoads.Intensity.MODERATE) >= 0);
    }

    private static boolean armWork(Session one) {
        return one.sport() == SportType.STRENGTH && (one.load() == null ? ARM_GYMS.contains(one.workout())
                : one.load().of(SessionLoads.Region.UPPER) == SessionLoads.Intensity.HEAVY);
    }

    /** Tired legs before a hard or a long run, or tired arms before a hard swim. */
    private static boolean comesTired(Session before, Session today) {
        if (before == null || today == null) {
            return false;
        }
        return KEY_RUNS.contains(today.workout()) && (KEY_RUNS.contains(before.workout()) || legWork(before))
                || HARD_SWIMS.contains(today.workout()) && armWork(before);
    }

    /** The sessions of a week, by weekday from 1 to 7, that come tired: day by day, after last Sunday, on the Monday after. */
    private static int tired(Session[] week, Session lastSunday) {
        int tired = comesTired(lastSunday, week[1]) ? 1 : 0;
        for (int d = 2; d <= 7; d++) {
            tired += comesTired(week[d - 1], week[d]) ? 1 : 0;
        }
        boolean comesBack = week[7] != null && week[1] != null && !PlanTests.Test.is(week[7].workout())
                && !PlanTests.Test.is(week[1].workout());
        return tired + (comesBack && comesTired(week[7], week[1]) ? 1 : 0);
    }

    /** What stands above the fresh legs: a test before its sport's other sessions, no two alike in a row for who said no. */
    private static boolean allowed(Session[] week, Session lastSunday, boolean firstWeek, boolean saidNo) {
        for (int d = 1; d <= 7; d++) {
            Session one = week[d];
            Session before = d == 1 ? lastSunday : week[d - 1];
            if (one == null) {
                continue;
            }
            if (saidNo && before != null && before.sport() == one.sport()) {
                return false;
            }
            for (int later = d + 1; firstWeek && later <= 7; later++) {
                if (week[later] != null && week[later].sport() == one.sport()
                        && PlanTests.Test.is(week[later].workout())) {
                    return false;
                }
            }
        }
        return !saidNo || week[7] == null || week[1] == null || week[7].sport() != week[1].sport();
    }

    /** The fewest tired legs any allowed order of these sessions has, or -1 when no order is allowed. */
    private static int fewest(List<Session> sessions, int i, Session[] week, List<Integer> open, Session lastSunday,
            boolean firstWeek, boolean saidNo) {
        if (i == sessions.size()) {
            return allowed(week, lastSunday, firstWeek, saidNo) ? tired(week, lastSunday) : -1;
        }
        int best = -1;
        for (int d : open) {
            if (best != 0 && week[d] == null) {
                week[d] = sessions.get(i);
                int found = fewest(sessions, i + 1, week, open, lastSunday, firstWeek, saidNo);
                best = found >= 0 && (best < 0 || found < best) ? found : best;
                week[d] = null;
            }
        }
        return best;
    }

    private static void check(List<MixedWeeks.Card> cards, boolean saidNo) {
        int keptFresh = 0;
        for (String mix : MIXES) {
            for (Set<DayOfWeek> off : daysOff()) {
                List<Integer> open = EnumSet.complementOf(off.isEmpty() ? EnumSet.noneOf(DayOfWeek.class) : EnumSet.copyOf(off))
                        .stream().map(DayOfWeek::getValue).toList();
                Session lastSunday = null;
                for (MixedWeeks.Week week : plan(mix, off, cards, saidNo)) {
                    Session[] placed = new Session[8];
                    week.sessions().forEach(one -> placed[one.session().day().getDayOfWeek().getValue()] = one.session());
                    List<Session> sessions = week.sessions().stream().map(MixedWeeks.Placed::session).toList();
                    if (fewest(sessions, 0, new Session[8], open, lastSunday, week.number() == 1, saidNo) == 0) {
                        assertThat(tired(placed, lastSunday)).as("%s, no %s, settimana %d: %s", mix, off, week.number(),
                                sessions.stream().map(one -> one.day().getDayOfWeek() + " " + one.workout()).toList())
                                .isZero();
                        keptFresh++;
                    }
                    lastSunday = placed[7];
                }
            }
        }
        assertThat(keptFresh).as("le settimane con un ordine che tiene le gambe fresche").isGreaterThan(400);
    }

    @Test
    @DisplayName("con le schede dell'atleta: mai gambe, nemmeno un richiamo, il giorno prima di una corsa dura o lunga, se un ordine c'è")
    void theAthletesCardsLeaveTheLegsFresh() {
        check(OWN_CARDS, false);
    }

    @Test
    @DisplayName("con le palestre di Myono: lo stesso, su ogni incrocio di sedute e di giorni «no»")
    void myonosGymsLeaveTheLegsFresh() {
        check(List.of(), false);
    }

    @Test
    @DisplayName("e lo stesso per chi non vuole due sedute uguali di fila")
    void soDoTheWeeksWithoutTwoAlikeInARow() {
        check(OWN_CARDS, true);
    }

    /**
     * <i>«Ti sembra normale mettere gambe, richiamo il giorno dopo e quello dopo ancora il lungo»</i>: after the first rules the
     * recall was still on the Monday after the leg day, for who said that two gyms may be in a row. The strength test
     * takes the place of the leg card: beside it, the weeks with a test had three gyms for the legs and no order was left.
     */
    @Test
    @DisplayName("gambe in palestra e il giorno dopo un richiamo: mai, nemmeno fra domenica e lunedì, con il sì a due palestre di fila")
    void theGymDoesNotTrainTheLegsTwoDaysRunning() {
        for (String mix : List.of("RUNNING:2,STRENGTH:3", "RUNNING:2,STRENGTH:2", "RUNNING:1,STRENGTH:3", "RUNNING:3,STRENGTH:3")) {
            for (Set<DayOfWeek> off : List.of(Set.<DayOfWeek>of(), Set.of(DayOfWeek.SUNDAY))) {
                Session yesterday = null;
                for (MixedWeeks.Week week : plan(mix, off, OWN_CARDS, false, true)) {
                    for (MixedWeeks.Placed one : week.sessions()) {
                        Session today = one.session();
                        assertThat(yesterday != null && yesterday.day().plusDays(1).equals(today.day()) && legWork(yesterday)
                                && legWork(today)).as("%s, no %s, settimana %d: %s", mix, off, week.number(), week.sessions()
                                        .stream().map(at -> at.session().day().getDayOfWeek() + " " + at.session().workout()
                                                + (legWork(at.session()) ? "*" : "")).toList()).isFalse();
                        yesterday = today;
                    }
                }
            }
        }
    }

    /** One run and three gyms, with a yes to two gyms in a row: week 7 closed with the chest card and week 8 opened with it. */
    @Test
    @DisplayName("la stessa scheda non torna il giorno dopo, nemmeno fra domenica e lunedì, con il sì a due palestre di fila")
    void aCardNeverComesBackTheDayAfter() {
        for (String mix : MIXES) {
            for (Set<DayOfWeek> off : daysOff()) {
                for (List<MixedWeeks.Card> cards : List.of(OWN_CARDS, List.<MixedWeeks.Card>of())) {
                    Session yesterday = null;
                    for (MixedWeeks.Week week : plan(mix, off, cards, false, true)) {
                        for (MixedWeeks.Placed one : week.sessions()) {
                            Session today = one.session();
                            assertThat(yesterday != null && yesterday.day().plusDays(1).equals(today.day())
                                    && yesterday.sport() == SportType.STRENGTH && yesterday.sport() == today.sport()
                                    && yesterday.workout() == today.workout()
                                    && Objects.equals(yesterday.scheduleId(), today.scheduleId()))
                                    .as("%s, no %s, settimana %d, %s", mix, off, week.number(), today.day().getDayOfWeek())
                                    .isFalse();
                            yesterday = today;
                        }
                    }
                }
            }
        }
    }

    /** Three runs and three gyms, started on a Friday: the long run was on every Friday, for a rest on the Thursday. */
    @Test
    @DisplayName("chi ha libero il fine settimana ci trova il lungo, in qualunque giorno cominci il piano")
    void theLongRunIsAtTheWeekend() {
        for (String mix : MIXES.stream().filter(mix -> !mix.startsWith("RUNNING:1")).toList()) {
            for (List<MixedWeeks.Card> cards : List.of(OWN_CARDS, List.<MixedWeeks.Card>of())) {
                for (int later = 0; later < 7; later++) {
                    List<MixedWeeks.Week> weeks = planFrom(MONDAY.plusDays(later), mix, Set.of(), cards, false, true);
                    assertThat(weeks.subList(1, weeks.size()).stream().flatMap(week -> week.sessions().stream())
                            .map(MixedWeeks.Placed::session).filter(one -> one.kind() == SessionKind.LONG_RUN)
                            .map(one -> one.day().getDayOfWeek()))
                            .as("%s, da %s", mix, MONDAY.plusDays(later).getDayOfWeek())
                            .isNotEmpty().allMatch(day -> day.compareTo(DayOfWeek.SATURDAY) >= 0);
                }
            }
        }
    }

    /**
     * 01/01, Davide: <i>«stesse schede per 12 settimane va bene ma un po' di rotazione nei giorni»</i>. Until then every week was
     * the one before, card by card.
     */
    @Test
    @DisplayName("le schede cambiano giorno da una settimana all'altra, e quasi sempre dentro agli stessi giorni di allenamento")
    void theCardsChangeTheirDays() {
        int sameDays = 0;
        int alike = 0;
        int couples = 0;
        for (String mix : MIXES) {
            for (Set<DayOfWeek> off : List.of(Set.<DayOfWeek>of(), Set.of(DayOfWeek.WEDNESDAY))) {
                List<Map<DayOfWeek, UUID>> cards = new ArrayList<>();
                List<Set<DayOfWeek>> days = new ArrayList<>();
                List<MixedWeeks.Week> weeks = plan(mix, off, OWN_CARDS, false);
                for (MixedWeeks.Week week : weeks.subList(1, weeks.size() - 1)) {
                    Map<DayOfWeek, UUID> gym = new EnumMap<>(DayOfWeek.class);
                    Set<DayOfWeek> trained = EnumSet.noneOf(DayOfWeek.class);
                    week.sessions().forEach(one -> {
                        trained.add(one.session().day().getDayOfWeek());
                        if (one.session().scheduleId() != null) {
                            gym.put(one.session().day().getDayOfWeek(), one.session().scheduleId());
                        }
                    });
                    cards.add(gym);
                    days.add(trained);
                }
                for (int w = 1; w < cards.size(); w++) {
                    boolean turned = !cards.get(w).equals(cards.get(w - 1));
                    assertThat(turned || !off.isEmpty()).as("%s, settimana %d come quella prima", mix, w + 2).isTrue();
                    alike += turned ? 0 : 1;
                    sameDays += days.get(w).equals(days.get(w - 1)) ? 1 : 0;
                    couples++;
                }
            }
        }
        assertThat(alike).as("con un giorno in meno le regole sulle gambe tengono ferma qualche settimana, su %d", couples)
                .isLessThan(couples / 6);
        assertThat(sameDays).as("gli stessi giorni di allenamento, su %d", couples).isGreaterThan(couples * 3 / 4);
    }

    @Test
    @DisplayName("il test di forza prende il posto della scheda più pesante per le gambe, non dell'ultima spuntata")
    void theStrengthTestTakesTheLegCard() {
        UUID legs = OWN_CARDS.get(0).id();
        for (boolean lastTicked : new boolean[] {true, false}) {
            List<MixedWeeks.Card> cards = lastTicked ? List.of(OWN_CARDS.get(1), OWN_CARDS.get(2), OWN_CARDS.get(0)) : OWN_CARDS;
            List<MixedWeeks.Week> tests = plan("RUNNING:2,STRENGTH:3", Set.of(), cards, false).stream().filter(week -> week
                    .sessions().stream().anyMatch(one -> one.session().workout() == Workout.GYM_TEST)).toList();
            assertThat(tests).as("la prima e l'ultima").hasSize(2);
            assertThat(tests).allSatisfy(week -> assertThat(week.sessions()).extracting(one -> one.session().scheduleId())
                    .doesNotContain(legs).contains(OWN_CARDS.get(1).id(), OWN_CARDS.get(2).id()));
        }
    }

    @Test
    @DisplayName("e lo stesso un test di forza rimasto indietro, messo in una settimana già scritta")
    void aPendingStrengthTestTakesTheLegCardToo() {
        Session gym = new Session(MONDAY, SportType.STRENGTH, SessionKind.STRENGTH, Workout.GYM_HEAVY, null, 60, List.of());
        Session test = new Session(MONDAY, SportType.STRENGTH, SessionKind.STRENGTH, Workout.GYM_TEST, null, 60, List.of());
        List<Session> week = List.of(OWN_CARDS.get(1).instead(gym), OWN_CARDS.get(2).instead(gym), OWN_CARDS.get(0).instead(gym));

        assertThat(MixedWeeks.withTests(week, List.of(test))).extracting(Session::scheduleId)
                .containsExactly(OWN_CARDS.get(1).id(), OWN_CARDS.get(2).id(), null);
    }
}
