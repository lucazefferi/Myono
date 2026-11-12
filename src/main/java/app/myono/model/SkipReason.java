package app.myono.model;

/**
 * Perché una seduta programmata non è stata fatta.
 *
 * <p><b>Perché l'applicazione lo chiede.</b> Fino a ieri una seduta saltata era un buco: il coach la
 * vedeva come "pianificata e non registrata" e da lì poteva solo tirare a indovinare. Chiesto così:
 * <i>"quando si rileva la non esecuzione di un'attività pianificata, il giorno dopo deve apparire un
 * box che chiede perché hai saltato quell'allenamento"</i>.
 *
 * <p>E serve a una cosa precisa, che l'atleta ha spiegato nello stesso messaggio: <i>"un allenamento
 * saltato va considerato per ciò che è, saltato, ma non necessariamente deve essere recuperato"</i>.
 * Senza il motivo, l'unica cosa che si può fare con un buco è sottrarlo dal bersaglio e chiederne il
 * recupero. Con il motivo, le risposte giuste sono cinque e diverse: una gamba dolorante non si
 * recupera, un imprevisto forse sì, e una seduta spostata non è saltata affatto.
 *
 * <p>Il testo libero non sta qui: va nelle note dell'atleta, dove il coach già lo legge e dove
 * invecchia come le altre. Qui sta solo la categoria, che è quello che si può contare.
 */
public enum SkipReason {

    /** "Non mi sono potuto allenare per un imprevisto." Nessuna domanda dopo: capita. */
    UNEXPECTED,

    /**
     * "Ho deciso di farlo un altro giorno."
     *
     * <p>L'unica che NON produce un salto: la seduta si sposta e resta aperta. Tenerla come motivo di
     * salto avrebbe fatto contare come mancata una seduta che l'atleta ha semplicemente rimandato.
     */
    MOVED,

    /** "Mi sono infortunato." Segue "cosa ti sei fatto?", e la risposta diventa una nota. */
    INJURED,

    /** "Ho deciso di non farlo." Segue "perché?", e la risposta diventa una nota. */
    CHOSE_NOT_TO,

    /** Nessuna delle altre. Segue una casella di testo, e la risposta diventa una nota. */
    OTHER;

    /** Il suffisso della chiave nei messaggi, così nessun template scrive un motivo di suo. */
    public String messageSuffix() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Se dopo la scelta c'è una domanda a cui rispondere per scritto. */
    public boolean asksWhy() {
        return this == INJURED || this == CHOSE_NOT_TO || this == OTHER;
    }

    /** Nome sconosciuto o vuoto: nessun motivo, invece di un'eccezione su un form. */
    public static SkipReason from(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return valueOf(raw.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
