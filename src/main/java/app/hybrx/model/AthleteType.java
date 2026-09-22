package app.hybrx.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Che atleta è, detto da lui.
 *
 * <p>Chiesto così: <i>«l'utente nel profilo deve poter selezionare anche il tipo di atleta che è:
 * se si definisce un atleta ibrido, se si definisce un powerlifter, se si definisce un bodybuilder,
 * se si definisce un corridore, eccetera»</i>.
 *
 * <p><b>Non è la stessa cosa delle discipline</b>, e per questo è un campo in più e non uno al loro
 * posto. Le discipline dicono <i>cosa fa</i> — corsa il martedì, palestra il giovedì — e si leggono
 * dal calendario. Questo dice <i>come si considera</i>, ed è la cosa che decide il tono: due atleti
 * che corrono e vanno in palestra allo stesso modo vogliono sentirsi dire cose diverse se uno è un
 * powerlifter che corre per il fiato e l'altro un maratoneta che fa pesi per non rompersi.
 *
 * <p><b>Uno solo, ed è voluto.</b> Una casella per ognuno lascerebbe scegliere «powerlifter e
 * maratoneta», che è un modo di non rispondere: chi fa davvero tutte e due è un ibrido, e infatti
 * quella voce c'è ed è la prima.
 *
 * <p>Facoltativo: chi non si riconosce in nessuna non deve inventarsi un'etichetta per passare
 * avanti, e il coach in quel caso non dice niente invece di indovinare.
 */
public enum AthleteType {

    /** Forza e resistenza insieme: è il tipo di atleta per cui questa applicazione è nata. */
    HYBRID("hybrid"),

    /** Corsa: strada, trail, pista. Il ferro, quando c'è, è al servizio della corsa. */
    RUNNER("runner"),

    /** Hyrox e le gare funzionali: stazioni e corsa, cronometro unico. */
    HYROX("hyrox"),

    /** CrossFit e allenamento funzionale misto. */
    CROSSFIT("crossfit"),

    /** Panca, squat, stacco: il massimale è il risultato. */
    POWERLIFTER("powerlifter"),

    /** Ipertrofia e composizione: il risultato è come cambia il corpo. */
    BODYBUILDER("bodybuilder"),

    /** Nuoto, bici e corsa insieme. */
    TRIATHLETE("triathlete"),

    /** Si allena per stare bene, senza una specialità. */
    FITNESS("fitness"),

    /** Qualcos'altro: c'è sempre, o l'elenco diventa una gabbia. */
    OTHER("other");

    private final String id;

    AthleteType(String id) {
        this.id = id;
    }

    /** Il valore salvato e il segmento della chiave dei messaggi, che sono la stessa stringa. */
    public String id() {
        return id;
    }

    /** Il suffisso della chiave nei messaggi, derivato invece che battuto due volte. */
    public String messageSuffix() {
        return id;
    }

    /**
     * Da quello che arriva dal modulo.
     *
     * <p>Vuoto o sconosciuto è <i>niente</i> e non un valore di ripiego: un tipo inventato dal
     * server finirebbe nel prompt come se l'avesse detto l'atleta.
     */
    public static Optional<AthleteType> fromId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String wanted = id.strip().toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(type -> type.id.equals(wanted)).findFirst();
    }
}
