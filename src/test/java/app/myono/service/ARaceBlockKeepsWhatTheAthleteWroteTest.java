package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlanWishes;
import app.myono.dto.PlannedDay;
import app.myono.dto.ProgrammeSetup;
import app.myono.dto.WeekProgramme;
import app.myono.model.RaceGoal;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

/**
 * Il riquadro di «Nuovo piano» vale anche per maratona, mezza e Hyrox (05/11, Luca: «Il nuovo piano deve tenere conto dei
 * giorni no per qualsiasi disciplina»). Fino ad allora un blocco verso una gara prendeva dalle parole solo i giorni «no»: la
 * palestra chiesta il lunedì, la corsa il sabato e il mercoledì senza sedute dure si salvavano e non le leggeva nessuno. La mezza
 * da quattro sedute scrive lento il lunedì, ripetute il mercoledì, palestra il venerdì e lungo la domenica.
 */
class ARaceBlockKeepsWhatTheAthleteWroteTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 9);

    private static List<WeekProgramme> half(PlanWishes wishes) {
        RaceGoal goal = RaceGoal.HALF_MARATHON;
        LocalDate race = MONDAY.plusWeeks(10).plusDays(6);
        return ProgrammeWriter.write(goal, Periodisation.of(goal, MONDAY, race), race,
                new ProgrammeSetup((short) 4, new BigDecimal("30"), 330, BigDecimal.ONE, Set.of()), wishes);
    }

    private static PlannedDay on(WeekProgramme week, DayOfWeek day) {
        return week.days().stream().filter(one -> one.day().getDayOfWeek() == day).findFirst().orElseThrow();
    }

    private static boolean raceWeek(WeekProgramme week) {
        return week.days().stream().anyMatch(day -> day.kind() == SessionKind.RACE);
    }

    @Test
    @DisplayName("la palestra il lunedì, la corsa il sabato e il mercoledì senza sedute dure, in ogni settimana prima della gara")
    void theWishesHold() {
        List<WeekProgramme> plain = half(PlanWishes.NONE);
        assertThat(ProgrammeWriter.hard(on(plain.get(1), DayOfWeek.WEDNESDAY).kind())).as("senza le parole").isTrue();

        List<WeekProgramme> weeks = half(new PlanWishes(Set.of(),
                Map.of(DayOfWeek.MONDAY, SportType.STRENGTH, DayOfWeek.SATURDAY, SportType.RUNNING),
                EnumSet.of(DayOfWeek.WEDNESDAY)));

        for (WeekProgramme week : weeks) {
            if (raceWeek(week)) {
                continue;
            }
            String which = ", settimana del " + week.week().monday();
            assertThat(ProgrammeWriter.hard(on(week, DayOfWeek.WEDNESDAY).kind())).as("niente di duro il mercoledì" + which)
                    .isFalse();
            assertThat(on(week, DayOfWeek.MONDAY).kind()).as("la palestra il lunedì" + which).isEqualTo(SessionKind.STRENGTH);
            assertThat(ProgrammeWriter.isOf(on(week, DayOfWeek.SATURDAY).kind(), SportType.RUNNING))
                    .as("una corsa il sabato" + which).isTrue();
            assertThat(week.days().stream().map(PlannedDay::kind).sorted().toList())
                    .as("le stesse sedute, solo su altri giorni" + which)
                    .isEqualTo(plain.get(weeks.indexOf(week)).days().stream().map(PlannedDay::kind).sorted().toList());
        }
    }

    @Test
    @DisplayName("un giorno in cui non può non riceve la disciplina chiesta")
    void notOnAClosedDay() {
        RaceGoal goal = RaceGoal.HALF_MARATHON;
        LocalDate race = MONDAY.plusWeeks(10).plusDays(6);
        List<WeekProgramme> weeks = ProgrammeWriter.write(goal, Periodisation.of(goal, MONDAY, race), race,
                new ProgrammeSetup((short) 4, new BigDecimal("30"), 330, BigDecimal.ONE, Set.of(DayOfWeek.SATURDAY)),
                new PlanWishes(Set.of(), Map.of(DayOfWeek.SATURDAY, SportType.RUNNING), Set.of()));
        assertThat(weeks).allSatisfy(week -> assertThat(on(week, DayOfWeek.SATURDAY).isRest()).isTrue());
    }
}
