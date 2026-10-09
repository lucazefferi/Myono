package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.BlockTrendView;
import app.hybrx.dto.WorkoutBlockLogView;
import app.hybrx.dto.WorkoutBlockRepView;
import app.hybrx.model.SportType;
import app.hybrx.model.SupportedLanguage;
import app.hybrx.model.TrainingPlanBlock.Kind;

/**
 * «Trend tempi» e «Chiedi al coach» sotto un blocco (09/10, Luca: <i>«Tutti e due subito»</i>).
 *
 * <p>Il trend: per un tempo meno e' meglio, quindi la scala si rovescia - la seduta piu' veloce sta piu' in alto - e la
 * differenza si legge con il segno giusto. Il coach: il contesto lo scrive Java - ripetuta per ripetuta, il passo gia'
 * calcolato, le ripetute non fatte, la volta prima con la differenza - e le regole della palestra restano parola per
 * parola quelle di prima.
 */
class ABlockHasItsTrendAndItsCoachTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Test
    @DisplayName("il trend dei tempi: la seduta piu' veloce sta piu' in alto, e -0:09 e' un miglioramento")
    void fasterIsHigher() {
        BlockTrendView trend = BlockTrendView.of(BlockTrendView.Metric.TIME, List.of(
                new BlockTrendView.Row(Instant.parse("2026-10-08T17:00:00Z"), 269, 266, 6),
                new BlockTrendView.Row(Instant.parse("2026-10-01T17:00:00Z"), 278, 272, 6)), ROME, 12);

        assertThat(trend.hasTrend()).isTrue();
        assertThat(trend.first().value()).as("dalla prima").isEqualTo(278);
        assertThat(trend.latest().value()).isEqualTo(269);
        assertThat(trend.isBetter()).isTrue();
        assertThat(trend.isWorse()).isFalse();
        assertThat(trend.deltaLabel(Locale.ITALIAN)).isEqualTo("−0:09");
        assertThat(trend.lastDot().y()).as("4:29 sta sopra 4:38").isLessThan(trend.dots().get(0).y());
        assertThat(trend.label(1600, Locale.ITALIAN)).as("un tempo si scrive con i due punti").isEqualTo("26:40");

        BlockTrendView far = BlockTrendView.of(BlockTrendView.Metric.DISTANCE, List.of(
                new BlockTrendView.Row(Instant.parse("2026-10-08T17:00:00Z"), 1700, 1700, 1),
                new BlockTrendView.Row(Instant.parse("2026-10-01T17:00:00Z"), 1600, 1600, 1)), ROME, 12);
        assertThat(far.isBetter()).as("piu' lontano e' meglio").isTrue();
        assertThat(far.label(1600, Locale.ITALIAN)).isEqualTo("1,6 km");
        assertThat(far.label(400, Locale.ITALIAN)).isEqualTo("400 m");
        assertThat(far.lastDot().y()).as("piu' lontano sta piu' in alto").isLessThan(far.dots().get(0).y());

        assertThat(BlockTrendView.none(BlockTrendView.Metric.TIME).hasTrend()).isFalse();
    }

    private static WorkoutBlockLogView repeats() {
        return new WorkoutBlockLogView(UUID.randomUUID(), 2, Kind.WORK, 1000, null, "4:30/km", 90, null,
                "polpaccio un po' duro", false, SportType.RUNNING, List.of(
                        new WorkoutBlockRepView(UUID.randomUUID(), 1, 267, null, 90, true, false),
                        new WorkoutBlockRepView(UUID.randomUUID(), 2, 271, null, 105, true, false),
                        new WorkoutBlockRepView(UUID.randomUUID(), 3, null, null, null, false, false)));
    }

    @Test
    @DisplayName("il contesto del blocco: le ripetute con il passo, quelle non fatte, la volta prima con la differenza")
    void theContextIsWrittenByJava() {
        String context = new GymCoachPrompt().blockContext(repeats(), 278, Instant.parse("2026-10-01T17:00:00Z"),
                ROME);

        assertThat(context).contains("BLOCK 2: work").contains("Planned: 3 x 1000 m, target 4:30/km")
                .contains("recovery between repeats 1:30")
                .contains("- Repeat 1: time 4:27, pace 4:27 per 1000 m, recovery after 1:30")
                .contains("- Repeat 3: NOT DONE").contains("Repeats done: 2 of 3")
                .contains("LAST TIME on this block (01/10): average 4:38 per repeat; today's average 4:29 (-0:09, faster)")
                .contains("Athlete's note: polpaccio un po' duro");

        assertThat(new GymCoachPrompt().blockContext(repeats(), null, null, ROME))
                .contains("FIRST TIME on this block in this schedule");
    }

    @Test
    @DisplayName("le regole: per un blocco lo sport e la ripetuta, per la palestra il testo di sempre")
    void theRulesNameTheSport() {
        GymCoachPrompt prompt = new GymCoachPrompt();
        String gym = prompt.systemPrompt(SupportedLanguage.ITALIAN);
        assertThat(gym).contains("commenting on one gym workout. Reply in Italian.")
                .contains("5. A set that says \"NOT DONE\" was not performed.")
                .contains("unless every set is done, never describe unperformed sets as");

        String run = prompt.systemPrompt(SupportedLanguage.ENGLISH, GymCoachPrompt.workoutOf(SportType.TRAIL),
                "repeat", "repeats");
        assertThat(run).contains("commenting on one trail running workout. Reply in English.")
                .contains("5. A repeat that says \"NOT DONE\"").doesNotContain(" set ");
    }
}
