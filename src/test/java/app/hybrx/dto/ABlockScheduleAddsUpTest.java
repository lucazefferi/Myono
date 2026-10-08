package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.TrainingPlanBlock.Kind;

/**
 * <b>I conti di una scheda a blocchi li fa Java, e i numeri si leggono come si scrivono</b> (V149, DA-FARE §37 L1).
 *
 * <p>La scheda del mock B: 2 km facili, 6 × 1.000 m a 4:38/km con 90″ di recupero, 2 km lenti. Il totale e' «10 km»
 * sempre, e i minuti solo se ogni blocco ha un tempo o un passo: un totale fatto di quello che si sa sembrerebbe la seduta
 * intera.
 */
class ABlockScheduleAddsUpTest {

    private static PlanBlockView block(Kind kind, int repeats, Integer metres, Integer seconds, String target,
            Integer recovery) {
        return new PlanBlockView(UUID.randomUUID(), kind, repeats, metres, seconds, target, recovery, null);
    }

    @Test
    @DisplayName("10 km e i minuti quando ogni blocco ha un tempo o un passo; i minuti spariscono con un blocco che non si sa")
    void theTotalIsWhatIsKnown() {
        List<PlanBlockView> intervals = List.of(
                block(Kind.WARMUP, 1, null, 720, "Z2", null),
                block(Kind.WORK, 6, 1000, null, "4:38/km", 90),
                block(Kind.COOLDOWN, 1, 2000, null, "6:00 /km", null));

        BlockSummary sum = BlockSummary.of(intervals);
        assertThat(sum.blocks()).isEqualTo(3);
        assertThat(sum.km()).isEqualByComparingTo(new BigDecimal("8.0"));
        // 12' + 6 × 4'38" + 5 × 90" + 2 × 6' = 720 + 1668 + 450 + 720 = 3558 s
        assertThat(sum.seconds()).isEqualTo(3558);
        assertThat(sum.minutes()).isEqualTo(59);

        BlockSummary unknown = BlockSummary.of(List.of(intervals.get(0),
                block(Kind.WORK, 6, 1000, null, "forte", 90)));
        assertThat(unknown.km()).isEqualByComparingTo(new BigDecimal("6.0"));
        assertThat(unknown.minutes()).as("un blocco a distanza senza passo: i minuti non si dicono").isNull();
        assertThat(BlockSummary.of(List.of()).minutes()).isNull();
        assertThat(BlockSummary.of(List.of(block(Kind.WORK, 1, null, 600, null, null))).km())
                .as("nessuna distanza: i km non si dicono").isNull();
    }

    @Test
    @DisplayName("il passo in vasca e' per 100 metri")
    void aSwimPaceIsPerHundred() {
        assertThat(BlockSummary.of(List.of(block(Kind.WORK, 10, 100, null, "1:45/100m", 20))).seconds())
                .isEqualTo(10 * 105 + 9 * 20);
    }

    @Test
    @DisplayName("distanza, tempo e recupero si leggono come si scrivono, e quello che non si legge si rifiuta")
    void theFieldsReadAsWritten() {
        assertThat(BlockFields.metres("2", "km")).isEqualTo(2000);
        assertThat(BlockFields.metres("2,5", "km")).isEqualTo(2500);
        assertThat(BlockFields.metres("400", "m")).isEqualTo(400);
        assertThat(BlockFields.metres(" ", "km")).isNull();
        assertThat(BlockFields.duration("45")).isEqualTo(2700);
        assertThat(BlockFields.duration("45:30")).isEqualTo(2730);
        assertThat(BlockFields.duration("1:05:00")).isEqualTo(3900);
        assertThat(BlockFields.recovery("90")).isEqualTo(90);
        assertThat(BlockFields.recovery("1:30")).isEqualTo(90);
        assertThat(BlockFields.repeats("")).isEqualTo((short) 1);

        for (Runnable refused : List.<Runnable>of(
                () -> BlockFields.metres("2.5.1", "km"), () -> BlockFields.metres("0", "m"),
                () -> BlockFields.metres("101", "km"), () -> BlockFields.metres("400,5", "m"),
                () -> BlockFields.duration("45:75"), () -> BlockFields.duration("11:00:00"),
                () -> BlockFields.recovery("2:00:00"), () -> BlockFields.recovery("tanto"),
                () -> BlockFields.repeats("51"), () -> BlockFields.repeats("0"))) {
            assertThatThrownBy(refused::run).isInstanceOf(BlockFields.Unreadable.class);
        }
    }

    @Test
    @DisplayName("un blocco salvato si riscrive nei campi come si leggeva, e salvare senza toccare non cambia niente")
    void aSavedBlockGoesBackAsItReads() {
        PlanBlockView saved = block(Kind.WORK, 6, 2500, null, null, 90);
        assertThat(saved.distanceForInput()).isEqualTo("2,5");
        assertThat(BlockFields.metres(saved.distanceForInput(), saved.inKm() ? "km" : "m")).isEqualTo(2500);
        assertThat(saved.recoveryForInput()).isEqualTo("1:30");
        assertThat(BlockFields.recovery(saved.recoveryForInput())).isEqualTo(90);
        PlanBlockView timed = block(Kind.WORK, 1, null, 3900, null, null);
        assertThat(timed.durationForInput()).isEqualTo("1:05:00");
        assertThat(BlockFields.duration(timed.durationForInput())).isEqualTo(3900);
        assertThat(block(Kind.WORK, 1, 400, null, null, null).distanceForInput()).isEqualTo("400");
    }
}
