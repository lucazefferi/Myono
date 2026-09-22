package app.hybrx.model;

import java.util.Locale;

import app.hybrx.service.Durations;

/**
 * Che genere di numero è un record, e quindi come si scrive e come si legge.
 *
 * <p>Una colonna sola nel database con una parola accanto, invece di tre colonne quasi sempre
 * nulle: <i>«questa cosa, questo numero»</i> è la forma di ogni record, e tre volte la stessa idea
 * obbligherebbe ogni lettura a chiedersi quale guardare.
 *
 * <p><b>Il verso migliore non è lo stesso per tutti.</b> Un tempo più basso è un record; un carico
 * e una distanza più alti lo sono. È la differenza che fa sbagliare un {@code ORDER BY} scritto
 * senza pensarci.
 */
public enum RecordMeasure {

    /** Secondi. Più basso è meglio. */
    TIME,

    /** Chilogrammi. Più alto è meglio. */
    LOAD,

    /** Metri. Più alto è meglio. */
    DISTANCE;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean lowerIsBetter() {
        return this == TIME;
    }

    /**
     * Il numero come si legge: {@code 1:42:07}, {@code 110 kg}, {@code 1500 m}.
     *
     * <p>Qui e non nel template, che è la regola di questo progetto su ogni conversione: fatta in
     * una vista diventa un calcolo che vive nella vista, e ripetuto in ogni schermata che mostra un
     * record.
     */
    public String format(java.math.BigDecimal value) {
        if (value == null) {
            return null;
        }
        return switch (this) {
            case TIME -> Durations.asWritten(value.intValue());
            case LOAD -> trimmed(value) + " kg";
            case DISTANCE -> trimmed(value) + " m";
        };
    }

    /**
     * Il numero <b>come si ribatte</b>, senza unità: quello che il modulo di correzione rimette nel
     * campo. Un tempo torna tempo («1:42:07»), un carico torna numero («110»).
     *
     * <p>Diverso da {@link #format}, e la differenza conta: «110 kg» rimesso in un campo che vuole
     * un numero è un campo che al primo salvataggio diventa illeggibile, cioè un record che sparisce
     * correggendo la data.
     */
    public String asTyped(java.math.BigDecimal value) {
        if (value == null) {
            return null;
        }
        return this == TIME ? Durations.asWritten(value.intValue()) : trimmed(value);
    }

    private static String trimmed(java.math.BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}
