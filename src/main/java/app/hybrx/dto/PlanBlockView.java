package app.hybrx.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

import app.hybrx.model.HyroxStation;
import app.hybrx.model.TrainingPlanBlock;

/**
 * Un blocco di una scheda a blocchi, come la pagina lo legge e lo riscrive nei campi (V149, DA-FARE §37 L1).
 *
 * <p>I numeri come sono salvati - metri e secondi - e le forme per i campi accanto, scritte come si leggono
 * («2» chilometri, «45:00», «1:30»), perche' salvare senza toccare niente non cambi niente: la regola del carico con la
 * virgola, sui blocchi.
 */
public record PlanBlockView(UUID id, TrainingPlanBlock.Kind kind, int repeats, Integer distanceM, Integer durationS,
        String target, Integer recoveryS, HyroxStation station) {

    /** La chiave del nome del blocco, per «Riordina»: la regola del tracker ({@link BlockFields#titleKey}). */
    public String titleKey(app.hybrx.model.SportType sport) {
        return BlockFields.titleKey(kind, repeats, station, sport);
    }

    /** La misura del blocco, per «Riordina»: «6 × 1000 m», «2 km», «10:00» ({@link BlockFields#measure}). */
    public String measure() {
        return BlockFields.measure(distanceM, durationS, repeats);
    }

    /** Una distanza da un chilometro in su si scrive in chilometri, sotto in metri. */
    public boolean inKm() {
        return distanceM != null && distanceM >= 1000;
    }

    /** La distanza nella sua unita' ({@link #inKm}), senza zeri in coda: «2», «2,5», «400». */
    public String distanceForInput() {
        if (distanceM == null) {
            return "";
        }
        if (!inKm()) {
            return String.valueOf(distanceM);
        }
        return BigDecimal.valueOf(distanceM).divide(BigDecimal.valueOf(1000), 3, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString().replace('.', ',');
    }

    /** Il tempo del blocco come si scrive: «45:00», «1:05:00». */
    public String durationForInput() {
        return BlockFields.clock(durationS);
    }

    /** Il recupero come si scrive: «1:30», «0:45». */
    public String recoveryForInput() {
        return BlockFields.clock(recoveryS);
    }
}
