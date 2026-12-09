package app.myono.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * Le sei cose che Myono prende dal telefono (dal 09/12 anche il battito a riposo e la HRV, {@link #HEART}), ognuna con il suo interruttore sulla pagina «I tuoi consensi» (23/10).
 *
 * <p>Spenta, quella lettura si ferma, e quello che è già arrivato resta (Luca: «Ferma solo la lettura»). Lo spento sta in
 * {@code phone_reads_off} (V172), una riga per lettura; il consenso resta in {@code health_consents}, con la sua data, e
 * dal 25/10 ce n'è uno per lettura, dato dal suo interruttore (V175 ha dato alle calorie il loro). Le calorie viaggiano
 * dentro ai giorni dei passi (V168), e per questo si leggono solo con i passi accesi ({@link #needs}). Il GPS non ha un
 * consenso di Myono: lo chiede il telefono sulla pagina della corsa, e la posizione non lascia il telefono.
 */
public enum PhoneRead {

    STEPS("steps", "passi", "steps", "steps"),
    ENERGY("energy", "calorie", "energy", "flame"),
    SLEEP("sleep", "sonno", "sleep", "moon"),
    HEART("heart", "battito", "heart", "heart"),
    WORKOUTS("workouts", "allenamenti", "workouts", "pulse"),
    LOCATION("location", "gps", null, "pin");

    /**
     * Le letture con un consenso di Myono, cioè quelle che «Sincronizza» può leggere: tutte tranne il GPS. La carta di
     * Sincronizzazioni le confronta con quelle accese per dire «Per sincronizzare altro…» (25/10).
     */
    public static final java.util.List<PhoneRead> CONSENTED =
            Arrays.stream(values()).filter(read -> read.consentScope != null).toList();

    private final String id;
    private final String slug;
    private final String consentScope;
    private final String icon;

    PhoneRead(String id, String slug, String consentScope, String icon) {
        this.id = id;
        this.slug = slug;
        this.consentScope = consentScope;
        this.icon = icon;
    }

    /** L'icona della sua riga, da {@code fragments/icons}. */
    public String icon() {
        return icon;
    }

    /** Come si scrive in {@code phone_reads_off.what}, e come lo legge {@code health-sync.js}. */
    public String id() {
        return id;
    }

    /** La parola dell'indirizzo: {@code POST /consensi/passi}. */
    public String slug() {
        return slug;
    }

    /**
     * L'ambito di {@code health_consents} sotto cui si legge, o null per il GPS: senza quel consenso l'interruttore non
     * ha niente da spegnere, e la pagina lo disegna spento e fermo.
     */
    public String consentScope() {
        return consentScope;
    }

    /**
     * La lettura che deve essere accesa perché questa si faccia, o null. Le calorie stanno nella riga dei passi di ogni
     * giorno ({@code HealthStepsUpload.Day}): con i passi spenti non c'è una riga in cui scriverle.
     */
    public PhoneRead needs() {
        return this == ENERGY ? STEPS : null;
    }

    /** La lettura di un indirizzo, o vuoto: una parola che non è qui è un interruttore che non c'è. */
    public static Optional<PhoneRead> ofSlug(String slug) {
        return Arrays.stream(values()).filter(read -> read.slug.equals(slug)).findFirst();
    }

    /** La lettura di una riga del database, o vuoto per un valore che il {@code CHECK} non lascerebbe entrare. */
    public static Optional<PhoneRead> ofId(String id) {
        return Arrays.stream(values()).filter(read -> read.id.equals(id)).findFirst();
    }

    /** La chiave delle sue frasi: {@code consents.read.steps}. */
    public String messageKey() {
        return "consents.read." + id;
    }
}
