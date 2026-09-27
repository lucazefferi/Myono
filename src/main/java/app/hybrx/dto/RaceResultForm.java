package app.hybrx.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Il risultato di una gara come l'atleta l'ha scritto, prima di crederci: le tre caselle del tempo, i
 * km, la frequenza, il dislivello e le parole.
 *
 * <p>Nasce il 27/09 (taglio 8, D7). Prima <b>un numero che non si leggeva cancellava quello che c'era, in
 * silenzio</b>: il servizio riscrive ogni colonna con quello che legge, e «illeggibile vuol dire non
 * l'ha detto». Frequenza «300», km «21.1.1», dislivello «1 200» diventavano {@code NULL} sopra al valore
 * salvato; e «5.0» nelle ore - una casella numerica, che il browser lascia partire - spariva, così 1:47
 * diventava 0:47:00. Quella regola era un ragionamento scritto in un javadoc, non una richiesta; la
 * regola del 26/09 è un'altra: <i>un invio respinto torna com'era scritto, e un rifiuto non scrive
 * niente</i> ({@code src/main/resources/CLAUDE.md}).
 *
 * <p>Quindi la forma di ogni campo è una, scritta qui per la pagina (il {@code pattern}) e per il server
 * ({@link #readable()}), come {@link EffectiveTimeForm} e {@code SetFields}: quello che il campo lascia
 * partire il server lo legge, quello che il campo ferma il server lo rifiuta con la stessa frase. E le
 * tre caselle arrivano qui <b>come scritte</b>: comporle prima in «h:mm:ss» (com'era) vuol dire che il
 * servizio non vede più «5.0» (critica al piano, E2).
 *
 * <p>Serializzabile perché un rifiuto viaggia nel flash, cioè nella sessione.
 */
public record RaceResultForm(String hours, String minutes, String seconds, String distanceKm,
        String heartRate, String elevation, String note) implements java.io.Serializable {

    /** I km: da 0 a 1000, fino a tre decimali, la virgola o il punto. «1.500» sono 1,5 km. */
    public static final String DISTANCE_PATTERN = "1000([.,]0{1,2})?|[0-9]{1,3}([.,][0-9]{1,3})?";
    /** La frequenza media: da 30 a 250 battiti, interi (i limiti della colonna). */
    public static final String HEART_RATE_PATTERN = "250|2[0-4][0-9]|1[0-9]{2}|[3-9][0-9]";
    /**
     * Il dislivello: da 0 a 30000 metri, al più un decimale, che la colonna tiene ({@code NUMERIC(6,1)}):
     * un «1200,5» già salvato torna nel campo e deve lasciar salvare (critica al piano, R3).
     */
    public static final String ELEVATION_PATTERN = "30000|[12]?[0-9]{1,4}([.,][0-9])?";

    private static final Pattern DISTANCE = Pattern.compile(DISTANCE_PATTERN);
    private static final Pattern HEART_RATE = Pattern.compile(HEART_RATE_PATTERN);
    private static final Pattern ELEVATION = Pattern.compile(ELEVATION_PATTERN);

    /** Le tre caselle del tempo, con la loro forma. */
    private EffectiveTimeForm time() {
        return new EffectiveTimeForm(hours, minutes, seconds);
    }

    /**
     * Se ogni campo è vuoto o ha la sua forma, e sta nella sua misura. Il testo com'è, senza togliere gli
     * spazi, e solo cifre ASCII: la forma della pagina, che il convertitore dei decimali non sa (legge
     * anche «٦٢» e «+62»).
     */
    public boolean readable() {
        return time().readable()
                && fits(distanceKm, DISTANCE, TextLimits.RESULT_DISTANCE_KM)
                && fits(heartRate, HEART_RATE, TextLimits.RESULT_HEART_RATE)
                && fits(elevation, ELEVATION, TextLimits.RESULT_ELEVATION);
    }

    /**
     * Il modulo come torna nel flash di un rifiuto: ogni campo tagliato a un carattere più della sua
     * misura, così un campo illeggibile resta illeggibile e la sessione non porta quello che è arrivato
     * (la regola di S-201); le parole alla loro misura.
     */
    public RaceResultForm forTheFlash() {
        EffectiveTimeForm time = time().forTheFlash();
        return new RaceResultForm(time.hours(), time.minutes(), time.seconds(),
                cut(distanceKm, TextLimits.RESULT_DISTANCE_KM + 1),
                cut(heartRate, TextLimits.RESULT_HEART_RATE + 1),
                cut(elevation, TextLimits.RESULT_ELEVATION + 1),
                cut(note, TextLimits.RESULT_NOTE));
    }

    /** I secondi, o null con le tre caselle vuote o a zero. Si chiede a un modulo {@link #readable()}. */
    public Integer durationSeconds() {
        Integer total = time().totalSeconds();
        return total == null || total < 1 ? null : total;
    }

    /** I km in metri, come li tiene {@code activities}; null se non scritti. */
    public BigDecimal distanceMetres() {
        return blank(distanceKm) ? null
                : Decimals.parse(distanceKm).multiply(BigDecimal.valueOf(1000))
                        .setScale(1, RoundingMode.HALF_UP);
    }

    /** I battiti, o null. */
    public Short averageHeartRate() {
        return blank(heartRate) ? null : Short.valueOf(heartRate);
    }

    /** I metri di dislivello, o null. */
    public BigDecimal elevationMetres() {
        return blank(elevation) ? null : Decimals.parse(elevation);
    }

    /** Le parole, senza gli spazi ai bordi e alla loro misura; null se non ce ne sono. */
    public String cleanNote() {
        return TextLimits.clip(note, TextLimits.RESULT_NOTE);
    }

    private static boolean fits(String typed, Pattern form, int most) {
        return blank(typed) || (typed.length() <= most && form.matcher(typed).matches());
    }

    private static boolean blank(String typed) {
        return typed == null || typed.isEmpty();
    }

    private static String cut(String typed, int most) {
        return typed == null || typed.length() <= most ? typed : typed.substring(0, most);
    }

    /**
     * Un risultato respinto, <b>legato alla sua gara</b>: la frase e i valori scritti si mostrano solo nel
     * foglio (o nella piega) di quella gara. Senza la chiave, sullo storico ogni foglio della pagina
     * rende gli stessi campi: dieci frasi, e i numeri scritti per la gara A precompilati nella gara B -
     * salvando B, li scriveva su B (critica al piano, E3).
     *
     * @param eventId la gara a cui era rivolto
     * @param error la chiave della frase
     * @param form quello che si era scritto, già tagliato per il flash
     */
    public record Refused(UUID eventId, String error, RaceResultForm form) implements java.io.Serializable {

        /** Vero per la gara con questo id, e per nessun'altra. */
        public boolean isFor(UUID event) {
            return eventId != null && eventId.equals(event);
        }
    }
}
