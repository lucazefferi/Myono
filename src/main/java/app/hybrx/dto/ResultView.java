package app.hybrx.dto;

import app.hybrx.model.AthleteResult;
import app.hybrx.service.Durations;

/**
 * Un risultato come lo legge una schermata: già in numeri leggibili, e senza l'entità dietro.
 *
 * <p>Il tempo arriva già scritto {@code 1:42:07} e la distanza già in chilometri, perché sono
 * conversioni e non decorazioni: fatte nel template diventano un calcolo che vive nella vista, e
 * ripetuto in ogni schermata che mostra un risultato.
 *
 * @param durationAsWritten il tempo come si legge, o null
 * @param distanceKm i chilometri, o null
 */
public record ResultView(String durationAsWritten, java.math.BigDecimal distanceKm,
        Short averageHeartRate, java.math.BigDecimal elevationMetres, String note, Test test) {

    /** Una gara, o un test senza i campi suoi: la forma di prima del 03/11. */
    public ResultView(String durationAsWritten, java.math.BigDecimal distanceKm, Short averageHeartRate,
            java.math.BigDecimal elevationMetres, String note) {
        this(durationAsWritten, distanceKm, averageHeartRate, elevationMetres, note, null);
    }

    /**
     * Quello che un test misura in più (03/11): il secondo tempo del nuoto e le alzate del test di forza, per riaprire il
     * modulo con i numeri scritti.
     */
    public record Test(Integer splitSeconds, java.math.BigDecimal squatKg, Short squatReps, java.math.BigDecimal benchKg,
            Short benchReps, java.math.BigDecimal deadliftKg, Short deadliftReps) {

        public Integer splitMinutesPart() {
            return splitSeconds == null ? null : splitSeconds / 60;
        }

        public Integer splitSecondsPart() {
            return splitSeconds == null ? null : splitSeconds % 60;
        }

        /** «75,5»: i chili come si scrivono, con la virgola della lingua. */
        public static String kg(java.math.BigDecimal kg, java.util.Locale locale) {
            return kg == null ? null : inTheLanguage(kg.stripTrailingZeros().toPlainString(), locale);
        }
    }

    public static ResultView of(AthleteResult result) {
        return new ResultView(
                Durations.asWritten(result.getDurationSeconds()),
                result.getDistanceMetres() == null ? null
                        : result.getDistanceMetres().divide(java.math.BigDecimal.valueOf(1000),
                                2, java.math.RoundingMode.HALF_UP).stripTrailingZeros(),
                result.getAverageHeartRate(),
                result.getElevationMetres(),
                result.getNote(),
                new Test(result.getSplitSeconds(), result.getSquatKg(), result.getSquatReps(), result.getBenchKg(),
                        result.getBenchReps(), result.getDeadliftKg(), result.getDeadliftReps()));
    }

    /**
     * I chilometri come si scrivono, nella lingua dell'atleta: {@code 10}, non {@code 1E+1}; {@code 21,1} e
     * non {@code 21.1}.
     *
     * <p><b>Il difetto era vero e si vedeva:</b> scritto 10, salvato, e sulla riga usciva
     * <i>«1E+1 km»</i>. {@code stripTrailingZeros()} su {@code 10.00} dà un {@code BigDecimal} con
     * scala <b>negativa</b> — mantissa 1, esponente 1 — e {@code toString()} di una scala negativa
     * è la notazione scientifica. Non è un caso limite: succede per ogni distanza tonda, cioè per
     * 5, 10, 20 km, che sono le gare che si corrono.
     *
     * <p>{@code toPlainString()} è la risposta, e va messa <b>qui</b> e non nel template: una
     * conversione in una vista è una conversione che vive nella vista, e il prossimo posto che
     * stampa questo numero ricasca nello stesso buco. Gli altri numeri di questo progetto lo fanno
     * già così — {@code GymRecord.loadAsWritten}, {@code RecordMeasure.format}.
     *
     * <p><b>E con la virgola</b> (verifica col dito del taglio 8, 27/09): sulla riga dello storico e di
     * «Gare, eventi e obiettivi» si leggeva «5.5 KM», e nel campo «21.1», accanto al «62,5 kg» dei record -
     * <i>«il valore si scrive come si legge»</i>, e la virgola della casa (Luca, 26/09: <i>«virgola ok»</i>).
     * Il server legge le due forme ({@link RaceResultForm#DISTANCE_PATTERN}), quindi salvare il foglio senza
     * toccarlo non cambia niente.
     *
     * @param locale la lingua dell'atleta, che sceglie il separatore dei decimali
     */
    public String distanceAsWritten(java.util.Locale locale) {
        return distanceKm == null ? null : inTheLanguage(distanceKm.toPlainString(), locale);
    }

    /**
     * Il dislivello come si scrive: {@code 90}, non {@code 90.0}, e {@code 120,5} nella lingua dell'atleta.
     * Come i chilometri, qui sopra: il server legge anche la virgola ({@link RaceResultForm#ELEVATION_PATTERN}).
     */
    public String elevationAsWritten(java.util.Locale locale) {
        return elevationMetres == null ? null
                : inTheLanguage(elevationMetres.stripTrailingZeros().toPlainString(), locale);
    }

    /** Il punto di {@code toPlainString} nel separatore dei decimali di questa lingua, come {@code RecordMine.typedFor}. */
    private static String inTheLanguage(String plain, java.util.Locale locale) {
        return plain.replace('.', java.text.DecimalFormatSymbols.getInstance(locale).getDecimalSeparator());
    }

    /**
     * Le tre caselle del tempo: ore, minuti, secondi.
     *
     * <p>Il modulo lo chiede in tre — <i>«in tutte le sezioni in cui va inserito un tempo deve
     * essere h:m:s»</i> — e quando c'è già un risultato le tre arrivano piene. Qui e non nel
     * template: dividere per 3600 è una conversione.
     */
    public Integer hours() {
        Integer total = totalSeconds();
        return total == null ? null : total / 3600;
    }

    public Integer minutes() {
        Integer total = totalSeconds();
        return total == null ? null : (total % 3600) / 60;
    }

    public Integer seconds() {
        Integer total = totalSeconds();
        return total == null ? null : total % 60;
    }

    /** I secondi, riletti dal tempo già scritto: è l'unica forma che questo DTO porta. */
    private Integer totalSeconds() {
        return Durations.secondsFrom(durationAsWritten);
    }

    /** Vero quando c'è almeno un numero: un risultato senza niente dentro non si disegna. */
    public boolean saysAnything() {
        return durationAsWritten != null || distanceKm != null || averageHeartRate != null
                || elevationMetres != null || note != null
                || (test != null && (test.splitSeconds() != null || test.squatKg() != null || test.benchKg() != null
                        || test.deadliftKg() != null));
    }
}
