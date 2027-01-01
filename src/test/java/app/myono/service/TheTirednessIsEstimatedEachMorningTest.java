package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.RecoveryPace;
import app.myono.dto.WorkoutCost;

/** The second line of «Stanchezza generale» (01/01): the condition at eight in the morning, turned round on the 1–5 scale. */
class TheTirednessIsEstimatedEachMorningTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 7);
    private static final Instant LATER = MONDAY.plusDays(30).atStartOfDay(ROME).toInstant();

    private static WorkoutCost hardHour(LocalDate day, int hour) {
        return WorkoutCost.ofEffort(null, day.atTime(hour, 0).atZone(ROME).toInstant(), 3600, 7);
    }

    private static Map<LocalDate, Integer> of(LocalDate to, Instant now, List<WorkoutCost> spent, Map<LocalDate, Integer> nights,
            Map<LocalDate, Integer> walked) {
        return FatigueEstimate.of(MONDAY, to, ROME, now, spent, RecoveryPace.usual(), nights, walked);
    }

    @Test
    @DisplayName("la mattina dopo un'ora dura sale, e col riposo torna a 1; l'allenamento della sera non conta la mattina")
    void theMorningAfter() {
        var tired = of(MONDAY.plusDays(3), LATER, List.of(hardHour(MONDAY.minusDays(3), 12), hardHour(MONDAY, 20)), Map.of(), Map.of());

        assertThat(tired.get(MONDAY)).as("la sera non è ancora arrivata").isEqualTo(10);
        // 55 points less 12 hours at 1,875 are 32,5: 1 + 4 × 32,5 / 90.
        assertThat(tired.get(MONDAY.plusDays(1))).isEqualTo(24);
        assertThat(tired.get(MONDAY.plusDays(2))).isEqualTo(10);
    }

    @Test
    @DisplayName("una notte corta e tre giorni di tanti passi stancano anche senza allenamento")
    void theNightAndTheSteps() {
        Map<LocalDate, Integer> walked = new java.util.HashMap<>();
        for (int back = 1; back <= 28; back++) {
            walked.put(MONDAY.minusDays(back), back <= 3 ? 24_000 : 6_000);
        }

        assertThat(of(MONDAY, LATER, List.of(), Map.of(MONDAY, 480), Map.of())).containsEntry(MONDAY, 10);
        assertThat(of(MONDAY, LATER, List.of(), Map.of(MONDAY, 247), Map.of())).as("4h 07m").containsEntry(MONDAY, 17);
        assertThat(of(MONDAY, LATER, List.of(), Map.of(MONDAY, 247), walked)).containsEntry(MONDAY, 19);
    }

    @Test
    @DisplayName("senza niente da leggere non c'è una stima: due settimane vuote non sono due settimane di riposo")
    void nothingToReadIsNotRest() {
        var tired = of(MONDAY.plusDays(20), LATER, List.of(hardHour(MONDAY, 7)), Map.of(), Map.of());

        assertThat(tired).containsKey(MONDAY.plusDays(13)).doesNotContainKey(MONDAY.plusDays(15));
        assertThat(of(MONDAY, LATER, List.of(), Map.of(), Map.of())).isEmpty();
    }

    @Test
    @DisplayName("non supera 5, e prima delle otto oggi si legge adesso")
    void theCeilingAndToday() {
        var week = java.util.stream.IntStream.range(-3, 1).mapToObj(d -> WorkoutCost.ofEffort(null,
                MONDAY.plusDays(d).atTime(6, 0).atZone(ROME).toInstant(), 7200, 10)).toList();

        assertThat(of(MONDAY, LATER, week, Map.of(MONDAY, 200), Map.of())).containsEntry(MONDAY, 50);
        Instant five = MONDAY.atTime(5, 30).atZone(ROME).toInstant();
        assertThat(of(MONDAY, five, week, Map.of(), Map.of()).get(MONDAY)).as("l'allenamento delle sei non c'è ancora")
                .isLessThan(50);
    }
}
