package app.hybrx.model;

import java.util.Locale;

/**
 * Come si dividono i giorni di palestra fra loro.
 *
 * <p>Chiesto insieme ai giorni: <i>«creazione schede in base a split, giorni ecc»</i>, e anche
 * dentro alla procedura guidata, che è il posto dove un atleta senza scheda ne ottiene una.
 *
 * <p><b>Un vocabolario, non una frase libera.</b> La divisione è la decisione che cambia di più il
 * risultato — quattro giorni full body e quattro giorni di spinta/trazione/gambe sono due schede
 * diverse a parità di tutto il resto — ed è anche quella che un atleta sa nominare. Farla scegliere
 * da un elenco invece che scrivere al modello "fai tu" è ciò che rende la risposta prevedibile
 * senza costare un token in più.
 *
 * <p><b>Una divisione ha un numero minimo di giorni sotto al quale non è quella divisione.</b>
 * Spinta/trazione/gambe in due giorni non è spinta/trazione/gambe: è full body con un nome
 * sbagliato. Il minimo è dichiarato qui, e {@link #orSomethingThatFits(int)} è quello che impedisce
 * a una combinazione impossibile di arrivare al modello — che la accetterebbe, perché un modello a
 * cui si chiede una cosa che non esiste inventa qualcosa.
 */
public enum GymSplit {

    /** L'atleta non sceglie: decide il coach dai giorni e dagli obiettivi. È il default. */
    COACH_DECIDES(1, null),

    /** Tutto il corpo ogni volta. L'unica che regge un giorno solo. */
    FULL_BODY(1, "Full body every session: each day trains the whole body."),

    /** Sopra e sotto, alternati. */
    UPPER_LOWER(2, "Upper/lower split: alternate an upper-body day and a lower-body day."),

    /** Spinta, trazione, gambe. */
    PUSH_PULL_LEGS(3, "Push/pull/legs split: pushing muscles, pulling muscles, legs, in that order."),

    /** Un gruppo muscolare per giorno. */
    BY_MUSCLE_GROUP(4, "One muscle group per day, the way a bodybuilding split is written.");

    private final int leastDays;
    private final String instruction;

    GymSplit(int leastDays, String instruction) {
        this.leastDays = leastDays;
        this.instruction = instruction;
    }

    /** Il suffisso della chiave di messaggio, che è anche il valore che arriva dal modulo. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Quanti giorni servono come minimo perché questa divisione sia sé stessa. */
    public int leastDays() {
        return leastDays;
    }

    /** La riga da mettere nel prompt, o {@code null} quando sceglie il coach. */
    public String instruction() {
        return instruction;
    }

    /**
     * Questa divisione se i giorni la reggono, altrimenti quella che il coach sceglierebbe.
     *
     * <p>Non la più vicina che entra: <b>al coach</b>. Ripiegare da spinta/trazione/gambe a
     * sopra/sotto sarebbe scegliere al posto dell'atleta una cosa che non ha chiesto, e il coach ha
     * davanti gli obiettivi e gli infortuni che questo enum non ha.
     */
    public GymSplit orSomethingThatFits(int days) {
        return days >= leastDays ? this : COACH_DECIDES;
    }

    /**
     * Il valore che arriva dal modulo, o {@link #COACH_DECIDES}.
     *
     * <p>Mai {@code valueOf}: quello che arriva da un modulo è una stringa che manda chi vuole, e
     * un {@code IllegalArgumentException} qui sarebbe un 500 su un parametro facoltativo.
     */
    public static GymSplit fromId(String id) {
        if (id != null) {
            for (GymSplit split : values()) {
                if (split.id().equalsIgnoreCase(id.trim())) {
                    return split;
                }
            }
        }
        return COACH_DECIDES;
    }
}
