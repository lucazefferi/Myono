package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.model.PlanPurpose;
import app.myono.model.SportType;
import app.myono.service.PlanWriter.Load;
import app.myono.service.PlanWriter.Session;
import app.myono.service.PlanWriter.Week;
import app.myono.service.PlanWriter.Workout;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A general running plan reads like a coach's too (20/12): improve, a race of another distance, a return. Until then
 * {@link PlanWriter} rotated threshold, intervals and fartlek by week number, at a size read off the volume, so the
 * session did not climb, a deload ran another kind, the long run followed the volume alone, and every easy run was the
 * same. The rules come from the running guide, like {@link ARaceBlockReadsLikeACoachsTest}'s.
 */
class AGeneralPlanReadsLikeACoachsTest {

    private static final LocalDate MONDAY = LocalDate.of(2027, 1, 4);
    private static final int FLAT = 270;
    private static final List<SportType> RUNS = List.of(SportType.RUNNING, SportType.TRAIL);
    private static final List<Workout> HARD = List.of(Workout.RUN_THRESHOLD, Workout.RUN_INTERVALS, Workout.RUN_FARTLEK,
            Workout.RUN_HILLS);

    /** The long run, steady or with a quicker end (28/12). */
    private static final Workout[] LONGS = {Workout.RUN_LONG, Workout.RUN_LONG_BUILD};

    private static List<Week> plan(PlanPurpose purpose, SportType sport, int perWeek, int weeks, String km) {
        LocalDate end = MONDAY.plusWeeks(weeks).minusDays(2);
        LocalDate race = purpose == PlanPurpose.RACE ? end : null;
        return PlanWriter.write(new PlanWriter.Spec(purpose, sport, null, MONDAY, MONDAY, end, race, perWeek, Set.of(),
                Set.of(), new BigDecimal(km), FLAT, false));
    }

    private static List<Session> of(Week week, Workout... workouts) {
        List<Workout> wanted = List.of(workouts);
        return week.sessions().stream().filter(one -> wanted.contains(one.workout())).toList();
    }

    private static int reps(Session session) {
        return ((Number) session.args().get(0)).intValue();
    }

    /** What climbs in a hard run: threshold minutes, interval metres, fartlek minutes, hill repeats. */
    private static int work(Session session) {
        return switch (session.workout()) {
            case RUN_THRESHOLD -> reps(session) * ((Number) session.args().get(1)).intValue();
            case RUN_INTERVALS -> reps(session) * metres(session);
            default -> reps(session);
        };
    }

    /** The size of one rep, which a deload keeps: minutes or metres. */
    private static int unit(Session session) {
        return switch (session.workout()) {
            case RUN_THRESHOLD -> ((Number) session.args().get(1)).intValue();
            case RUN_INTERVALS -> metres(session);
            default -> 1;
        };
    }

    private static int metres(Session session) {
        return Integer.parseInt(session.args().get(1).toString().replace(".", ""));
    }

    private static int fewest(Workout workout) {
        return workout == Workout.RUN_THRESHOLD ? 2 : workout == Workout.RUN_INTERVALS ? 3 : 4;
    }

    private static boolean loading(Week week) {
        return week.load() == Load.LOAD || week.load() == Load.START_TEST;
    }

    private static int seconds(String mmss) {
        String[] parts = mmss.split(":");
        return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
    }

    @Test
    @DisplayName("ogni seduta dura sale a gradini: nelle settimane di carico il suo lavoro non scende mai, e sale")
    void eachHardRunClimbs() {
        for (PlanPurpose purpose : List.of(PlanPurpose.IMPROVE_SPORT, PlanPurpose.RACE)) {
            for (SportType sport : RUNS) {
                for (int perWeek = 3; perWeek <= 6; perWeek++) {
                    Map<Workout, Integer> last = new EnumMap<>(Workout.class);
                    Map<Workout, Integer> rungs = new EnumMap<>(Workout.class);
                    for (Week week : plan(purpose, sport, perWeek, 16, "80")) {
                        if (week.load() != Load.LOAD) {
                            continue;
                        }
                        for (Session hard : of(week, HARD.toArray(Workout[]::new))) {
                            Integer was = last.put(hard.workout(), work(hard));
                            if (was != null) {
                                assertThat(work(hard)).as("%s %s %d corse, settimana %d, %s", purpose, sport, perWeek,
                                        week.number(), hard.workout()).isGreaterThanOrEqualTo(was);
                                if (work(hard) > was) {
                                    rungs.merge(hard.workout(), 1, Integer::sum);
                                }
                            }
                        }
                    }
                    assertThat(rungs).as("%s %s %d corse: la soglia e le ripetute salgono davvero", purpose, sport,
                            perWeek).containsKeys(Workout.RUN_THRESHOLD, Workout.RUN_INTERVALS);
                }
            }
        }
    }

    @Test
    @DisplayName("lo scarico ripete le sedute dure dell'ultima settimana di carico, con due ripetute in meno")
    void aDeloadEasesTheLastHardWeek() {
        for (PlanPurpose purpose : List.of(PlanPurpose.IMPROVE_SPORT, PlanPurpose.RACE)) {
            for (int perWeek = 3; perWeek <= 6; perWeek++) {
                int deloads = 0;
                Week hardWeek = null;
                for (Week week : plan(purpose, SportType.RUNNING, perWeek, 16, "80")) {
                    if (week.load() == Load.LOAD) {
                        hardWeek = week;
                        continue;
                    }
                    if (week.load() != Load.DELOAD && week.load() != Load.TAPER || hardWeek == null) {
                        continue;
                    }
                    for (Session eased : of(week, HARD.toArray(Workout[]::new))) {
                        Session before = of(hardWeek, eased.workout()).stream().findFirst().orElse(null);
                        assertThat(before).as("%s %d corse, settimana %d: %s c'era nell'ultima di carico", purpose,
                                perWeek, week.number(), eased.workout()).isNotNull();
                        assertThat(unit(eased)).as("%s %d corse, settimana %d", purpose, perWeek, week.number())
                                .isEqualTo(unit(before));
                        assertThat(reps(eased)).as("%s %d corse, settimana %d", purpose, perWeek, week.number())
                                .isEqualTo(Math.max(fewest(eased.workout()), reps(before) - 2));
                        deloads++;
                    }
                }
                assertThat(deloads).as("%s %d corse: gli scarichi hanno la loro seduta dura", purpose, perWeek)
                        .isPositive();
            }
        }
    }

    @Test
    @DisplayName("il lungo cresce al più del 10% sul più lungo delle ultime quattro settimane, e resta sotto le 2 h 30'")
    void theLongRunGrowsTenPercentAtMost() {
        int longPace = FLAT + PlanWriter.LONG_OFFSET;
        for (PlanPurpose purpose : PlanPurpose.values()) {
            for (SportType sport : RUNS) {
                for (int perWeek = 2; perWeek <= 7; perWeek++) {
                    for (String km : List.of("30", "50", "80")) {
                        List<Week> weeks = plan(purpose, sport, perWeek, 16, km);
                        List<BigDecimal> longs = new ArrayList<>();
                        for (Week week : weeks) {
                            BigDecimal now = of(week, LONGS).stream().map(Session::km).findFirst()
                                    .orElse(null);
                            if (now != null) {
                                String said = "%s %s %d corse %s km, settimana %d".formatted(purpose, sport, perWeek,
                                        km, week.number());
                                assertThat(now.doubleValue() * longPace).as(said).isLessThanOrEqualTo(150 * 60);
                                BigDecimal recent = longs.subList(Math.max(0, longs.size() - 4), longs.size()).stream()
                                        .filter(java.util.Objects::nonNull).max(BigDecimal::compareTo).orElse(null);
                                if (recent != null) {
                                    BigDecimal most = recent.multiply(new BigDecimal("1.10"))
                                            .max(recent.add(BigDecimal.ONE));
                                    assertThat(now).as(said).isLessThanOrEqualTo(most);
                                }
                            }
                            longs.add(now);
                        }
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("i tetti della guida: soglia al 10% della settimana (almeno 20'), ripetute all'8% (almeno 3 km), mai oltre il lungo")
    void theGuidesCapsHold() {
        int thresholdPace = FLAT + PlanWriter.THRESHOLD_OFFSET;
        // The most a week of an improving plan can weigh: 20 km and the cap of 25% on top.
        double week = 20 * PlanWriter.IMPROVE_CAP;
        for (int perWeek = 3; perWeek <= 6; perWeek++) {
            for (Week one : plan(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, perWeek, 16, "20")) {
                BigDecimal longRun = of(one, LONGS).stream().map(Session::km).findFirst().orElse(null);
                for (Session hard : of(one, HARD.toArray(Workout[]::new))) {
                    String said = "%d corse, settimana %d, %s".formatted(perWeek, one.number(), hard.workout());
                    boolean fewest = reps(hard) == fewest(hard.workout());
                    if (hard.workout() == Workout.RUN_THRESHOLD && !fewest) {
                        assertThat(work(hard) * 60d).as(said)
                                .isLessThanOrEqualTo(Math.max(week * .10 * thresholdPace, 20 * 60));
                    }
                    if (hard.workout() == Workout.RUN_INTERVALS && !fewest) {
                        assertThat(work(hard) / 1000d).as(said).isLessThanOrEqualTo(Math.max(week * .08, 3));
                    }
                    if (longRun != null && !fewest) {
                        assertThat(hard.km()).as(said).isLessThanOrEqualTo(longRun);
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("le corse facili sono diverse: il recupero da sei corse, il medio da 40 km nelle settimane di carico")
    void theEasyRunsDiffer() {
        int easyPace = FLAT + PlanWriter.EASY_OFFSET;
        for (SportType sport : RUNS) {
            for (PlanPurpose purpose : List.of(PlanPurpose.IMPROVE_SPORT, PlanPurpose.RACE)) {
                int recoveries = 0;
                int mediums = 0;
                for (Week week : plan(purpose, sport, 6, 16, "50")) {
                    String said = "%s %s, settimana %d".formatted(sport, purpose, week.number());
                    for (Session recovery : of(week, Workout.RUN_RECOVERY)) {
                        recoveries++;
                        assertThat(seconds(recovery.args().get(1).toString())).as(said).isEqualTo(easyPace + 15);
                        assertThat(recovery.km().doubleValue() * (easyPace + 15)).as(said).isLessThanOrEqualTo(45 * 60);
                        assertThat(of(week, Workout.RUN_EASY, Workout.RUN_STRIDES, Workout.RUN_MEDIUM)).as(said)
                                .allSatisfy(easy -> assertThat(easy.day()).isAfter(recovery.day()));
                    }
                    BigDecimal longRun = of(week, LONGS).stream().map(Session::km).findFirst().orElse(null);
                    for (Session medium : of(week, Workout.RUN_MEDIUM)) {
                        mediums++;
                        assertThat(week.load()).as(said).isEqualTo(Load.LOAD);
                        assertThat(longRun).as(said).isNotNull();
                        assertThat(medium.km()).as(said).isLessThan(longRun);
                        assertThat(of(week, Workout.RUN_EASY)).as(said)
                                .allSatisfy(easy -> assertThat(easy.km()).isLessThan(medium.km()));
                        LocalDate longDay = of(week, LONGS).get(0).day();
                        assertThat(medium.day()).as(said + ": mai la vigilia del lungo").isNotEqualTo(longDay.minusDays(1));
                    }
                }
                assertThat(recoveries).as("%s %s", sport, purpose).isPositive();
                assertThat(mediums).as("%s %s", sport, purpose).isPositive();
            }
        }
        assertThat(plan(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, 6, 16, "30")).as("sotto i 40 km nessun medio")
                .allSatisfy(week -> assertThat(of(week, Workout.RUN_MEDIUM)).isEmpty());
        assertThat(plan(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, 5, 16, "50")).as("con cinque corse nessun recupero")
                .allSatisfy(week -> assertThat(of(week, Workout.RUN_RECOVERY)).isEmpty());
    }

    @Test
    @DisplayName("gli allunghi salgono nelle settimane di carico che li hanno, e nello scarico restano quelli di prima")
    void theStridesClimb() {
        Integer last = null;
        boolean climbed = false;
        for (Week week : plan(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, 5, 20, "50")) {
            for (Session strides : of(week, Workout.RUN_STRIDES)) {
                int count = ((Number) strides.args().get(2)).intValue();
                if (last != null) {
                    if (loading(week)) {
                        assertThat(count).as("settimana %d", week.number()).isGreaterThanOrEqualTo(last);
                        climbed |= count > last;
                    } else {
                        assertThat(count).as("scarico, settimana %d", week.number()).isEqualTo(last);
                    }
                }
                last = count;
            }
        }
        assertThat(climbed).as("gli allunghi salgono").isTrue();
    }

    @Test
    @DisplayName("rientro da un infortunio: il cammina-corri sale di un gradino ogni settimana di carico, e lo scarico lo ripete")
    void theRunWalkClimbs() {
        int[][] ladder = {{8, 1, 1}, {7, 2, 1}, {6, 3, 1}, {5, 4, 1}, {4, 5, 1}, {3, 8, 1}, {2, 12, 1}};
        for (SportType sport : RUNS) {
            for (int perWeek = 3; perWeek <= 6; perWeek++) {
                int rung = -1;
                int walks = 0;
                for (Week week : plan(PlanPurpose.INJURY_RETURN, sport, perWeek, 16, "30")) {
                    List<Session> runWalk = of(week, Workout.RUN_WALK);
                    if (runWalk.isEmpty()) {
                        continue;
                    }
                    rung = week.load() == Load.DELOAD ? Math.max(0, rung) : Math.min(ladder.length - 1, rung + 1);
                    for (Session one : runWalk) {
                        walks++;
                        assertThat(one.args()).as("%s %d corse, settimana %d", sport, perWeek, week.number())
                                .containsExactly(ladder[rung][0], ladder[rung][1], ladder[rung][2]);
                    }
                }
                assertThat(walks).as("%s %d corse", sport, perWeek).isPositive();
                assertThat(rung).as("%s %d corse: il cammina-corri sale", sport, perWeek).isGreaterThanOrEqualTo(2);
            }
        }
    }

    @Test
    @DisplayName("rientro a un'attività: gli allunghi ci sono già dalla prima settimana, e poi a settimane alterne")
    void anActivityReturnHasStridesFromTheStart() {
        for (SportType sport : RUNS) {
            for (int perWeek = 3; perWeek <= 6; perWeek++) {
                List<Week> weeks = plan(PlanPurpose.ACTIVITY_RETURN, sport, perWeek, 8, "30");
                for (int n : List.of(1, 3)) {
                    assertThat(of(weeks.get(n - 1), Workout.RUN_STRIDES)).as("%s %d corse, settimana %d", sport,
                            perWeek, n).isNotEmpty();
                }
                assertThat(of(weeks.get(1), Workout.RUN_STRIDES)).as("%s %d corse, settimana 2", sport, perWeek)
                        .isEmpty();
            }
        }
    }
}
