package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.HistoryRow;
import app.hybrx.model.DailyCheckIn;
import app.hybrx.model.SorenessArea;

/**
 * «Quando corre due giorni di fila riporta dolore al ginocchio»: il fatto si dice solo quando i giorni lo
 * reggono, e tace negli altri due casi che somigliano.
 *
 * <p>Tabelle di giorni, come {@code LoadProgressionTest}: tre coppie di corse consecutive seguite dal
 * dolore sono il fatto; tre coppie con il dolore anche nei giorni senza corse non lo sono (fa male
 * comunque); due coppie non lo sono (una coincidenza). Le soglie sono quelle di
 * {@link TrainingAfterEffects}, default del 03/10 da confermare con Davide.
 */
class TrainingAfterEffectsTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate START = LocalDate.of(2026, 8, 3);
    private static final UUID ATHLETE = UUID.randomUUID();

    @Test
    @DisplayName("tre coppie di corse consecutive seguite dal ginocchio dolente, e il ginocchio sano altrove: il fatto")
    void threePairsFollowedBySorenessIsAFact() {
        List<HistoryRow> runs = new ArrayList<>();
        List<DailyCheckIn> days = new ArrayList<>();
        // Tre settimane: martedì e mercoledì di corsa, giovedì il ginocchio; gli altri check-up puliti.
        for (int week = 0; week < 3; week++) {
            LocalDate monday = START.plusWeeks(week);
            runs.add(run(monday.plusDays(1)));
            runs.add(run(monday.plusDays(2)));
            for (int d = 0; d < 7; d++) {
                days.add(checkIn(monday.plusDays(d), d == 3 ? SorenessArea.LEGS : null));
            }
        }

        assertThat(TrainingAfterEffects.of(runs, days, ROME))
                .extracting(HabitFact::key)
                .containsExactly("after.run.consecutive.sore.legs");
    }

    @Test
    @DisplayName("il ginocchio dolente anche nei giorni senza corse di fila: fa male comunque, niente fatto")
    void sorenessEverywhereIsNotAnAfterEffect() {
        List<HistoryRow> runs = new ArrayList<>();
        List<DailyCheckIn> days = new ArrayList<>();
        for (int week = 0; week < 3; week++) {
            LocalDate monday = START.plusWeeks(week);
            runs.add(run(monday.plusDays(1)));
            runs.add(run(monday.plusDays(2)));
            for (int d = 0; d < 7; d++) {
                // Dolente quattro giorni su sette: anche lontano dalle corse.
                days.add(checkIn(monday.plusDays(d), d % 2 == 1 || d == 0 ? SorenessArea.LEGS : null));
            }
        }

        assertThat(TrainingAfterEffects.of(runs, days, ROME)).isEmpty();
    }

    @Test
    @DisplayName("due coppie sole sono una coincidenza, non un'abitudine")
    void twoPairsAreTooFew() {
        List<HistoryRow> runs = new ArrayList<>();
        List<DailyCheckIn> days = new ArrayList<>();
        for (int week = 0; week < 2; week++) {
            LocalDate monday = START.plusWeeks(week);
            runs.add(run(monday.plusDays(1)));
            runs.add(run(monday.plusDays(2)));
            for (int d = 0; d < 7; d++) {
                days.add(checkIn(monday.plusDays(d), d == 3 ? SorenessArea.LEGS : null));
            }
        }

        assertThat(TrainingAfterEffects.of(runs, days, ROME)).isEmpty();
    }

    @Test
    @DisplayName("corse in giorni separati non sono lo schema, per quanto dolga il giorno dopo")
    void runsApartAreNotThePattern() {
        List<HistoryRow> runs = new ArrayList<>();
        List<DailyCheckIn> days = new ArrayList<>();
        for (int week = 0; week < 4; week++) {
            LocalDate monday = START.plusWeeks(week);
            runs.add(run(monday.plusDays(1)));
            runs.add(run(monday.plusDays(3)));
            for (int d = 0; d < 7; d++) {
                days.add(checkIn(monday.plusDays(d), d == 2 || d == 4 ? SorenessArea.CALVES : null));
            }
        }

        assertThat(TrainingAfterEffects.of(runs, days, ROME)).isEmpty();
    }

    @Test
    @DisplayName("senza check-up fuori dall'ombra delle corse non si puo' dire niente, e non si dice")
    void withoutDaysToCompareItStaysQuiet() {
        List<HistoryRow> runs = new ArrayList<>();
        List<DailyCheckIn> days = new ArrayList<>();
        for (int week = 0; week < 3; week++) {
            LocalDate monday = START.plusWeeks(week);
            runs.add(run(monday.plusDays(1)));
            runs.add(run(monday.plusDays(2)));
            // Si compila il check-up solo il giorno dopo le corse.
            days.add(checkIn(monday.plusDays(3), SorenessArea.LEGS));
        }

        assertThat(TrainingAfterEffects.of(runs, days, ROME)).isEmpty();
    }

    private static HistoryRow run(LocalDate day) {
        return new HistoryRow(HistoryRow.Kind.ACTIVITY, UUID.randomUUID(),
                day.atTime(18, 30).atZone(ROME).toInstant(), "Corsa", "RUNNING", 8.0, 45, 330.0,
                null, null, false, null);
    }

    private static DailyCheckIn checkIn(LocalDate day, SorenessArea sore) {
        return new DailyCheckIn(ATHLETE, day, 4, 2, sore == null ? 1 : 3, 2, 4,
                sore == null ? 0 : SorenessArea.maskOf(Set.of(sore)));
    }
}
