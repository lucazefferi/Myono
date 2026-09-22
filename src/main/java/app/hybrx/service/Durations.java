package app.hybrx.service;

import java.util.regex.Pattern;

/**
 * Un tempo come lo scrive una persona, in secondi.
 *
 * <p>{@code 1:42:07}, {@code 42:07}, {@code 1h42}, {@code 95} — sono tutti modi in cui qualcuno
 * scrive quanto ci ha messo, e rifiutarne tre su quattro vuol dire un risultato perso: il modulo si
 * compila la sera di una gara, e chi viene respinto non riprova.
 *
 * <p>Una classe sua e non un metodo privato, perché lo stesso conto serve a chi <b>mostra</b> un
 * tempo quanto a chi lo legge, e due implementazioni della stessa conversione divergono sempre — di
 * solito sul caso limite delle ore.
 *
 * <p><b>Il conto sta in Java</b>, che è la regola di questo progetto su ogni numero derivato: un
 * tempo non si fa calcolare al modello e non si formatta in un template.
 */
public final class Durations {

    /**
     * I pezzi separati da {@code :}, {@code h}, {@code .} o {@code '}.
     *
     * <p><b>A decidere è quanti sono</b>, con una sola eccezione. {@code 42:07} sono minuti e
     * secondi, {@code 1:42:07} sono ore minuti e secondi, e le due forme si distinguono solo
     * contando i separatori — la prima stesura provava a indovinare con un gruppo opzionale in
     * testa e leggeva {@code 42:07} come quarantadue ore.
     *
     * <p>L'eccezione è la {@code h}, e non si può aggirare: {@code 1h42} sono un'ora e
     * quarantadue minuti, cioè due pezzi che contati direbbero «un minuto e quarantadue secondi».
     * Lì il separatore dice <i>quale</i> pezzo è, ed è l'unico che lo faccia.
     */
    private static final Pattern PIECES = Pattern.compile("[:h.'m]+");
    private static final Pattern A_TIME = Pattern.compile("^\\s*\\d{1,3}(?:[:h.'m]\\d{1,2}){0,2}\\s*$");

    private Durations() {
    }

    /**
     * I secondi, o {@code null} quando non è leggibile o non è un tempo possibile.
     *
     * <p>Fuori scala è come illeggibile: sopra la settimana non è un tempo di gara, è un refuso, e
     * un valore così non deve arrivare al database a farsi rifiutare da un vincolo che nessuna
     * schermata sa spiegare.
     */
    public static Integer secondsFrom(String typed) {
        if (typed == null || typed.isBlank() || !A_TIME.matcher(typed).matches()) {
            return null;
        }
        String clean = typed.trim();
        String[] pieces = PIECES.split(clean);
        // La h dice che quello prima sono ore: "1h42" è un'ora e quarantadue minuti, non un minuto
        // e quarantadue secondi. Riscritto nella forma con i due punti, così sotto resta un conto
        // solo invece di due strade che divergono sul caso limite.
        if (clean.indexOf('h') > 0 && pieces.length == 2) {
            return secondsFrom(pieces[0] + ":" + pieces[1] + ":00");
        }
        int total = switch (pieces.length) {
            // Un numero solo sono MINUTI: è così che si dice quanto è durata una gara, e leggerlo
            // come secondi darebbe un tempo assurdo senza che nessuno se ne accorga.
            case 1 -> Integer.parseInt(pieces[0]) * 60;
            case 2 -> Integer.parseInt(pieces[0]) * 60 + Integer.parseInt(pieces[1]);
            case 3 -> Integer.parseInt(pieces[0]) * 3600
                    + Integer.parseInt(pieces[1]) * 60 + Integer.parseInt(pieces[2]);
            default -> 0;
        };
        return total >= 1 && total <= 604800 ? total : null;
    }

    /** Il verso opposto: {@code 6127} in {@code 1:42:07}, o {@code 42:07} sotto l'ora. */
    public static String asWritten(Integer seconds) {
        if (seconds == null) {
            return null;
        }
        int hours = seconds / 3600;
        int minutes = seconds % 3600 / 60;
        int rest = seconds % 60;
        return hours > 0
                ? "%d:%02d:%02d".formatted(hours, minutes, rest)
                : "%d:%02d".formatted(minutes, rest);
    }

    /**
     * Le tre caselle di un modulo — ore, minuti, secondi — nel tempo che {@link #secondsFrom} legge.
     *
     * <p>Così i moduli che chiedono un tempo in tre caselle non hanno un lettore loro: compongono
     * la stringa che questo file sa già leggere, e la lettura resta una sola. Due letture dello
     * stesso dato divergono al primo formato aggiunto da una parte sola.
     *
     * @return {@code null} quando non c'è nessuna delle tre, che vuol dire «non l'ha detto»
     */
    public static String fromParts(String hours, String minutes, String seconds) {
        Integer h = whole(hours);
        Integer m = whole(minutes);
        Integer s = whole(seconds);
        if (h == null && m == null && s == null) {
            return null;
        }
        return (h == null ? 0 : h) + ":"
                + String.format("%02d", m == null ? 0 : m) + ":"
                + String.format("%02d", s == null ? 0 : s);
    }

    private static Integer whole(String typed) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        try {
            int value = Integer.parseInt(typed.strip());
            return value >= 0 ? value : null;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }
}
