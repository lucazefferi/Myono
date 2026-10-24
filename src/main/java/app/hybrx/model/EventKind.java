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

    /**
     * Se davanti a questa data ha senso costruire una preparazione.
     *
     * <p>Una gara e un test sì: sono due date verso cui ci si allena, e la seconda è una gara più
     * piccola. Un intervento e un rientro no — la prima è una data <em>da cui</em> ci si allontana,
     * il secondo un punto da cui si riparte piano — e offrire dodici settimane di preparazione a chi
     * ha appena segnato un'operazione è il tipo di domanda che fa chiudere l'applicazione.
     *
     * <p>Qui e non nel controller: la stessa domanda se la farà la chat il giorno in cui offrirà la
     * stessa cosa, e una regola scritta in due posti è una regola che diverge.
     */
    public boolean deservesAPlan() {
        return this == RACE || this == TEST;
    }

    /**
     * Se questo tipo di data e' di una disciplina.
     *
     * <p><b>Tre su cinque.</b> Una gara, un test e un rientro sono sempre <em>di</em> qualcosa: si
     * corre una gara, si nuota un test, si rientra a fare una cosa precisa. Un intervento chirurgico
     * non e' di una disciplina, e "altro" per definizione non si sa.
     *
     * <p>Chiesto cosi': <i>"aggiungi un menu solo per gara test e rientro per selezionare la
     * disciplina"</i>. Il "solo" e' la parte che conta: obbligare una disciplina su un'operazione al
     * menisco vorrebbe dire inventarne una, e quella finirebbe disegnata nella striscia della
     * settimana come se ci fosse da allenarsi.
     */
    public boolean hasDiscipline() {
        return this == RACE || this == TEST || this == RETURN;
    }

    /**
     * Se ha senso chiederne il risultato quando e' passata.
     *
     * <p>Una gara e un test sono cose che finiscono con un numero; un rientro, un intervento e
     * "altro" no. Chiedere <i>«com'e' andata?»</i> il giorno dopo un'operazione e' il genere di
     * cosa che fa chiudere un'applicazione.
     *
     * <p>Il rientro e' il caso di confine, e resta fuori di proposito: e' un giorno che si segna
     * per ricordarselo, non una prova da cronometrare.
     */
    public boolean canHaveAResult() {
        return this == RACE || this == TEST;
    }

    /**
     * Gli stessi, come elenco: serve alla query che pagina lo storico.
     *
     * <p>Derivato da {@link #canHaveAResult()} e non scritto a mano: un sesto tipo che un giorno
     * potesse avere un risultato finirebbe qui da solo, mentre una copia dell'elenco sarebbe la
     * copia che si dimentica.
     */
    public static java.util.List<EventKind> thoseWithAResult() {
        return java.util.Arrays.stream(values()).filter(EventKind::canHaveAResult).toList();
    }

    /**
     * La sagoma del tipo, sulla sua tessera nel foglio «Fissa una gara o un evento» (24/10, mock B di Luca): la bandiera
     * della gara, l'orologio del test, la freccia del rientro, lo scudo dell'intervento, la stella di tutto il resto. Un
     * nome di {@code fragments/icons}, qui e non nel template, come {@link #messageSuffix()}.
     */
    public String icon() {
        return switch (this) {
            case RACE -> "race-flag";
            case TEST -> "clock";
            case RETURN -> "trend-up";
            case SURGERY -> "shield";
            case OTHER -> "star";
        };
    }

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
