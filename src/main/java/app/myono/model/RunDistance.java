package app.myono.model;

import java.util.Locale;

/**
 * Le distanze su cui un tempo di corsa è un record.
 *
 * <p><b>Un elenco chiuso, e in un posto solo.</b> Sono le stesse cinque che la query dei record
 * ritaglia dalle attività — {@code ActivityQueryRepository.records} — e finché erano soltanto lì
 * dentro, un tempo scritto a mano non poteva finire nella stessa casella: il nome lo batteva
 * l'atleta, e «1 Km» accanto a «1 km» sono due righe per la stessa cosa. È esattamente quello che
 * si vedeva a schermo.
 *
 * <p>Adesso il modulo le offre in un menu — <i>«mettere menu a tendina con 1km, 5km, 10km, mezza
 * maratona e maratona selezionabili da lì»</i> — quindi ciò che viene salvato è l'id di una di
 * queste, e l'accoppiamento con il tempo calcolato è <b>esatto</b> invece che indovinato.
 *
 * <p>{@code EveryRunDistanceIsInTheQueryTest} tiene insieme questo elenco e quello nel SQL: due
 * elenchi della stessa cosa divergono al primo che ne tocca uno, e qui divergere vuol dire una
 * distanza che l'atleta può scegliere e che poi non si somma mai a quella misurata.
 */
public enum RunDistance {

    ONE_K("1k", 1000, 990, 1100),
    FIVE_K("5k", 5000, 4950, 5500),
    TEN_K("10k", 10000, 9900, 10900),
    HALF("half", 21097, 20890, 22000),
    MARATHON("marathon", 42195, 41770, 43500);

    private final String id;
    private final int metres;
    private final int fromMetres;
    private final int toMetres;

    RunDistance(String id, int metres, int fromMetres, int toMetres) {
        this.id = id;
        this.metres = metres;
        this.fromMetres = fromMetres;
        this.toMetres = toMetres;
    }

    /**
     * The distance a run counts for, with the ranges of the records query ({@code BETWEEN 4950 AND 5500}), or null
     * (26/12, for the assessment of a run against its record). {@code EveryRunDistanceIsInTheQueryTest} keeps the two in step.
     */
    public static RunDistance ofMetres(double metres) {
        for (RunDistance distance : values()) {
            if (metres >= distance.fromMetres && metres <= distance.toMetres) {
                return distance;
            }
        }
        return null;
    }

    /** The range of the records query, as {@code BETWEEN from AND to}. */
    public int fromMetres() {
        return fromMetres;
    }

    /** The range of the records query, as {@code BETWEEN from AND to}. */
    public int toMetres() {
        return toMetres;
    }

    /** Come si chiama nella query, nel database e nella chiave del messaggio: {@code 10k}. */
    public String id() {
        return id;
    }

    /** I metri, che sono l'ordine: dal più corto al più lungo, sempre. */
    public int metres() {
        return metres;
    }

    /** Mai {@code valueOf} su ciò che arriva da un modulo: una stringa inventata sarebbe un 500. */
    public static RunDistance from(String id) {
        if (id == null) {
            return null;
        }
        String wanted = id.strip().toLowerCase(Locale.ROOT);
        for (RunDistance distance : values()) {
            if (distance.id.equals(wanted)) {
                return distance;
            }
        }
        return null;
    }
}
