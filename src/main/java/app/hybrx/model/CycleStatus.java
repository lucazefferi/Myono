package app.hybrx.model;

/**
 * Se un blocco di preparazione è ancora quello che detta la settimana.
 *
 * <p>Tre stati e non un booleano, perché "non attivo" copre due fatti diversi: una gara corsa e una
 * preparazione abbandonata. Il primo è uno storico da cui si impara — quanto volume ha retto, quanto
 * ha reso — il secondo è un piano che non ha mai avuto seguito, e leggerli insieme direbbe al coach
 * che l'atleta ha corso gare che non ha corso.
 */
public enum CycleStatus {

    /** Quello in corso. Ce n'è al massimo uno per atleta, e lo impone un indice. */
    ACTIVE,

    /** La gara è passata: lo scrive l'apertura del piano dopo ({@code MacroCycleService.open}). */
    FINISHED,

    /** Lasciato a metà: infortunio, iscrizione saltata, cambio di idea. */
    ABANDONED
}
