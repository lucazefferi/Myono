package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.BlockTrendView;

/**
 * «Trend tempi» sotto un blocco (09/10, Luca: <i>«Tutti e due subito»</i>; l'altro dei due, «Chiedi al coach», non c'e'
 * piu' dal 02/11).
 *
 * <p>Per un tempo meno e' meglio, quindi la scala si rovescia - la seduta piu' veloce sta piu' in alto - e la differenza
 * si legge con il segno giusto.
 */
class ABlockHasItsTrendTest {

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
}
