package app.myono.model;

import java.util.Locale;

/**
 * In che punto del viaggio si trova una settimana.
 *
 * <p><i>"Inserita la data dell'evento, l'AI scompone i mesi rimanenti in blocchi di periodizzazione
 * (Fase di Base, Costruzione, Picco, Tapering)."</i>
 *
 * <p>L'ordine delle costanti e' l'ordine nel tempo, e non e' decorativo: {@code ordinal()} e'
 * l'unico modo in cui il codice puo' chiedere "sono piu' avanti di prima?" senza una tabella
 * separata che qualcuno dimentichera' di aggiornare.
 */
public enum CyclePhase {

    /** Costruire il motore. Volume basso e facile, nessuna intensita' che lasci il segno. */
    BASE,

    /** Accumulo. E' qui che il volume sale, ed e' la fase piu' lunga delle quattro. */
    BUILD,

    /** Picco. Volume che smette di salire, intensita' alla velocita' di gara. */
    PEAK,

    /**
     * Scarico pre-gara.
     *
     * <p>L'unica fase che si conta dalla FINE e non dall'inizio, ed e' il motivo per cui tutto il
     * calcolo va a ritroso: lo scarico di una maratona sono tre settimane prima del giorno della
     * gara, qualunque sia la lunghezza del blocco. Contato in avanti, un blocco di dieci settimane e
     * uno di venti finirebbero con scarichi diversi, che e' esattamente l'errore che manda in gara
     * un atleta stanco.
     */
    TAPER;

    /** La chiave nel bundle: {@code cycle.phase.build} e le sue sorelle. */
    public String messageSuffix() {
        return name().toLowerCase(Locale.ROOT);
    }
}
