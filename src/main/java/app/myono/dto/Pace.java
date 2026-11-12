package app.myono.dto;

import java.util.Locale;

/**
 * Un passo scritto come si legge: «5:09», minuti e secondi al chilometro.
 *
 * <p>Uno solo per tutta l'applicazione. Erano quattro copie - la carta dell'ultima sessione, lo
 * sforzo scritto a mano, il voto della seduta e il dettaglio della corsa - e il dettaglio era
 * l'unico scritto nel template, con un apostrofo che Thymeleaf non sapeva leggere: la pagina si
 * fermava a metà con stato 200 per ogni corsa (S-056). Una copia sola non si rompe da sola.
 */
public final class Pace {

    private Pace() {
    }

    /** «5:09», o null quando non c'è un passo: nessuna distanza, o un valore che non è un passo. */
    public static String perKm(Number secondsPerKm) {
        if (secondsPerKm == null || secondsPerKm.doubleValue() <= 0) {
            return null;
        }
        long total = Math.round(secondsPerKm.doubleValue());
        return String.format(Locale.ROOT, "%d:%02d", total / 60, total % 60);
    }

    /**
     * Il passo più lento che è ancora un passo: un'ora al chilometro. Oltre, è un'attività con una
     * distanza per caso - uno yoga di mezz'ora con dieci metri registrati - e il numero, trenta
     * volte la colonna {@code NUMERIC(6,1)}, faceva fallire l'intero lotto del telefono (S-065).
     */
    public static final double SLOWEST_S_PER_KM = 3600;

    /** Il passo da salvare, o null quando non è un passo. */
    public static Double storable(Double secondsPerKm) {
        if (secondsPerKm == null || secondsPerKm.isNaN() || secondsPerKm <= 0
                || secondsPerKm > SLOWEST_S_PER_KM) {
            return null;
        }
        return secondsPerKm;
    }
}
