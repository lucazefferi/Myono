package app.hybrx.dto;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Il record scritto a mano, come lo riempie il modulo che lo corregge.
 *
 * <p>Un DTO e non l'entità: quello che la matita apre è un modulo, e un modulo ha bisogno del
 * numero <b>come si scrive</b> — «1:42:07», non 6127 secondi — che è una conversione e non un
 * campo. E un'entità JPA che arriva in una vista è un oggetto ancora attaccato alla sessione, con
 * dentro ogni colonna che la tabella ha.
 *
 * @param typed il numero nel formato in cui si ribatte: un tempo come tempo, un carico come numero
 */
public record RecordMine(UUID id, String typed, Integer totalSeconds,
        LocalDate achievedOn) {

    /**
     * Le tre caselle di un tempo: ore, minuti, secondi.
     *
     * <p>Chiesto così: <i>«"il numero" non vuol dire niente; con discipline di velocità deve
     * chiedere "il tuo tempo" e tre sezioni apposite h:m:s»</i>. Un tempo si ribatte in tre caselle,
     * non in una da interpretare — e questo è il modulo che lo <b>ri</b>batte, quindi le tre caselle
     * arrivano già piene.
     *
     * <p>Qui e non nel template: dividere per 3600 è una conversione, e una conversione in una vista
     * è una conversione che vive nella vista.
     */
    public Integer hours() {
        return totalSeconds == null ? null : totalSeconds / 3600;
    }

    public Integer minutes() {
        return totalSeconds == null ? null : (totalSeconds % 3600) / 60;
    }

    public Integer seconds() {
        return totalSeconds == null ? null : totalSeconds % 60;
    }

    /**
     * Il numero da rimettere nel campo, nella lingua dell'atleta: «16,5» e non «16.5», come lo si legge
     * sulla riga (taglio 8). Il server legge l'una e l'altra, quindi salvare senza toccare non cambia
     * niente; un tempo resta com'è.
     */
    public String typedFor(java.util.Locale locale) {
        return typed == null || totalSeconds != null ? typed
                : typed.replace('.', java.text.DecimalFormatSymbols.getInstance(locale).getDecimalSeparator());
    }
}
