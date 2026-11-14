package app.myono.util;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Una cosa da dire una volta per finestra, e non a ogni giro: un allarme nel registro.
 *
 * <p>Nato il 14/11 per i tetti del modello: una riga al tetto della piattaforma per ogni chiamata rifiutata erano
 * centinaia di righe in un'ora, quando ormai il coach era spento per tutti, e il credito del fornitore finito non lo
 * diceva nessuna riga. Un allarme che si ripete a ogni richiesta seppellisce sé stesso; uno che non c'è non si legge.
 *
 * <p>In memoria, e un deploy la ricomincia: al più una riga in più per deploy, un prezzo piccolo rispetto a una tabella
 * per due righe di registro. Le chiavi sono un pugno di nomi fissi scritti nel codice, mai un atleta: la mappa non cresce.
 */
public final class OncePerWindow {

    private final Duration window;
    private final ConcurrentHashMap<String, Instant> lastSaid = new ConcurrentHashMap<>();

    public OncePerWindow(Duration window) {
        this.window = window;
    }

    /**
     * Se è la prima volta in questa finestra: vero una volta, e di nuovo solo quando la finestra dall'ultima è passata.
     * Due richieste nello stesso istante ne vedono vera una sola.
     */
    public boolean firstSince(String key, Instant now) {
        boolean[] first = {false};
        lastSaid.compute(key, (name, said) -> {
            if (said != null && said.isAfter(now.minus(window))) {
                return said;
            }
            first[0] = true;
            return now;
        });
        return first[0];
    }
}
