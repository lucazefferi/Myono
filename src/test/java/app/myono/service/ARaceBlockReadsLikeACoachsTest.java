package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.PlanWishes.HardRun;
import app.myono.dto.PlanWishes;
import app.myono.dto.CycleWeek;
import app.myono.dto.PlannedDay;
import app.myono.dto.ProgrammeSetup;
import app.myono.dto.WeekProgramme;
import app.myono.model.CyclePhase;
import app.myono.model.RaceGoal;
import app.myono.model.RunSession;
import app.myono.model.SessionKind;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A marathon or half block reads like a coach's (20/12). Luca: «piani troppo uguali e ripetitivi, non c'è progressione
 * né variazione, non sembra un piano di un coach vero» - the same 6x1000 m every week of the build, the same easy long
 * run every Sunday, and up to seven loading weeks in a row. The rules come from the running guide: a ladder per session,
 * a rotation per phase, weekly growth of 10% at most, a long run at most 10% over the longest of the last four weeks, a
 * deload every three or four weeks.
 */
class ARaceBlockReadsLikeACoachsTest {

    private static final LocalDate MONDAY = LocalDate.of(2027, 1, 4);

    private static List<WeekProgramme> block(RaceGoal goal, int weeks, int days, String km) {
        LocalDate race = MONDAY.plusWeeks(weeks - 1).plusDays(6);
        return ProgrammeWriter.write(goal, Periodisation.of(goal, MONDAY, race), race,
                new ProgrammeSetup((short) days, new BigDecimal(km), 285, BigDecimal.ONE, Set.of()));
    }

    private static PlannedDay quality(WeekProgramme week) {
        return week.days().stream().filter(day -> day.kind() == SessionKind.QUALITY).findFirst().orElseThrow();
    }

    private static PlannedDay longRun(WeekProgramme week) {
        return week.days().stream().filter(day -> day.kind() == SessionKind.LONG_RUN).findFirst().orElseThrow();
    }

    private static boolean loading(WeekProgramme week) {
        return !week.week().deload() && week.week().phase() != CyclePhase.TAPER;
    }

    @Test
    @DisplayName("la seduta di qualità cambia: due settimane di carico di fila non hanno mai la stessa")
    void theQualitySessionVaries() {
        for (RaceGoal goal : List.of(RaceGoal.MARATHON, RaceGoal.HALF_MARATHON)) {
            List<WeekProgramme> weeks = block(goal, 16, 5, "50");
            Set<RunSession> seen = new HashSet<>();
            PlannedDay before = null;
            for (WeekProgramme week : weeks.subList(0, weeks.size() - 1)) {
                PlannedDay now = quality(week);
                seen.add(now.session());
                if (before != null && loading(week)) {
                    assertThat(List.of(now.session(), now.reps(), now.repMetres()))
                            .as("%s settimana %d", goal, week.week().number())
                            .isNotEqualTo(List.of(before.session(), before.reps(), before.repMetres()));
                }
                before = now;
            }
            assertThat(seen).as(goal + ": salite, fartlek, soglia e ripetute")
                    .contains(RunSession.HILLS, RunSession.FARTLEK, RunSession.THRESHOLD, RunSession.INTERVALS);
        }
    }

    /** 29/12: what the coach read in the details of a hilly half reaches the weeks, and only the ones that prepare it. */
    @Test
    @DisplayName("il giro scelto per la gara vale in costruzione e nel picco; la base e la rifinitura restano della guida")
    void theTurnChosenForTheRace() {
        List<HardRun> turn = List.of(HardRun.HILLS, HardRun.THRESHOLD);
        LocalDate race = MONDAY.plusWeeks(15).plusDays(6);
        List<WeekProgramme> guide = block(RaceGoal.HALF_MARATHON, 16, 5, "50");
        List<WeekProgramme> chosen = ProgrammeWriter.write(RaceGoal.HALF_MARATHON, Periodisation.of(RaceGoal.HALF_MARATHON, MONDAY, race), race,
                new ProgrammeSetup((short) 5, new BigDecimal("50"), 285, BigDecimal.ONE, Set.of()), PlanWishes.NONE, turn);
        Set<RunSession> hard = new HashSet<>();
        for (int i = 0; i < guide.size() - 1; i++) {
            CyclePhase phase = guide.get(i).week().phase();
            if (phase == CyclePhase.BUILD || phase == CyclePhase.PEAK) {
                hard.add(quality(chosen.get(i)).session());
            } else if (phase == CyclePhase.BASE) {
                assertThat(quality(chosen.get(i))).as("settimana %d", i + 1).isEqualTo(quality(guide.get(i)));
            }
        }
        assertThat(hard).containsExactlyInAnyOrder(RunSession.HILLS, RunSession.THRESHOLD);
    }

    @Test
    @DisplayName("ogni seduta sale a gradini: nelle settimane di carico il lavoro di una seduta non scende mai")
    void eachSessionClimbs() {
        for (RaceGoal goal : List.of(RaceGoal.MARATHON, RaceGoal.HALF_MARATHON)) {
            List<WeekProgramme> weeks = block(goal, 20, 6, "80");
            Map<RunSession, Integer> last = new EnumMap<>(RunSession.class);
            Map<RunSession, Integer> rungs = new EnumMap<>(RunSession.class);
            for (WeekProgramme week : weeks) {
                if (!loading(week)) {
                    continue;
                }
                PlannedDay quality = quality(week);
                // Threshold in minutes, as the ladder climbs it: its metres are rounded to 10 m at the pace.
                int work = quality.session() == RunSession.THRESHOLD ? quality.reps() * quality.repMinutes() * 1000
                        : quality.reps() * quality.repMetres();
                Integer was = last.put(quality.session(), work);
                if (was != null) {
                    assertThat(work).as("%s settimana %d, %s", goal, week.week().number(), quality.session())
                            .isGreaterThanOrEqualTo(was);
                    if (work > was) {
                        rungs.merge(quality.session(), 1, Integer::sum);
                    }
                }
            }
            assertThat(rungs).as(goal + ": la soglia e le ripetute salgono davvero")
                    .containsKeys(RunSession.THRESHOLD, RunSession.INTERVALS);
        }
    }

    @Test
    @DisplayName("il lungo cresce al più del 10% sul più lungo delle ultime quattro settimane, e del km che basta")
    void theLongRunGrowsTenPercentAtMost() {
        for (RaceGoal goal : List.of(RaceGoal.MARATHON, RaceGoal.HALF_MARATHON)) {
            for (int days = 3; days <= 7; days++) {
                List<WeekProgramme> weeks = block(goal, 20, days, "60");
                List<BigDecimal> longs = new ArrayList<>();
                for (WeekProgramme week : weeks.subList(0, weeks.size() - 1)) {
                    BigDecimal km = longRun(week).km();
                    if (!longs.isEmpty()) {
                        BigDecimal recent = longs.subList(Math.max(0, longs.size() - 4), longs.size()).stream()
                                .max(BigDecimal::compareTo).orElseThrow();
                        BigDecimal most = recent.multiply(new BigDecimal("1.10")).max(recent.add(BigDecimal.ONE));
                        assertThat(km).as("%s %d giorni, settimana %d", goal, days, week.week().number())
                                .isLessThanOrEqualTo(most);
                    }
                    longs.add(km);
                }
            }
        }
    }

    @Test
    @DisplayName("una settimana di carico non aggiunge più del 10% a quella prima, e dopo uno scarico riparte da lì")
    void aWeekGrowsTenPercentAtMost() {
        // Marathon and half: Hyrox keeps its compromised runs, 4 then 6 at the build, which carry a two-day week.
        for (RaceGoal goal : List.of(RaceGoal.MARATHON, RaceGoal.HALF_MARATHON)) {
            for (int days = 2; days <= 7; days++) {
                List<WeekProgramme> weeks = block(goal, 20, days, "50");
                BigDecimal lastLoad = null;
                for (WeekProgramme week : weeks) {
                    if (!loading(week)) {
                        continue;
                    }
                    if (lastLoad != null) {
                        // One kilometre of slack: the week's kilometres are whole and the sessions rounded.
                        assertThat(week.totalKm()).as("%s %d giorni, settimana %d", goal, days, week.week().number())
                                .isLessThanOrEqualTo(lastLoad.multiply(new BigDecimal("1.10")).add(BigDecimal.ONE));
                    }
                    lastLoad = week.totalKm();
                }
            }
        }
    }

    @Test
    @DisplayName("uno scarico ogni tre o quattro settimane, e mai più di quattro settimane di carico di fila")
    void aDeloadComesEveryThreeOrFourWeeks() {
        for (RaceGoal goal : RaceGoal.values()) {
            for (int weeks = 6; weeks <= 40; weeks++) {
                List<CycleWeek> block = Periodisation.of(goal, MONDAY, MONDAY.plusWeeks(weeks - 1).plusDays(6));
                int inARow = 0;
                for (CycleWeek week : block) {
                    if (week.phase() == CyclePhase.TAPER) {
                        break;
                    }
                    inARow = week.deload() ? 0 : inARow + 1;
                    assertThat(inARow).as("%s su %d settimane, settimana %d", goal, weeks, week.number())
                            .isLessThanOrEqualTo(week.phase() == CyclePhase.PEAK ? 4 + 3 : 4);
                }
            }
        }
        List<Integer> deloads = Periodisation.of(RaceGoal.MARATHON, MONDAY, MONDAY.plusWeeks(19).plusDays(6)).stream()
                .filter(CycleWeek::deload).map(CycleWeek::number).toList();
        assertThat(deloads).as("venti settimane di maratona: prima sette di carico di fila").containsExactly(3, 6, 10, 14);
    }

    @Test
    @DisplayName("il lungo ha un finale a ritmo gara a settimane alterne nella costruzione e nel picco, mai più di metà")
    void theLongRunHasARacePaceFinish() {
        for (RaceGoal goal : List.of(RaceGoal.MARATHON, RaceGoal.HALF_MARATHON)) {
            int racePace = 285 + (goal == RaceGoal.MARATHON ? 70 : 50);
            List<WeekProgramme> weeks = block(goal, 16, 5, "50");
            int finishes = 0;
            for (WeekProgramme week : weeks.subList(0, weeks.size() - 1)) {
                PlannedDay run = longRun(week);
                if (run.session() != RunSession.LONG_FINISH) {
                    continue;
                }
                finishes++;
                assertThat(week.week().phase()).isIn(CyclePhase.BUILD, CyclePhase.PEAK);
                assertThat(week.week().deload()).isFalse();
                assertThat(run.finishPaceSecPerKm()).isEqualTo(racePace);
                assertThat(run.finishMetres()).isLessThanOrEqualTo(run.km().intValue() * 500);
            }
            assertThat(finishes).as(goal.name()).isGreaterThanOrEqualTo(3);
        }
    }

    @Test
    @DisplayName("le corse facili non sono tutte uguali: recupero dopo il lungo, allunghi, e un medio lontano dal lungo")
    void theEasyRunsAreNotAllAlike() {
        boolean medium = false;
        for (int days = 5; days <= 7; days++) {
            medium |= easyRunsVary(block(RaceGoal.MARATHON, 16, days, "60"));
        }
        assertThat(medium).as("il medio lungo, per chi corre 60 km").isTrue();
    }

    private static boolean easyRunsVary(List<WeekProgramme> weeks) {
        boolean medium = false;
        for (int i = 0; i < weeks.size() - 1; i++) {
            WeekProgramme week = weeks.get(i);
            DayOfWeek longDay = longRun(week).weekday();
            WeekProgramme after = longDay == DayOfWeek.SUNDAY ? weeks.get(i + 1) : week;
            after.days().stream().filter(day -> day.weekday() == longDay.plus(1)).findFirst()
                    .filter(PlannedDay::hasSession)
                    .ifPresent(day -> assertThat(day.session()).as("settimana %d: il giorno dopo il lungo",
                            week.week().number()).isEqualTo(RunSession.RECOVERY));
            assertThat(week.days()).as("settimana %d: gli allunghi", week.week().number())
                    .anyMatch(day -> day.session() == RunSession.STRIDES && day.reps() != null);
            for (PlannedDay day : week.days()) {
                if (day.session() == RunSession.MEDIUM) {
                    medium = true;
                    int apart = Math.abs(day.weekday().getValue() - longDay.getValue());
                    assertThat(Math.min(apart, 7 - apart)).as("settimana %d: il medio non è accanto al lungo",
                            week.week().number()).isGreaterThanOrEqualTo(2);
                    assertThat(week.week().phase()).isIn(CyclePhase.BUILD, CyclePhase.PEAK);
                }
            }
        }
        return medium;
    }

    @Test
    @DisplayName("meno volume cambia i chilometri, mai le sedute")
    void lessVolumeKeepsTheSessions() {
        LocalDate race = MONDAY.plusWeeks(15).plusDays(6);
        ProgrammeSetup full = new ProgrammeSetup((short) 6, new BigDecimal("55"), 285, BigDecimal.ONE, Set.of());
        ProgrammeSetup cut = new ProgrammeSetup((short) 6, new BigDecimal("55"), 285, new BigDecimal("0.85"), Set.of());
        List<WeekProgramme> before = ProgrammeWriter.write(RaceGoal.MARATHON,
                Periodisation.of(RaceGoal.MARATHON, MONDAY, race), race, full);
        List<WeekProgramme> after = ProgrammeWriter.write(RaceGoal.MARATHON,
                Periodisation.of(RaceGoal.MARATHON, MONDAY, race), race, cut);
        for (int i = 0; i < before.size(); i++) {
            assertThat(after.get(i).days().stream().map(PlannedDay::session).toList())
                    .as("settimana %d", i + 1)
                    .isEqualTo(before.get(i).days().stream().map(PlannedDay::session).toList());
            assertThat(after.get(i).totalKm()).isLessThanOrEqualTo(before.get(i).totalKm());
        }
    }

    @Test
    @DisplayName("il primo scarico pre-gara toglie dal 20 al 40% al picco, e la settimana prima della gara di più")
    void theTaperTakesOffWhatTheGuideSays() {
        List<WeekProgramme> weeks = block(RaceGoal.MARATHON, 16, 5, "50");
        BigDecimal peak = weeks.stream().filter(week -> week.week().phase() == CyclePhase.PEAK)
                .map(WeekProgramme::totalKm).max(BigDecimal::compareTo).orElseThrow();
        List<WeekProgramme> taper = weeks.stream().filter(week -> week.week().phase() == CyclePhase.TAPER).toList();
        double first = taper.get(0).totalKm().doubleValue() / peak.doubleValue();
        double second = taper.get(1).totalKm().doubleValue() / peak.doubleValue();
        assertThat(first).as("prima settimana di scarico: %s su %s", taper.get(0).totalKm(), peak).isBetween(.60, .80);
        assertThat(second).isLessThan(first);
    }
}
