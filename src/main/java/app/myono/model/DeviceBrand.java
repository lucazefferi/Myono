package app.myono.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * La marca dell'app o dell'orologio che ha registrato un allenamento arrivato dal telefono (05/12, Luca: <i>«Etichetta
 * myono+salute o myono+garmin, myono+suunto ecc»</i>). La riga dello storico e la carta «Dall'orologio» dicono «Garmin»
 * o «Myono+Garmin» invece del magazzino generico.
 *
 * <p>Un elenco chiuso, e solo lui. Il 24/09 (scan S-164) il telefono ha smesso di mandare l'app che aveva scritto
 * l'allenamento: <i>«quale app usa l'atleta è un dato in più da non chiedere»</i>, e l'identificativo grezzo dell'app
 * (un bundle id, un pacchetto Android) diceva anche le app di nessuno. Luca il 05/12 lo riapre per l'etichetta, e solo
 * così: il telefono riconosce la marca dal nome dell'app e manda una di queste chiavi o niente; il server accetta solo
 * queste ({@link #PATTERN} sul corpo, il CHECK di V274 sulla colonna), e l'identificativo dell'app non lascia il
 * telefono. Le stesse chiavi stanno nei due plugin e in {@code health-sync.js}: {@code TheBrandsAreOneListTest}.
 */
public enum DeviceBrand {
    GARMIN("garmin"),
    SUUNTO("suunto"),
    POLAR("polar"),
    COROS("coros"),
    WAHOO("wahoo"),
    APPLE_WATCH("apple_watch"),
    STRAVA("strava"),
    ZWIFT("zwift");

    /** Le chiavi, per la validazione del corpo: una costante perché un'annotazione la vuole tale. */
    public static final String PATTERN = "garmin|suunto|polar|coros|wahoo|apple_watch|strava|zwift";

    private final String id;

    DeviceBrand(String id) {
        this.id = id;
    }

    /** La chiave che viaggia e che si salva: {@code garmin}, {@code apple_watch}. */
    public String id() {
        return id;
    }

    /** La marca di una chiave, o vuoto per tutto quello che non è nell'elenco (null compreso). */
    public static Optional<DeviceBrand> ofId(String id) {
        return Arrays.stream(values()).filter(brand -> brand.id.equals(id)).findFirst();
    }
}
