package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DisciplineMix;
import app.myono.dto.PlannedDay;
import app.myono.dto.ProgrammeSetup;
import app.myono.dto.WeekProgramme;
import app.myono.model.PlanPurpose;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;

/**
 * Le sedute dure non stanno vicine, nemmeno a cavallo di due settimane (05/11, Luca, con le ripetute di sabato 07/11 e
 * quelle di lunedì 09/11 della sua mezza: <i>«Non ha senso mettere ripetute così vicine tra loro, inoltre il primo
 * allenamento nei piani deve sempre essere un test»</i>). Ogni settimana sceglieva i suoi giorni da sola: nel blocco della
 * mezza il lungo della domenica e le ripetute del lunedì dopo, ogni settimana.
 */
class HardSessionsStayApartTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);
    private static final LocalDate RACE = LocalDate.of(2026, 12, 18);

    @Test
    @DisplayName("mezza e maratona, da 3 a 6 giorni: le ripetute ad almeno tre giorni dalla seduta dura di prima")
    void theBlockKeepsThemApart() {
        for (RaceGoal goal : List.of(RaceGoal.HALF_MARATHON, RaceGoal.MARATHON)) {
            for (int days = 3; days <= 6; days++) {
                List<WeekProgramme> weeks = ProgrammeWriter.write(goal, Periodisation.of(goal, MONDAY, RACE), RACE,
                        new ProgrammeSetup((short) days, new BigDecimal("30"), 330, BigDecimal.ONE, Set.of()));
                LocalDate lastHard = null;
                for (WeekProgramme week : weeks) {
                    for (PlannedDay day : week.days()) {
                        if (!ProgrammeWriter.hard(day.kind()) || day.kind() == app.myono.model.SessionKind.RACE) {
                            continue;
                        }
                        if (lastHard != null && day.kind() == app.myono.model.SessionKind.QUALITY) {
                            assertThat(ChronoUnit.DAYS.between(lastHard, day.day()))
                                    .as(goal + ", " + days + " giorni: le ripetute del " + day.day() + " dopo la dura del "
                                            + lastHard)
                                    .isGreaterThanOrEqualTo(ProgrammeWriter.HARD_DAYS_APART);
                        }
                        lastHard = day.day();
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("corsa e palestra, corsa sola: niente dure della stessa disciplina a un giorno, da una settimana all'altra")
    void theMixedWeeksKeepThemApart() {
        for (String mix : List.of("RUNNING:3,STRENGTH:2", "RUNNING:2,STRENGTH:2", "RUNNING:3", "RUNNING:4")) {
            PlanWriter.Spec spec = new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, MONDAY, MONDAY,
                    MONDAY.plusWeeks(8).minusDays(1), null, 5, EnumSet.noneOf(DayOfWeek.class), Set.of(),
                    new BigDecimal("30"), 330, false);
            List<PlanWriter.Session> all = new ArrayList<>();
            MixedWeeks.write(spec, DisciplineMix.read(mix)).forEach(week -> week.sessions()
                    .forEach(placed -> all.add(placed.session())));
            for (PlanWriter.Session one : all) {
                for (PlanWriter.Session other : all) {
                    long apart = ChronoUnit.DAYS.between(one.day(), other.day());
                    if (apart == 1 || apart == 2) {
                        boolean bothHard = one.workout().hard() && other.workout().hard() && one.sport() == other.sport()
                                && one.sport() == SportType.RUNNING;
                        assertThat(bothHard).as(mix + ": " + one.workout() + " il " + one.day() + " e " + other.workout()
                                + " il " + other.day()).isFalse();
                    }
                }
            }
        }
    }
}
