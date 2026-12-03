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

    SKI_ERG("own_skierg"),
    SLED_PUSH("Sled_Push"),
    SLED_PULL("own_sled_pull"),
    BURPEE_BROAD_JUMP("own_burpee_broad_jump"),
    ROWING("Rowing_Stationary"),
    FARMERS_CARRY("Farmers_Walk"),
    SANDBAG_LUNGES("own_sandbag_lunge"),
    WALL_BALLS("own_wall_ball");

    private final String exerciseId;

    HyroxStation(String exerciseId) {
        this.exerciseId = exerciseId;
    }

    /**
     * L'esercizio del catalogo che la stazione è: la sua immagine sulla riga del blocco (03/12, Luca: «per le stazioni nome
     * esercizio con foto da db di esercizi») e la strada inversa di {@code WorkoutCatalog.stationOf}, che la legge da qui.
     */
    public String exerciseId() {
        return exerciseId;
    }

    /**
     * Se la stazione si fa con ripetizioni o chili (V272, 03/12): tutte tranne i due ergometri, SkiErg e vogatore, che si
     * fanno a metri e a passo come la corsa. È la riga «Rip/kg» del blocco; quale delle due caselle c'è lo dicono
     * {@link #takesReps} e {@link #takesKilos}.
     */
    public boolean takesLoad() {
        return takesReps() || takesKilos();
    }

    /** Se si conta a ripetizioni: solo i wall ball. Le slitte, il carry, gli affondi e i burpee sono metri. */
    public boolean takesReps() {
        return this == WALL_BALLS;
    }

    /** Se ha un carico: le slitte, il carry, gli affondi con il sandbag e la palla dei wall ball. */
    public boolean takesKilos() {
        return this == SLED_PUSH || this == SLED_PULL || this == FARMERS_CARRY || this == SANDBAG_LUNGES
                || this == WALL_BALLS;
    }

    /** Se si misura a metri o a tempo: tutte tranne i wall ball, che sono solo ripetizioni. */
    public boolean takesAmount() {
        return this != WALL_BALLS;
    }

    /**
     * Se ha un passo: solo i due ergometri («2:05/500 m», o lo sforzo a parole). Su una slitta o sui burpee la casella del
     * passo era una scatola vuota (03/12, Luca: «cosa sono quei box vuoti?»).
     */
    public boolean takesPace() {
        return this == SKI_ERG || this == ROWING;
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
