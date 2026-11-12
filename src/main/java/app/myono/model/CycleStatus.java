package app.myono.model;

/**
 * Se un blocco di preparazione è ancora quello che detta la settimana.
 *
 * <p>Piu' stati e non un booleano, perché "non attivo" copre due fatti diversi: una gara corsa e una
 * preparazione abbandonata. Il primo è uno storico da cui si impara — quanto volume ha retto, quanto
 * ha reso — il secondo è un piano che non ha mai avuto seguito, e leggerli insieme direbbe al coach
 * che l'atleta ha corso gare che non ha corso.
 */
public enum CycleStatus {

    /** In corso. Più d'uno per atleta da V128, ma uno solo con la gara del generatore (un indice). */
    ACTIVE,

    /** La gara è passata: lo scrive l'apertura del piano dopo ({@code MacroCycleService.open}). */
    FINISHED,

    /** Lasciato a metà: infortunio, iscrizione saltata, cambio di idea. */
    ABANDONED,

    /**
     * Fuso in un altro piano, quando l'atleta ha risposto «collegali» fra due piani (V128).
     *
     * <p>Non è abbandonato - quello che preparava continua nell'altro - e non è finito: leggerlo come
     * uno dei due direbbe al coach una preparazione lasciata a metà, o una gara corsa.
     */
    MERGED,

    /**
     * Fermo, un piano fatto di schede che l'atleta ha messo in pausa (V152, DA-FARE §37 decisione 8): le sue sedute da
     * fare sono uscite dal calendario, e alla ripresa si riscrivono da quel giorno. E' ancora il suo piano di schede -
     * aperto, uno solo, la scheda che usa non si elimina - ma non scrive niente.
     */
    PAUSED
}
