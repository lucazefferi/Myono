package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock;
import app.myono.model.TrainingPlanBlock.Kind;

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
        return UniformBlocks.view(UUID.randomUUID(), kind, repeats, metres, seconds, target, recovery, null);
    }

    @Test
    @DisplayName("10 km e i minuti quando ogni blocco ha un tempo o un passo; i minuti spariscono con un blocco che non si sa")
    void theTotalIsWhatIsKnown() {
        List<PlanBlockView> intervals = List.of(
                block(Kind.WARMUP, 1, null, 720, "Z2", null),
                block(Kind.WORK, 6, 1000, null, "4:38/km", 90),
                block(Kind.COOLDOWN, 1, 2000, null, "6:00 /km", null));

        BlockSummary sum = BlockSummary.of(intervals, SportType.RUNNING);
        assertThat(sum.blocks()).isEqualTo(3);
        assertThat(sum.km()).isEqualByComparingTo(new BigDecimal("8.0"));
        // 12' + 6 × 4'38" + 5 × 90" + 2 × 6' = 720 + 1668 + 450 + 720 = 3558 s
        assertThat(sum.seconds()).isEqualTo(3558);
        assertThat(sum.minutes()).isEqualTo(59);

        BlockSummary unknown = BlockSummary.of(List.of(intervals.get(0),
                block(Kind.WORK, 6, 1000, null, "forte", 90)), SportType.RUNNING);
        assertThat(unknown.km()).isEqualByComparingTo(new BigDecimal("6.0"));
        assertThat(unknown.minutes()).as("un blocco a distanza senza passo: i minuti non si dicono").isNull();
        assertThat(BlockSummary.of(List.of(), SportType.RUNNING).minutes()).isNull();
        assertThat(BlockSummary.of(List.of(block(Kind.WORK, 1, null, 600, null, null)), SportType.RUNNING).km())
                .as("nessuna distanza: i km non si dicono").isNull();
    }

    /**
     * I chilometri di una scheda contano anche i metri delle stazioni (Luca, 25/11: <i>«I chilometri in una scheda, sì,
     * devono contare i metri delle stazioni»</i>): la slitta e il vogatore sono metri fatti. Un movimento che si conta - i
     * wall ball - non ha metri, e non aggiunge niente.
     */
    @Test
    @DisplayName("i chilometri contano i metri delle stazioni: la corsa, la slitta e il vogatore; i wall ball no")
    void theStationsMetresCount() {
        List<PlanBlockView> hyrox = List.of(
                block(Kind.WORK, 1, 1000, null, "5:00/km", null),
                UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 1, 50, null, "152 kg", null,
                        app.myono.model.HyroxStation.SLED_PUSH),
                UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 1, 1000, null, "ritmo gara", null,
                        app.myono.model.HyroxStation.ROWING),
                UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 1, null, null, "25 × 6 kg", null,
                        app.myono.model.HyroxStation.WALL_BALLS));
        assertThat(BlockSummary.of(hyrox, SportType.HYROX).metres()).isEqualTo(2050);
        assertThat(BlockSummary.of(hyrox, SportType.HYROX).km()).isEqualByComparingTo(new BigDecimal("2.1"));
    }

    @Test
    @DisplayName("il passo in vasca e' per 100 metri")
    void aSwimPaceIsPerHundred() {
        assertThat(BlockSummary.of(List.of(block(Kind.WORK, 10, 100, null, "1:45/100m", 20)), SportType.SWIMMING)
                .seconds()).isEqualTo(10 * 105 + 9 * 20);
        assertThat(BlockSummary.of(List.of(block(Kind.WORK, 10, 100, null, "1:45", 20)), SportType.SWIMMING)
                .seconds()).as("«1:45» da solo, nella colonna «Passo»: in vasca e' per cento metri")
                .isEqualTo(10 * 105 + 9 * 20);
    }

    @Test
    @DisplayName("le serie diverse di un blocco si contano una per una, con il loro passo e il loro recupero (V157)")
    void eachSetCountsItsOwn() {
        PlanBlockView mixed = new PlanBlockView(UUID.randomUUID(), Kind.WORK, TrainingPlanBlock.Measure.DISTANCE, null,
                List.of(new PlanBlockView.SetView(1000, null, "4:30", 90),
                        new PlanBlockView.SetView(1000, null, "4:25/km", 120),
                        new PlanBlockView.SetView(2000, null, "4:40", null)));
        BlockSummary sum = BlockSummary.of(List.of(mixed), SportType.RUNNING);
        assertThat(sum.metres()).isEqualTo(4000);
        // 4:30 + 1:30 + 4:25 + 2:00 + 2 × 4:40 = 270 + 90 + 265 + 120 + 560
        assertThat(sum.seconds()).isEqualTo(1305);
        assertThat(mixed.uniform()).isFalse();
        assertThat(mixed.measure()).as("il totale; «Riordina» ci mette davanti quante serie").isEqualTo("4 km");
        assertThat(mixed.titleKey(SportType.RUNNING)).isEqualTo("plan.blocks.kind.repeats");
        assertThat(block(Kind.WORK, 6, 1000, null, "4:30/km", 90).measure()).isEqualTo("6 × 1000 m");
    }

    /**
     * Un recupero a distanza (V179): i suoi metri sono strada fatta e si contano, ma quanto dura una camminata da 200 metri
     * la scheda non lo dice, quindi i minuti no - come una serie a distanza senza passo.
     */
    @Test
    @DisplayName("un recupero a distanza conta nei chilometri, e i minuti non si dicono; i suoi metri si leggono interi")
    void aRecoveryByDistanceCountsItsMetres() {
        PlanBlockView repeats = new PlanBlockView(UUID.randomUUID(), Kind.WORK, TrainingPlanBlock.Measure.DISTANCE, null,
                List.of(new PlanBlockView.SetView(400, null, "4:00", null, 200, TrainingPlanBlock.Recovery.JOGGING),
                        new PlanBlockView.SetView(400, null, "4:00", null, null, null)),
                TrainingPlanBlock.Measure.DISTANCE);
        BlockSummary sum = BlockSummary.of(List.of(repeats), SportType.RUNNING);
        assertThat(sum.metres()).isEqualTo(1000);
        assertThat(sum.seconds()).isNull();
        assertThat(BlockFields.recoveryMetres("200")).isEqualTo(200);
        assertThat(BlockFields.recoveryMetres("200 m")).isEqualTo(200);
        assertThat(BlockFields.recoveryMetres(" ")).isNull();
        for (String wrong : new String[] {"1:30", "0", "5001", "2,5", "-200"}) {
            assertThatThrownBy(() -> BlockFields.recoveryMetres(wrong)).as(wrong)
                    .isInstanceOf(BlockFields.Unreadable.class);
        }
    }

    @Test
    @DisplayName("distanza, tempo e recupero si leggono come si scrivono, e quello che non si legge si rifiuta")
    void theFieldsReadAsWritten() {
        assertThat(BlockFields.metres("2", "km")).as("la distanza fatta nel tracker").isEqualTo(2000);
        assertThat(BlockFields.metres("2,5", "km")).isEqualTo(2500);
        assertThat(BlockFields.metres("400", "m")).isEqualTo(400);
        assertThat(BlockFields.metres(" ", "m")).isNull();
        assertThat(BlockFields.duration("45")).isEqualTo(2700);
        assertThat(BlockFields.duration("45:30")).isEqualTo(2730);
        assertThat(BlockFields.duration("1:05:00")).isEqualTo(3900);
        assertThat(BlockFields.recovery("90")).isEqualTo(90);
        assertThat(BlockFields.recovery("1:30")).isEqualTo(90);
        // Come lo scrive chi si allena (19/10): gli apici dritti, quelli del telefono, la «s».
        assertThat(BlockFields.recovery("90s")).isEqualTo(90);
        assertThat(BlockFields.recovery("90\"")).isEqualTo(90);
        assertThat(BlockFields.recovery("90 sec")).isEqualTo(90);
        assertThat(BlockFields.recovery("2'")).isEqualTo(120);
        assertThat(BlockFields.recovery("1'30")).isEqualTo(90);
        assertThat(BlockFields.recovery("1’30”")).isEqualTo(90);
        assertThat(BlockFields.recovery("1′ 30″")).isEqualTo(90);

        for (Runnable refused : List.<Runnable>of(
                () -> BlockFields.metres("2.5.1", "km"), () -> BlockFields.metres("0", "m"),
                () -> BlockFields.metres("101", "km"), () -> BlockFields.metres("400,5", "m"),
                () -> BlockFields.metres("2,5", "m"),
                () -> BlockFields.duration("45:75"), () -> BlockFields.duration("11:00:00"),
                () -> BlockFields.recovery("2:00:00"), () -> BlockFields.recovery("tanto"),
                () -> BlockFields.recovery("1'75"), () -> BlockFields.recovery("90'"))) {
            assertThatThrownBy(refused::run).isInstanceOf(BlockFields.Unreadable.class);
        }
    }

    @Test
    @DisplayName("una serie salvata si riscrive nei campi come si leggeva, e salvare senza toccare non cambia niente")
    void aSavedSetGoesBackAsItReads() {
        PlanBlockView.SetView saved = block(Kind.WORK, 6, 2500, null, null, 90).sets().get(0);
        assertThat(saved.amountForInput()).isEqualTo("2500");
        assertThat(BlockFields.metres(saved.amountForInput(), "m")).isEqualTo(2500);
        assertThat(saved.recoveryForInput()).isEqualTo("1:30");
        assertThat(BlockFields.recovery(saved.recoveryForInput())).isEqualTo(90);
        PlanBlockView.SetView timed = block(Kind.WORK, 1, null, 3900, null, null).sets().get(0);
        assertThat(timed.amountForInput()).isEqualTo("1:05:00");
        assertThat(BlockFields.duration(timed.amountForInput())).isEqualTo(3900);
    }
}
