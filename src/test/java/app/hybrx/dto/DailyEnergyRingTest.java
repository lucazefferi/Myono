package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'anello piccolo delle calorie in home: l'arco delle attive e le due sfumature fra i colori, che il
 * server calcola perche' la CSP non lascia scrivere uno stile (Luca, 28/09: «non mettere stacco netto tra
 * i colori ma sfumatura come l'anello della condizione»).
 */
class DailyEnergyRingTest {

    @Test
    @DisplayName("attive e riposo: un arco, e una sfumatura dove comincia e una dove finisce")
    void aSplitRingBlendsAtBothEnds() {
        DailyEnergy energy = new DailyEnergy(232, false, false, 353);
        // 232 su 353 sono 236,6 gradi: l'arco va oltre la meta', quindi il tratto lungo.
        assertThat(energy.activePath()).startsWith("M18.00 3.00 A15 15 0 1 1 ");
        DailyEnergy.RingBlend start = energy.blendStart();
        DailyEnergy.RingBlend end = energy.blendEnd();
        assertThat(start).isNotNull();
        assertThat(end).isNotNull();
        // La sfumatura d'inizio e' a cavallo di mezzogiorno: da sinistra (riposo) a destra (attive).
        assertThat(Double.parseDouble(start.x1())).isLessThan(18);
        assertThat(Double.parseDouble(start.x2())).isGreaterThan(18);
        // Quella di fine e' a cavallo dei 236 gradi, in basso a sinistra.
        assertThat(Double.parseDouble(end.x1())).isLessThan(18);
        assertThat(Double.parseDouble(end.y1())).isGreaterThan(18);
    }

    @Test
    @DisplayName("un arco piccolo resta del suo colore: la sfumatura e' al piu' un terzo")
    void aSmallArcKeepsItsColour() {
        DailyEnergy energy = new DailyEnergy(30, false, false, 360); // 30 gradi di attive
        DailyEnergy.RingBlend end = energy.blendEnd();
        // Fine a 30 gradi, sfumatura di 10 per parte: comincia a 20.
        double from = Math.toDegrees(Math.atan2(Double.parseDouble(end.x1()) - 18, 18 - Double.parseDouble(end.y1())));
        assertThat(from).isBetween(19.9, 20.1);
    }

    @Test
    @DisplayName("senza riposo da contare l'anello e' tutto attivo: niente arco e niente sfumature")
    void aWholeRingHasNothingToBlend() {
        DailyEnergy energy = new DailyEnergy(300, true, true);
        assertThat(energy.activeIsWhole()).isTrue();
        assertThat(energy.activePath()).isNull();
        assertThat(energy.blendStart()).isNull();
        assertThat(energy.blendEnd()).isNull();
    }
}
