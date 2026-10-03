package app.hybrx.model;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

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
 * <p><b>Più di uno, da quando Luca l'ha chiesto.</b> Fino al 03/10 era uno solo, ed era voluto: una casella per
 * ognuno, si diceva, lascerebbe scegliere «powerlifter e maratoneta», che è un modo di non rispondere, e chi fa
 * davvero tutte e due è un ibrido - infatti quella voce c'è ed è la prima. Luca l'ha rovesciata il 03/10:
 * <i>«sotto la domanda che atleta sei che è facoltativa deve esserci la possibilità di spuntare più discipline
 * contemporaneamente»</i>. Chi si dice ibrido e corridore lo dice, e il coach legge tutte e due le parole
 * ({@code users.athlete_types}, V128); nessuna spunta vuol dire «non l'ha detto».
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

    /**
     * Le spunte, da quello che arriva o da quello che è salvato: ogni parola letta con {@link #fromId}, quindi
     * una sconosciuta o vuota si lascia cadere come lì (la forma della casa: una richiesta scritta a mano non
     * può mettere nel prompt un'etichetta che l'atleta non ha scelto), una ripetuta conta una volta, e
     * l'ordine è quello dell'elenco e non quello d'arrivo - la riga del profilo e il prompt dicono le stesse
     * spunte nello stesso ordine. Null è nessuna.
     */
    public static List<AthleteType> fromIds(String... ids) {
        if (ids == null) {
            return List.of();
        }
        Set<AthleteType> ticked = EnumSet.noneOf(AthleteType.class);
        for (String id : ids) {
            fromId(id).ifPresent(ticked::add);
        }
        return List.copyOf(ticked);
    }

    /**
     * Le spunte come viaggiano in un modulo e nella mappa di quello che è stato scritto: gli id separati da una
     * virgola, «hybrid,runner». Una stringa e non un elenco perché il profilo e la configurazione tengono
     * ogni campo scritto come testo ({@code ProfileController.asTyped}); nessun id contiene una virgola.
     */
    public static List<AthleteType> fromJoined(String joined) {
        return joined == null ? List.of() : fromIds(joined.split(","));
    }

    /** Il contrario di {@link #fromJoined}: gli id nell'ordine dell'elenco, vuoto per nessuna spunta. */
    public static String joined(Collection<AthleteType> types) {
        return types.stream().sorted().map(AthleteType::id).collect(Collectors.joining(","));
    }
}
