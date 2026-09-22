package app.hybrx.dto;

import java.time.LocalDate;
import java.util.UUID;

import app.hybrx.model.AthleteResult;
import app.hybrx.model.SportType;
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
public record ResultView(UUID id, UUID eventId, LocalDate happenedOn, SportType sport,
        String durationAsWritten, java.math.BigDecimal distanceKm, Short averageHeartRate,
        java.math.BigDecimal elevationMetres, String note) {

    public static ResultView of(AthleteResult result) {
        return new ResultView(
                result.getId(),
                result.getEventId(),
                result.getHappenedOn(),
                result.getSport(),
                Durations.asWritten(result.getDurationSeconds()),
                result.getDistanceMetres() == null ? null
                        : result.getDistanceMetres().divide(java.math.BigDecimal.valueOf(1000),
                                2, java.math.RoundingMode.HALF_UP).stripTrailingZeros(),
                result.getAverageHeartRate(),
                result.getElevationMetres(),
                result.getNote());
    }

    /**
     * I chilometri come si scrivono: {@code 10}, non {@code 1E+1}.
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
     */
    public String distanceAsWritten() {
        return distanceKm == null ? null : distanceKm.toPlainString();
    }

    /** Il dislivello come si scrive: {@code 90}, non {@code 90.0}. Un metro non ha decimali. */
    public String elevationAsWritten() {
        return elevationMetres == null ? null
                : elevationMetres.stripTrailingZeros().toPlainString();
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
                || elevationMetres != null || note != null;
    }
}
