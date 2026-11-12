package app.myono.dto;

import java.util.regex.Pattern;

/**
 * Il tempo effettivo come l'atleta l'ha scritto nelle tre caselle, prima di crederci.
 *
 * <p>Nasce il 26/09 (taglio 5, D2) per due ragioni, e ognuna era un dato perso. <b>Un tempo respinto
 * tornava con le caselle vuote</b>: «2 h 5 min» su una corsa da 49:00, e le 2 h 5 min sparivano con
 * la frase in cima, fuori schermo. Adesso il modulo respinto viaggia nel flash, e il flash sta nella
 * sessione HTTP: si serializza, come {@link PlannedSessionForm}. E <b>«5.0» nei minuti apriva la pagina
 * «non trovata»</b>: le caselle erano numeriche, il browser lascia partire «5.0» e «1e1», e il
 * controller leggeva interi che Spring non sa convertire da quella forma.
 *
 * <p>Quindi le caselle sono di testo, e la loro forma è una, scritta qui per la pagina (il
 * {@code pattern} del campo) e per il server ({@link #readable()}): quello che il campo lascia partire
 * il server lo legge, e quello che il campo ferma il server lo rifiuta con la stessa frase. È la
 * strada del carico e del recupero del tracker ({@code SetFields}).
 *
 * @param hours   le ore, come scritte; vuote o nulle se non scritte
 * @param minutes i minuti, come scritti
 * @param seconds i secondi, come scritti
 */
public record EffectiveTimeForm(String hours, String minutes, String seconds)
        implements java.io.Serializable {

    /** Le ore: da 0 a 24, una o due cifre. */
    public static final String HOURS_PATTERN = "2[0-4]|[01]?[0-9]";
    /** I minuti e i secondi: da 0 a 59, una o due cifre. */
    public static final String SIXTY_PATTERN = "[0-5]?[0-9]";

    private static final Pattern HOURS = Pattern.compile(HOURS_PATTERN);
    private static final Pattern SIXTY = Pattern.compile(SIXTY_PATTERN);

    /**
     * Se ogni casella è vuota o ha la sua forma. Il testo com'è, senza togliere gli spazi: il campo
     * del browser non li toglie nemmeno lui, e una forma sola vuol dire anche questo. Solo cifre ASCII:
     * «+5», «٥» e «５», che {@code Integer.parseInt} leggerebbe, la pagina li ferma, e il server anche.
     */
    public boolean readable() {
        return fits(hours, HOURS) && fits(minutes, SIXTY) && fits(seconds, SIXTY);
    }

    /**
     * Il modulo come torna nel flash di un rifiuto: ogni casella tagliata a una cifra più della sua
     * misura, così una casella illeggibile resta illeggibile, e la sessione non porta quello che è
     * arrivato - 200.000 caratteri nelle ore tornavano interi nel flash e nel {@code value} della pagina
     * (verifica del server del taglio 5, B3; la regola di S-201).
     */
    public EffectiveTimeForm forTheFlash() {
        return new EffectiveTimeForm(cut(hours), cut(minutes), cut(seconds));
    }

    private static String cut(String typed) {
        return typed == null || typed.length() <= TextLimits.TIME_BOX + 1 ? typed
                : typed.substring(0, TextLimits.TIME_BOX + 1);
    }

    /**
     * I secondi in tutto, o null con le tre caselle vuote - che è tornare al tempo del dispositivo.
     * Si chiede a un modulo {@link #readable()}.
     */
    public Integer totalSeconds() {
        if (blank(hours) && blank(minutes) && blank(seconds)) {
            return null;
        }
        return whole(hours) * 3600 + whole(minutes) * 60 + whole(seconds);
    }

    private static boolean fits(String typed, Pattern form) {
        return blank(typed) || (typed.length() <= TextLimits.TIME_BOX && form.matcher(typed).matches());
    }

    private static boolean blank(String typed) {
        return typed == null || typed.isEmpty();
    }

    private static int whole(String typed) {
        return blank(typed) ? 0 : Integer.parseInt(typed);
    }
}
