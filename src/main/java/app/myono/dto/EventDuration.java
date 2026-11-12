package app.myono.dto;

import java.util.regex.Pattern;

/**
 * Quanto dura una gara segnata, come l'atleta l'ha scritto nelle due caselle: ore e minuti.
 *
 * <p>Nasce il 27/09 (taglio 8, D11). Le caselle erano numeriche e il controller le legava a
 * {@code Short}: «1.0» nelle ore, che il campo del browser dice valido, non si convertiva e la risposta
 * era la pagina non trovata, con tutto quello che si era scritto perso - dal foglio d'aggiunta e dalla
 * correzione, sullo storico e su «Gare, eventi e obiettivi». Adesso sono caselle di testo con la loro
 * forma, la stessa per la pagina ({@code pattern}) e per il server ({@link #readable()}), come
 * {@link EffectiveTimeForm}.
 *
 * <p><b>I minuti vanno fino a 1440, non a 59</b>, di proposito: la casella li ha sempre accettati fino a
 * un giorno intero («90» è un'ora e mezza), e stringerli a 59 sarebbe stato un rifiuto nuovo su un campo
 * condiviso con {@code /programma}, non deciso da nessuno (critica al piano, E7). <b>Oltre 1440 in
 * tutto</b> - «24» ore e «30» minuti - diventava {@code null} in silenzio: adesso è un rifiuto con la
 * frase.
 *
 * @param hours   le ore come scritte, o vuote
 * @param minutes i minuti come scritti, o vuoti
 */
public record EventDuration(String hours, String minutes) {

    /** I minuti di una stima: da 0 a 1440, fino a quattro cifre. */
    public static final String MINUTES_PATTERN = "1440|14[0-3][0-9]|1[0-3][0-9]{2}|[0-9]{1,3}";

    /** Un giorno intero: il tetto di sempre della colonna letta dal coach. */
    public static final int MOST_MINUTES = 1440;

    private static final Pattern HOURS = Pattern.compile(EffectiveTimeForm.HOURS_PATTERN);
    private static final Pattern MINUTES = Pattern.compile(MINUTES_PATTERN);

    /** Se le due caselle sono vuote o hanno la loro forma, e insieme non passano un giorno. */
    public boolean readable() {
        return fits(hours, HOURS, TextLimits.TIME_BOX)
                && fits(minutes, MINUTES, TextLimits.EVENT_MINUTES)
                && total() <= MOST_MINUTES;
    }

    /**
     * I minuti in tutto, o null: tutte e due vuote restano vuote (la durata è facoltativa), e zero non è
     * «non l'ha detto». Si chiede a una durata {@link #readable()}.
     */
    public Short inMinutes() {
        int total = total();
        return total > 0 ? (short) total : null;
    }

    private int total() {
        return whole(hours) * 60 + whole(minutes);
    }

    private static boolean fits(String typed, Pattern form, int most) {
        return blank(typed) || (typed.length() <= most && form.matcher(typed).matches());
    }

    private static boolean blank(String typed) {
        return typed == null || typed.isEmpty();
    }

    /** Il numero di una casella già guardata; zero se vuota, o se la forma non è quella (lo dice readable). */
    private static int whole(String typed) {
        return blank(typed) || !typed.chars().allMatch(c -> c >= '0' && c <= '9') || typed.length() > 4
                ? 0 : Integer.parseInt(typed);
    }
}
