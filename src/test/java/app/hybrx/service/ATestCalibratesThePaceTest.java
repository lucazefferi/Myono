package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Il test conferma, alza o abbassa il passo, del 2% al più</b> (Luca, 03/11: *«dopo i risultati dei test si confermano o
 * migliorano o abbassano»*, e il 2% *«solamente [...] sul passo»*; `docs/lavoro/SCHEDE-A-BLOCCHI.md` §3.1). Entro il 2% dal
 * passo di riferimento conferma, e non propone niente; meglio propone di alzare; peggio di oltre il 3% propone di rifare il
 * test, e abbassa solo se un test nei dieci giorni prima era venuto peggio anche lui.
 */
class ATestCalibratesThePaceTest {

    @Test
    @DisplayName("corsa: dal tempo dei 5 km il chilometro secco equivalente (Riegel), 23:41 → circa 4:18")
    void theFlatKilometreFromTheTest() {
        assertThat(TestCalibration.flatKilometre(23 * 60 + 41, 5000)).isBetween(256, 260);
        assertThat(TestCalibration.flatKilometre(4 * 60 + 30, 1000)).as("un test sul chilometro è lui").isEqualTo(270);
    }

    @Test
    @DisplayName("nuoto: la velocità critica dai due tempi, (T400 − T200) / 2 sui 100 m")
    void theCriticalSwimSpeed() {
        assertThat(TestCalibration.criticalSpeed(7 * 60, 3 * 60 + 20)).isEqualTo(110);
    }

    @Test
    @DisplayName("meglio: alza, del 2% al più; entro il 2%: niente; peggio: rifai il test, poi abbassa del 2% al più")
    void confirmRaiseLower() {
        assertThat(TestCalibration.judge(270, 258, false)).hasValue(
                new TestCalibration.Judged(TestCalibration.Verdict.UP, 265));
        assertThat(TestCalibration.judge(270, 267, false)).as("entro il 2%").isEmpty();
        assertThat(TestCalibration.judge(270, 277, false)).as("tra il 2 e il 3% peggio: conferma").isEmpty();
        assertThat(TestCalibration.judge(270, 283, false)).hasValue(
                new TestCalibration.Judged(TestCalibration.Verdict.RETEST, 270));
        assertThat(TestCalibration.judge(270, 283, true)).hasValue(
                new TestCalibration.Judged(TestCalibration.Verdict.DOWN, 275));
        assertThat(TestCalibration.judge(270, 266, false)).as("poco meglio: il passo del test, non oltre")
                .isEqualTo(Optional.empty());
    }
}
