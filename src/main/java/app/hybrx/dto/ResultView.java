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
