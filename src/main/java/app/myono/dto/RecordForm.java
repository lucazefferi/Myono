package app.myono.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.regex.Pattern;

/**
 * Un record come l'atleta l'ha scritto in un foglio di {@code /storico/record}, prima di crederci.
 *
 * <p>Nasce il 27/09 (taglio 8), per due difetti. <b>Il foglio «+» mandava {@code value} due volte</b>
 * (critica al piano, E1): il carico e la distanza si chiamavano tutti e due {@code value}, lo script
 * svuotava quello nascosto ma il browser lo mandava lo stesso, e Spring unisce i valori ripetuti con la
 * virgola - «,1500» per un nuoto da 1500 m, letto 0,15 m e salvato; «62,5,» per una panca, illeggibile e
 * perso. Adesso i due campi hanno due nomi, {@link #load} e {@link #metres}, e il numero lo sceglie
 * l'area. E <b>un record respinto spariva in silenzio</b> (D4): «110 kg» nel carico, o il foglio di un
 * record calcolato salvato con la sola data, tornavano alla carta come salvati.
 *
 * <p>La forma di ogni campo è una, per la pagina ({@code pattern}) e per il server ({@link #readable()}),
 * come {@link EffectiveTimeForm}: il carico è quello del tracker ({@code SetFields.WEIGHT_PATTERN}, 0-1000
 * con la virgola), la distanza in metri fino a un milione con due decimali (niente «1.500» letto 1,5 m),
 * il tempo le tre caselle del tempo effettivo.
 *
 * <p>Serializzabile perché un rifiuto viaggia nel flash, cioè nella sessione.
 *
 * @param area       l'area, come la manda il modulo
 * @param label      il nome scritto (le aree senza un elenco chiuso), o il nome della riga
 * @param distance   la distanza del menu (la corsa)
 * @param load       il carico, dove l'area è a carico
 * @param metres     la distanza in metri, dove l'area è a distanza
 * @param hours      le ore, dove l'area è a tempo
 * @param minutes    i minuti
 * @param seconds    i secondi
 * @param achievedOn il giorno della prestazione, o null
 */
public record RecordForm(String area, String label, String distance, String load, String metres,
        String hours, String minutes, String seconds, LocalDate achievedOn) implements java.io.Serializable {

    /** Il carico: la forma del tracker, da 0 a 1000 kg con la virgola. */
    public static final String LOAD_PATTERN = SetFields.WEIGHT_PATTERN;
    /** La distanza in metri: fino a un milione, due decimali al più, la virgola o il punto. */
    public static final String METRES_PATTERN = "1000000([.,]0{1,2})?|[0-9]{1,6}([.,][0-9]{1,2})?";
    /** Un nome che non sia fatto di soli spazi: il campo {@code required} li lascia partire. */
    public static final String NAME_PATTERN = ".*\\S.*";

    private static final Pattern LOAD = Pattern.compile(LOAD_PATTERN);
    private static final Pattern METRES = Pattern.compile(METRES_PATTERN);

    /** Il carico più alto: il tetto del tracker. */
    private static final BigDecimal MOST_KG = SetFields.MAX_WEIGHT_KG;
    /** La distanza più lunga, in metri. */
    private static final BigDecimal MOST_METRES = BigDecimal.valueOf(1_000_000);
    /** Il tempo più lungo: un giorno. */
    private static final int MOST_SECONDS = 24 * 3600;

    private EffectiveTimeForm time() {
        return new EffectiveTimeForm(hours, minutes, seconds);
    }

    /**
     * Se ogni campo di numero è vuoto o ha la sua forma. Tutti, anche quelli che l'area non legge: senza
     * script si vedono tutti, e un campo con la forma sbagliata il browser l'avrebbe fermato comunque.
     */
    public boolean readable() {
        return time().readable() && fits(load, LOAD) && fits(metres, METRES);
    }

    /**
     * Il numero di questa misura, o null quando non è scritto o non è un record possibile (zero, oltre
     * il tetto). Si chiede a un modulo {@link #readable()}.
     */
    public BigDecimal numberFor(app.myono.model.RecordMeasure measure) {
        return switch (measure) {
            case TIME -> {
                Integer total = time().totalSeconds();
                yield total == null || total < 1 || total > MOST_SECONDS ? null : BigDecimal.valueOf(total);
            }
            case LOAD -> positive(load, MOST_KG);
            case DISTANCE -> positive(metres, MOST_METRES);
        };
    }

    /**
     * Il modulo come torna nel flash di un rifiuto: il nome alla sua misura, ogni numero tagliato a un
     * carattere più della sua, così resta illeggibile, e la sessione non porta quello che è arrivato.
     */
    public RecordForm forTheFlash() {
        EffectiveTimeForm time = time().forTheFlash();
        return new RecordForm(cut(area, 16), cut(label, TextLimits.RECORD_LABEL), cut(distance, 16),
                cut(load, TextLimits.RECORD_VALUE + 1), cut(metres, TextLimits.RECORD_VALUE + 1),
                time.hours(), time.minutes(), time.seconds(), achievedOn);
    }

    /**
     * I metri di una distanza piu' lunga, dalle due caselle del foglio: i chilometri e le centinaia di metri (Luca, 05/10:
     * <i>«Distanza più lunga due box con placeholder "km" unità e "m" in centinaia»</i>). La casella dei metri, quando
     * e' scritta, vince: e' quella del nuoto. Quello che non ha la forma torna come testo illeggibile, cosi' il foglio si
     * rifiuta con la frase invece di salvare dodici metri al posto di dodici chilometri.
     *
     * @return i metri come testo, null se le due caselle sono vuote o a zero
     */
    public static String metresFrom(String metres, String km, String hundreds) {
        if (!blank(metres) || (blank(km) && blank(hundreds))) {
            return metres;
        }
        String k = km == null ? "" : km.strip();
        String h = hundreds == null ? "" : hundreds.strip();
        if (!k.isEmpty() && !KM.matcher(k).matches() || !h.isEmpty() && !HUNDREDS.matcher(h).matches()) {
            return "?";
        }
        int total = (k.isEmpty() ? 0 : Integer.parseInt(k)) * 1000 + (h.isEmpty() ? 0 : Integer.parseInt(h));
        return total == 0 ? null : String.valueOf(total);
    }

    /** I chilometri di una distanza piu' lunga: fino a 999. */
    public static final String KM_PATTERN = "[0-9]{1," + TextLimits.RECORD_KM + "}";
    private static final Pattern KM = Pattern.compile(KM_PATTERN);
    private static final Pattern HUNDREDS = Pattern.compile("[0-9]00|0");

    private static BigDecimal positive(String typed, BigDecimal most) {
        if (blank(typed)) {
            return null;
        }
        BigDecimal value = Decimals.parse(typed);
        return value.signum() > 0 && value.compareTo(most) <= 0 ? value : null;
    }

    private static boolean fits(String typed, Pattern form) {
        return blank(typed) || (typed.length() <= TextLimits.RECORD_VALUE && form.matcher(typed).matches());
    }

    private static boolean blank(String typed) {
        return typed == null || typed.isEmpty();
    }

    private static String cut(String typed, int most) {
        return typed == null || typed.length() <= most ? typed : typed.substring(0, most);
    }

    /**
     * Un record respinto, e il foglio da cui è partito: quello di una riga (l'area e il nome della riga,
     * la chiave con cui i moduli legano i record) o quello d'aggiunta. <b>Per nome e non per posizione</b>:
     * la palestra è ordinata per carico, e un massimale rilevato fra la resa e l'invio sposta le righe -
     * riaperto per indice, i valori finivano nel foglio di un altro esercizio (critica al piano, E9).
     *
     * @param row   il nome della riga ({@code RecordRow.name()}), o null per il foglio d'aggiunta
     * @param error la chiave della frase
     * @param form  quello che si era scritto, già tagliato
     */
    public record Refused(String row, String error, RecordForm form) implements java.io.Serializable {

        /** Vero per il foglio di questa riga di quest'area. */
        public boolean isFor(String areaId, String rowName) {
            return row != null && row.equals(rowName) && form.area() != null && form.area().equals(areaId);
        }

        /** Vero per il foglio d'aggiunta. */
        public boolean isForTheNewOne() {
            return row == null;
        }
    }
}
