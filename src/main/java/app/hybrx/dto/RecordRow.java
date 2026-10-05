package app.hybrx.dto;

import java.time.LocalDate;

/**
 * Una riga dell'elenco dei record, da qualunque parte venga il numero.
 *
 * <p><b>Una forma sola per tre sorgenti.</b> La schermata mostrava tre elenchi — i tempi calcolati,
 * i massimali calcolati, quelli scritti a mano — e quindi lo stesso esercizio compariva due volte
 * se l'atleta ne aveva scritto uno a mano e poi l'applicazione lo aveva visto davvero. Chiesto
 * così: <i>«se rilevato da app deve sostituirsi automaticamente»</i>. Una riga per cosa, e la
 * sorgente è un'etichetta sulla riga, non un riquadro diverso.
 *
 * @param labelKey la chiave del messaggio, dove il nome è una distanza canonica e non testo
 *     dell'atleta ({@code records.10k}); {@code null} altrimenti
 * @param label il nome come si legge, quando non c'è una chiave
 * @param value il numero <b>già scritto</b> — «21:40», «140 kg». La conversione sta in
 *     {@code RecordMeasure.format}, mai nel template
 * @param when il giorno
 * @param source una delle provenienze di {@link PersonalRecord} ({@code DETECTED}, {@code RACE},
 *     {@code MANUAL}, {@code HAND}): da dove viene il numero mostrato. È il
 *     suffisso di una chiave di messaggio
 * @param mine il record scritto a mano che questa riga rappresenta, quando c'è — anche quando il
 *     numero mostrato è un altro. <b>È quello che la matita corregge e la X toglie:</b> un record
 *     superato da uno rilevato resta dell'atleta, e deve restare correggibile
 * @param numberForOrder il numero <b>com'è</b>, per metterle in fila: <i>«valori ordinati dal più
 *     piccolo al più grande, sempre»</i>. Serve perché {@code value} è già scritto — «140 kg»,
 *     «1:12:40» — e ordinare quelle stringhe metterebbe 12,5 kg dopo 110. La conversione si fa una
 *     volta, dove il numero è ancora un numero. Per un carico e una distanza è anche il numero mostrato
 *     (il migliore, da qualunque parte venga); per la corsa sono i metri della distanza, e il tempo sta in
 *     {@code value}
 * @param measure che genere di numero è il valore mostrato: dice a {@link #valueFor} se c'è una virgola
 *     da scrivere nella lingua dell'atleta
 */
public record RecordRow(String labelKey, String label, String value, LocalDate when,
        String source, RecordMine mine, java.math.BigDecimal numberForOrder,
        app.hybrx.model.RecordMeasure measure) {

    /**
     * Il nome con cui questa riga si riconosce: quello scritto, o l'id della distanza canonica.
     *
     * <p>Serve ai due moduli della riga — quello che la corregge e quello che la toglie — perché è
     * la chiave con cui un record scritto a mano si lega a uno calcolato. Qui e non nel template:
     * ricavarlo dalla chiave del messaggio è un taglio di stringa, e un taglio di stringa dentro a
     * un attributo è un'espressione che o non si compila (è successo) o sbaglia in silenzio.
     */
    public String name() {
        if (label != null) {
            return label;
        }
        return labelKey == null ? "" : labelKey.substring(labelKey.lastIndexOf('.') + 1);
    }

    /** Vero quando il numero mostrato è quello scritto a mano, e non uno rilevato. */
    public boolean isMine() {
        return PersonalRecord.HAND.equals(source);
    }

    /** Vero quando l'atleta ne ha scritto uno a mano, anche se a vincere è un altro. */
    public boolean hasMine() {
        return mine != null;
    }

    /**
     * Vero quando quello scritto a mano è stato <b>superato</b> da un numero rilevato.
     *
     * <p>La riga lo dice invece di nasconderlo: l'atleta ha scritto 110 e vede 140, e senza una
     * parola quella è una pagina che ha perso quello che lui aveva battuto a mano.
     */
    public boolean minePassed() {
        return mine != null && !isMine();
    }

    /**
     * Il valore come si legge sulla pagina, nella lingua dell'atleta: «16,5 kg» e non «16.5 kg»; un tempo
     * resta «1:12:40» (taglio 8, 27/09: Luca, 26/09, <i>«virgola ok»</i>).
     *
     * <p>{@link #value} resta com'è, con il punto e senza lingua: lo legge lo strumento del coach
     * ({@code CoachLongView}), dove il numero va al modello e non a una persona, e dove una virgola
     * sarebbe un separatore di elenco. La forma della lingua è quella del tracker e della scheda
     * ({@code SetDescription.kg}).
     */
    public String valueFor(java.util.Locale locale) {
        if (measure == null || measure == app.hybrx.model.RecordMeasure.TIME || numberForOrder == null) {
            return value;
        }
        if (isLongest()) {
            // In chilometri, come si scrive (05/10): «32 km», «21,1 km», non «32000 m».
            return SetDescription.kg(numberForOrder.movePointLeft(3), locale) + " km";
        }
        return SetDescription.kg(numberForOrder, locale)
                + (measure == app.hybrx.model.RecordMeasure.LOAD ? " kg" : " m");
    }

    /** Il record della distanza piu' lunga (05/10): si scrive e si legge in chilometri e centinaia di metri. */
    public boolean isLongest() {
        return "records.longest".equals(labelKey);
    }

    /** I chilometri interi della distanza piu' lunga, per la sua casella. */
    public String longestKm() {
        return isLongest() && numberForOrder != null ? String.valueOf(numberForOrder.intValue() / 1000) : null;
    }

    /** Le centinaia di metri della distanza piu' lunga, arrotondate al cento, per la sua tendina. */
    public String longestHundreds() {
        return isLongest() && numberForOrder != null
                ? String.valueOf(Math.round((numberForOrder.intValue() % 1000) / 100f) * 100 % 1000) : null;
    }

    /** «4 MAG 2026», nella lingua dell'atleta — mai {@code #temporals}, che stampa nel fuso del server. */
    public String dayLabel(java.util.Locale locale) {
        return when == null ? null : Days.label(when, locale);
    }
}
