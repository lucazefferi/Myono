package app.hybrx.model;

/**
 * Che cosa è la data che l'atleta ha segnato.
 *
 * <p><b>Perché esistono.</b> Le date che contano davvero — una gara, un test, il rientro dopo uno
 * stop, un intervento — vivevano solo come frasi nelle note: <i>"oggi ho una gara da 5 km e voglio
 * stare sui 5:10 di passo"</i>. Una frase così è giusta il giorno in cui si scrive e diventa
 * sbagliata il giorno dopo, e il coach l'ha letta come ancora vera: <i>"con la gara di 5 km in
 * arrivo…"</i> il giorno <b>dopo</b> la gara.
 *
 * <p>Una data è un dato, non una frase. Con una data si sa se l'evento è ieri o fra tre settimane,
 * e i giorni che mancano si contano in Java come si conta tutto il resto qui dentro.
 *
 * <p>Il tipo cambia cosa se ne fa il coach, e per questo sono cinque e non una casella di testo: i
 * giorni prima di una gara si scaricano, quelli prima di un intervento no; un rientro guarda avanti
 * con prudenza, una gara guarda avanti con freschezza.
 */
public enum EventKind {

    /** Una gara. I giorni prima servono ad arrivarci riposati, quelli dopo a recuperare. */
    RACE,

    /** Un test o una prova cronometrata: si arriva freschi, ma non è il culmine di niente. */
    TEST,

    /** Il rientro all'attività dopo uno stop. Da lì in avanti il carico riparte dal basso. */
    RETURN,

    /** Un intervento chirurgico. Prima non si carica per arrivarci meglio, dopo si sta fermi. */
    SURGERY,

    /** Qualcos'altro che ha una data e conta: un trasloco, un viaggio, un matrimonio. */
    OTHER;

    /** Il suffisso della chiave nei messaggi, così nessun template scrive un tipo di suo. */
    public String messageSuffix() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Nome sconosciuto o vuoto: {@link #OTHER}, invece di rifiutare il modulo di qualcuno. */
    public static EventKind from(String raw) {
        if (raw == null || raw.isBlank()) {
            return OTHER;
        }
        try {
            return valueOf(raw.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return OTHER;
        }
    }
}
