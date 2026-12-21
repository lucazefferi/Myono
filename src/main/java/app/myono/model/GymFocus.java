package app.myono.model;

import java.util.Locale;

/**
 * Che tipo di scheda si vuole ottenere.
 *
 * <p>Riferito come mancante: <i>«dove chiedere che tipo di scheda vuole ottenere»</i>. La divisione
 * ({@link GymSplit}) dice <b>come</b> spartire i giorni; questo dice <b>a cosa serve</b> la scheda,
 * e sono due domande diverse che si leggevano come una: quattro giorni sopra/sotto per mettere
 * massa e quattro giorni sopra/sotto per tornare in forma hanno la stessa forma e non gli stessi
 * esercizi, non le stesse ripetizioni e non gli stessi recuperi.
 *
 * <p>È la domanda che sposta di più le <b>ripetizioni e i recuperi</b>, che sono i due numeri che
 * l'atleta non cambia da solo dopo: il nome di un esercizio si corregge in due secondi, uno schema
 * di serie sbagliato si tiene per dodici settimane.
 *
 * <p>Come per la divisione, un vocabolario e non una frase libera, e la prima voce è «decidi tu».
 */
public enum GymFocus {

    /** Non sceglie: decide il coach dagli obiettivi che l'atleta ha già dichiarato. */
    COACH_DECIDES(null),

    /** Massa. */
    HYPERTROPHY("Goal: hypertrophy. Moderate reps with enough volume per muscle group."),

    /** Forza. */
    STRENGTH("Goal: maximal strength. Low reps on the main lifts, long rests, few accessories."),

    /** Weight loss: the gym keeps muscle and strength (21/12, Luca's answer 3: «Come la guida»; until then short rests). */
    FAT_LOSS("Goal: fat loss while keeping muscle and strength. Hypertrophy and strength loads on compound movements;"
            + " fewer sets if recovery drops, never lighter loads; no short rests or density work to burn more."),

    /** Tenuta e condizione generale. */
    CONDITIONING("Goal: general conditioning and work capacity, to support their other training."),

    /** Rientro dopo una pausa o un infortunio. */
    COMING_BACK("Goal: coming back after a break. Conservative loads, technique first, build volume slowly.");

    private final String instruction;

    GymFocus(String instruction) {
        this.instruction = instruction;
    }

    /** Il suffisso della chiave di messaggio, che è anche il valore che arriva dal modulo. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** La riga da mettere nel prompt, o {@code null} quando sceglie il coach. */
    public String instruction() {
        return instruction;
    }

    /**
     * Il valore che arriva dal modulo, o {@link #COACH_DECIDES}.
     *
     * <p>Mai {@code valueOf}: quello che arriva da un modulo è una stringa che manda chi vuole, e
     * un {@code IllegalArgumentException} qui sarebbe un 500 su un parametro facoltativo.
     */
    public static GymFocus fromId(String id) {
        if (id != null) {
            for (GymFocus focus : values()) {
                if (focus.id().equalsIgnoreCase(id.trim())) {
                    return focus;
                }
            }
        }
        return COACH_DECIDES;
    }
}
