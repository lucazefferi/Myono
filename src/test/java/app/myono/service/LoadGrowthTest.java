package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SportType;

/**
 * <b>Il carico che cresce di un piano di schede</b> (DA-FARE §37 L3): i numeri approvati il 03/10, letti da
 * {@link PlanWriter}, contati dall'inizio del piano. Le prove dicono le regole, non soltanto i numeri: tre settimane
 * che salgono e una che scarica, mai oltre il tetto, il nuoto un po' piu' in alto, e un «(+1)» che si legge.
 */
class LoadGrowthTest {

    @Test
    @DisplayName("al più +10% al mese, diviso fra le settimane; la quarta scarica al 65%, poi si riparte dal picco")
    void threeUpOneDown() {
        double[] weeks = IntStream.rangeClosed(1, 12).mapToDouble(n -> LoadGrowth.factor(n))
                .toArray();
        assertThat(weeks).containsExactly(1.0, 1.05, 1.1, 0.72, 1.14, 1.17, 1.21, 0.79, 1.25, 1.29, 1.33, 0.86);
        assertThat(IntStream.rangeClosed(1, 12).filter(LoadGrowth::isDeload).toArray()).containsExactly(4, 8, 12);
    }

    @Test
    @DisplayName("mai oltre tre mesi di crescita, e ogni picco è al più il 10% sopra quello di un mese prima")
    void neverPastTheCap() {
        for (int n = 1; n <= 52; n++) {
            assertThat(LoadGrowth.factor(n)).isLessThanOrEqualTo(PlanWriter.IMPROVE_CAP);
        }
        for (int n = 7; n <= 52; n += LoadGrowth.BLOCK_WEEKS) {
            assertThat(LoadGrowth.factor(n)).as("settimana " + n).isLessThanOrEqualTo(LoadGrowth.factor(n - 4) * 1.1 + 0.005);
        }
        assertThat(LoadGrowth.factor(15)).isEqualTo(PlanWriter.IMPROVE_CAP);
    }

    @Test
    @DisplayName("una seduta cresce in chilometri o in minuti, arrotondati per unita', e dice di quanto: «17 km (+1)»")
    void aSessionGrows() {
        LoadGrowth.Grown longRun = LoadGrowth.grow(SportType.RUNNING, 16000, 95, 1.07);
        assertThat(longRun.km()).isEqualByComparingTo("17");
        assertThat(longRun.minutes()).isEqualTo(100);
        assertThat(longRun.delta()).isEqualTo("+1");

        LoadGrowth.Grown swim = LoadGrowth.grow(SportType.SWIMMING, 2400, null, 1.14);
        assertThat(swim.metres()).as("in vasca al centinaio di metri").isEqualTo(2700);
        assertThat(swim.delta()).isEqualTo("+0,3");

        LoadGrowth.Grown hyrox = LoadGrowth.grow(SportType.HYROX, null, 60, 0.74);
        assertThat(hyrox.minutes()).isEqualTo(45);
        assertThat(hyrox.delta()).as("uno scarico si dice anche lui").isEqualTo("−15′");

        assertThat(LoadGrowth.grow(SportType.STRENGTH, null, 60, 1.14).minutes())
                .as("la palestra ha la sua progressione per esercizio").isEqualTo(60);
        assertThat(LoadGrowth.grow(SportType.RUNNING, 10000, null, 1.0).delta()).isNull();
    }
}
