package app.myono.model;

import java.util.List;
import java.util.Locale;

/**
 * Le otto stazioni di Hyrox, nell'ordine in cui si incontrano in gara.
 *
 * <p>L'ORDINE È IL DATO. Non sono otto esercizi in un elenco: sono otto esercizi che arrivano dopo
 * un chilometro di corsa ciascuno, in questa sequenza, e la sequenza è metà della difficoltà —
 * gli affondi con il sandbag fanno un altro effetto se sono i settimi invece che i secondi. Un
 * allenamento di corsa compromessa che le pesca a caso allena un'altra gara.
 *
 * <p><i>"Campi di testo specifici per gli ostacoli o le stazioni (es. Wall Balls, Sled Pull)
 * associati alla frazione di corsa."</i> Associati alla frazione: è la ragione per cui stanno dentro
 * la seduta e non in una nota accanto.
 *
 * <p>I nomi restano in inglese in tutte e due le lingue, e non è una dimenticanza: «sled push» e
 * «wall balls» sono i nomi con cui la gara li chiama e con cui li chiama chi la prepara. Tradurli
 * sarebbe più corretto e meno utile.
 */
public enum HyroxStation {

    SKI_ERG,
    SLED_PUSH,
    SLED_PULL,
    BURPEE_BROAD_JUMP,
    ROWING,
    FARMERS_CARRY,
    SANDBAG_LUNGES,
    WALL_BALLS;

    /**
     * Se la stazione si fa con ripetizioni e chili (V272, 03/12): tutte tranne i due ergometri, SkiErg e vogatore, che si
     * fanno a metri e a passo come la corsa. Le slitte, il carry e gli affondi hanno i metri e il carico, i burpee i metri,
     * i wall ball le ripetizioni e la palla.
     */
    public boolean takesLoad() {
        return this != SKI_ERG && this != ROWING;
    }

    /** La chiave nel bundle: {@code programme.station.sled_push} e le sue sorelle. */
    public String messageSuffix() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Le prime {@code many}, dalla partenza.
     *
     * <p>Dalla partenza e non a caso: una seduta da quattro frazioni prova le prime quattro
     * stazioni, che è quello che si incontra nella prima metà di gara. Quando le frazioni diventano
     * otto la seduta È la gara, ed è il motivo per cui il picco ne ha otto.
     */
    public static List<HyroxStation> firstOfTheRace(int many) {
        int take = Math.max(0, Math.min(values().length, many));
        return List.of(values()).subList(0, take);
    }
}
