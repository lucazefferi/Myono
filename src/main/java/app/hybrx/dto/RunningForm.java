package app.hybrx.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Tre misure di come si corre, in media (14/10): l'oscillazione verticale, il rapporto verticale e il tempo di
 * contatto con il suolo. Luca: <i>«deve anche registrare oscillazione e rapporto verticale e tempo di contatto»</i>.
 *
 * <p>Le scrive un orologio con la dinamica di corsa (il .FIT, nella sessione) o lo screenshot della sua app. Una misura
 * fuori da quello che un corpo fa è una lettura sbagliata, e si toglie lei sola: un'oscillazione di 40 cm è un sensore
 * che ha perso il petto, non un passo.
 *
 * @param verticalOscillationMm millimetri (8,4 cm sono 84,0)
 * @param verticalRatioPercent  l'oscillazione sulla lunghezza del passo, in percento
 * @param groundContactMs       millisecondi a terra a ogni passo
 */
public record RunningForm(BigDecimal verticalOscillationMm, BigDecimal verticalRatioPercent, Integer groundContactMs) {

    /** Nessuna delle tre. */
    public static final RunningForm NONE = new RunningForm(null, null, null);

    public RunningForm {
        verticalOscillationMm = within(verticalOscillationMm, 20, 250, 1);
        verticalRatioPercent = within(verticalRatioPercent, 2, 25, 2);
        groundContactMs = groundContactMs == null || groundContactMs < 80 || groundContactMs > 700
                ? null : groundContactMs;
    }

    /** Dalle tre del .FIT, in millimetri, percento e millisecondi; null dove il file non le ha. */
    public static RunningForm of(Float oscillationMm, Float ratioPercent, Float contactMs) {
        return new RunningForm(oscillationMm == null ? null : BigDecimal.valueOf(oscillationMm.doubleValue()),
                ratioPercent == null ? null : BigDecimal.valueOf(ratioPercent.doubleValue()),
                contactMs == null ? null : Math.round(contactMs));
    }

    /** Fuori dal documento di una proposta salvata: e' una domanda, non un numero. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isEmpty() {
        return verticalOscillationMm == null && verticalRatioPercent == null && groundContactMs == null;
    }

    private static BigDecimal within(BigDecimal value, int least, int most, int scale) {
        if (value == null || value.compareTo(BigDecimal.valueOf(least)) < 0
                || value.compareTo(BigDecimal.valueOf(most)) > 0) {
            return null;
        }
        return value.setScale(scale, RoundingMode.HALF_UP);
    }
}
