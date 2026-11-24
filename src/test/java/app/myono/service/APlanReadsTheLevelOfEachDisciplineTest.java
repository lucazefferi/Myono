package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteDiscipline;
import app.myono.model.PlanPurpose;
import app.myono.model.SkillLevel;
import app.myono.model.SportType;
import app.myono.service.PlanWriter.Levels;
import app.myono.service.PlanWriter.Session;
import app.myono.service.PlanWriter.Workout;

/**
 * <b>I piani leggono il livello di ogni disciplina</b> (DA-FARE §60): dal 31/10 «Cosa alleni» chiede il passo sui 100 m del
 * nuoto, il tempo dell'Hyrox e il livello di CrossFit e OCR (V190), e fino al 24/11 il generatore usava solo il passo della
 * corsa. <i>«Se non si fa: un nuotatore che ha scritto 1:45 sui 100 m riceve gli stessi tempi di chi non ha scritto
 * niente»</i>.
 */
class APlanReadsTheLevelOfEachDisciplineTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 5);

    private static PlanWriter.Spec spec(SportType discipline, Levels levels) {
        return new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, discipline, null, MONDAY, MONDAY,
                MONDAY.plusWeeks(12).minusDays(1), null, 4, Set.of(), Set.of(), new BigDecimal("30"), 270, false)
                .withLevels(levels);
    }

    private static List<Session> sessions(PlanWriter.Spec spec) {
        return PlanWriter.write(spec).stream().flatMap(week -> week.sessions().stream()).toList();
    }

    private static Session first(List<Session> all, Workout workout) {
        return all.stream().filter(one -> one.workout() == workout).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("il nuoto ha i tempi dal passo sui 100 m dichiarato: 1:45 e 2:30 non leggono la stessa seduta")
    void theSwimmerReadsTheirOwnTimes() {
        List<Session> quick = sessions(spec(SportType.SWIMMING, new Levels(105, null, Map.of())));
        assertThat(first(quick, Workout.SWIM_PACE).args()).as("le 100 a ritmo, 5\" sotto il passo").endsWith("1:40");
        assertThat(first(quick, Workout.SWIM_EASY).args()).as("l'aerobico, 10\" sopra").endsWith("1:55");
        assertThat(first(quick, Workout.SWIM_SPEED).args()).as("la 50 veloce, metà di 15\" sotto il passo")
                .endsWith("45\"");

        List<Session> slow = sessions(spec(SportType.SWIMMING, new Levels(150, null, Map.of())));
        assertThat(first(slow, Workout.SWIM_PACE).args()).endsWith("2:25");
        assertThat(first(slow, Workout.SWIM_SPEED).args()).endsWith("1:07");

        List<Session> unsaid = sessions(spec(SportType.SWIMMING, Levels.NONE));
        assertThat(first(unsaid, Workout.SWIM_PACE).args()).as("chi non l'ha detto: il ripiego delle schede, 2:00")
                .endsWith("1:55");
    }

    @Test
    @DisplayName("la corsa sotto fatica dell'Hyrox va al passo di gara del tempo dichiarato; senza, dal chilometro secco")
    void theHyroxRunIsTheRacePace() {
        assertThat(PlanWriter.hyroxRunPace(5100, null)).as("1:25:00, metà corsa su 8 km").isEqualTo(319);
        assertThat(PlanWriter.hyroxRunPace(5100, 2400)).as("l'intero prima del mezzo").isEqualTo(319);
        assertThat(PlanWriter.hyroxRunPace(null, 2700)).as("45:00 di mezzo Hyrox, su 4 km").isEqualTo(338);
        assertThat(PlanWriter.hyroxRunPace(null, null)).isNull();

        assertThat(first(sessions(spec(SportType.HYROX, new Levels(null, 319, Map.of()))), Workout.HYB_COMPROMISED).args())
                .contains("5:19");
        assertThat(first(sessions(spec(SportType.HYROX, Levels.NONE)), Workout.HYB_COMPROMISED).args())
                .as("270 + 40, come prima").contains("5:10");
    }

    @Test
    @DisplayName("il circuito e il WOD di CrossFit e OCR durano secondo il livello: il principiante meno, l'avanzato di più")
    void theSkillSetsTheWork() {
        for (SportType sport : List.of(SportType.CROSSFIT, SportType.OCR)) {
            int beginner = (Integer) first(sessions(spec(sport, new Levels(null, null, Map.of(sport, SkillLevel.BEGINNER)))),
                    Workout.HYB_METCON).args().get(0);
            int unsaid = (Integer) first(sessions(spec(sport, Levels.NONE)), Workout.HYB_METCON).args().get(0);
            int advanced = (Integer) first(sessions(spec(sport, new Levels(null, null, Map.of(sport, SkillLevel.ADVANCED)))),
                    Workout.HYB_METCON).args().get(0);
            assertThat(beginner).as(sport + ": principiante").isLessThan(unsaid);
            assertThat(advanced).as(sport + ": avanzato").isGreaterThan(unsaid);
            assertThat(sessions(spec(sport, new Levels(null, null, Map.of(sport, SkillLevel.INTERMEDIATE)))))
                    .as(sport + ": intermedio come chi non l'ha detto").isEqualTo(sessions(spec(sport, Levels.NONE)));
        }
        int wodBeginner = first(sessions(spec(SportType.CROSSFIT,
                new Levels(null, null, Map.of(SportType.CROSSFIT, SkillLevel.BEGINNER)))), Workout.HYB_WOD).minutes();
        int wodAdvanced = first(sessions(spec(SportType.CROSSFIT,
                new Levels(null, null, Map.of(SportType.CROSSFIT, SkillLevel.ADVANCED)))), Workout.HYB_WOD).minutes();
        assertThat(wodBeginner).isLessThan(wodAdvanced);
    }

    @Test
    @DisplayName("il livello si legge da «Cosa alleni»: il nuoto di prima del 31/10 dal passo sul km, l'Hyrox dal tempo")
    void theLevelsComeFromTheDeclaredDisciplines() {
        Levels levels = PlanCalendar.levelsOf(List.of(
                new AthleteDiscipline(SportType.SWIMMING, null, 3,
                        new AthleteDiscipline.Level(null, 1050, null, null, null)),
                new AthleteDiscipline(SportType.HYROX, null, 3,
                        new AthleteDiscipline.Level(null, null, null, null, null, null, 5100, null, null)),
                new AthleteDiscipline(SportType.CROSSFIT, null, 3,
                        new AthleteDiscipline.Level(null, null, null, null, null, null, null, null, SkillLevel.ADVANCED))));
        assertThat(levels.swimHundred()).isEqualTo(105);
        assertThat(levels.hyroxRunPace()).isEqualTo(319);
        assertThat(levels.skills()).containsExactlyEntriesOf(Map.of(SportType.CROSSFIT, SkillLevel.ADVANCED));
        assertThat(PlanCalendar.levelsOf(List.of())).isEqualTo(Levels.NONE);
    }
}
