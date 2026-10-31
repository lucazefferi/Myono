package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DisciplineMix;
import app.hybrx.model.PlanPurpose;
import app.hybrx.model.SportType;

/**
 * Un piano di più discipline si incastra con le regole (31/10, Luca: *«il piano deve incastrare tutti con logica, mai
 * ripetute dopo squat pesanti, mai nuoto intenso dopo upper body pesante ecc»*): ogni disciplina con le sue volte, una
 * seduta al giorno, mai nei giorni «no», e le regole di carico fra un giorno e il dopo, su ogni settimana.
 */
class AMixedPlanFitsTogetherTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private static PlanWriter.Spec spec(Set<DayOfWeek> off) {
        return new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, MONDAY, MONDAY,
                MONDAY.plusWeeks(8).minusDays(1), null, 5, off, Set.of(), new BigDecimal("25"), 330, false);
    }

    private static final DisciplineMix MIX = DisciplineMix.read("RUNNING:2,STRENGTH:2,SWIMMING:1");

    @Test
    @DisplayName("corsa 2, palestra 2, nuoto 1 senza il fine settimana: le volte di ognuna, una al giorno, mai sabato e domenica")
    void everyDisciplineGetsItsTimes() {
        List<MixedWeeks.Week> weeks = MixedWeeks.write(spec(EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)), MIX);

        assertThat(weeks).hasSize(8);
        for (MixedWeeks.Week week : weeks) {
            List<PlanWriter.Session> sessions = week.sessions().stream().map(MixedWeeks.Placed::session).toList();
            Map<SportType, Long> bySport = sessions.stream()
                    .collect(Collectors.groupingBy(PlanWriter.Session::sport, Collectors.counting()));
            assertThat(bySport).as("settimana " + week.number())
                    .containsEntry(SportType.RUNNING, 2L).containsEntry(SportType.STRENGTH, 2L)
                    .containsEntry(SportType.SWIMMING, 1L);
            assertThat(sessions).extracting(PlanWriter.Session::day).doesNotHaveDuplicates()
                    .noneMatch(day -> day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY);
        }
    }

    @Test
    @DisplayName("mai ripetute o lungo il giorno dopo gambe pesanti, mai nuoto intenso dopo la palestra pesante sopra")
    void theLoadRulesHold() {
        for (Set<DayOfWeek> off : List.of(EnumSet.noneOf(DayOfWeek.class), EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))) {
            for (MixedWeeks.Week week : MixedWeeks.write(spec(off), MIX)) {
                List<PlanWriter.Session> sessions = week.sessions().stream().map(MixedWeeks.Placed::session).toList();
                for (PlanWriter.Session before : sessions) {
                    for (PlanWriter.Session after : sessions) {
                        if (!after.day().equals(before.day().plusDays(1))) {
                            continue;
                        }
                        assertThat(MixedWeeks.HEAVY_LEGS.contains(before.workout())
                                && MixedWeeks.WANTS_FRESH_LEGS.contains(after.workout()))
                                .as(off + " settimana " + week.number() + ": " + before.workout() + " poi " + after.workout())
                                .isFalse();
                        assertThat(MixedWeeks.HEAVY_UPPER.contains(before.workout())
                                && MixedWeeks.INTENSE_SWIM.contains(after.workout()))
                                .as(off + " settimana " + week.number() + ": " + before.workout() + " poi " + after.workout())
                                .isFalse();
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("con tutti i giorni liberi e quattro sedute, un riposo fra due sedute dove ci sta")
    void restDaysBetweenWhenThereIsRoom() {
        DisciplineMix four = DisciplineMix.read("RUNNING:2,STRENGTH:2");
        for (MixedWeeks.Week week : MixedWeeks.write(spec(Set.of()), four)) {
            assertThat(week.sessions()).extracting(placed -> placed.session().day().getDayOfWeek())
                    .as("settimana " + week.number())
                    .containsExactly(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY);
        }
    }

    @Test
    @DisplayName("ogni seduta dice perché sta lì quando c'è un perché, con una chiave delle due lingue")
    void theWhyIsAKey() {
        List<String> whys = MixedWeeks.write(spec(Set.of()), MIX).stream()
                .flatMap(week -> week.sessions().stream()).map(MixedWeeks.Placed::why)
                .filter(java.util.Objects::nonNull).distinct().toList();
        assertThat(whys).isNotEmpty().allMatch(key -> key.startsWith("mixedPlan.why."));
        var bundle = AStaleYesNeverReachesTheModelTest.bundle();
        for (String key : whys) {
            assertThat(bundle.getMessage(key, null, java.util.Locale.ITALIAN)).as(key).isNotBlank();
        }
    }
}
