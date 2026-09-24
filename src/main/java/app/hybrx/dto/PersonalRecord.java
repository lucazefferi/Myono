package app.hybrx.dto;

import java.time.LocalDate;

import app.hybrx.service.Durations;

/**
 * Il miglior tempo su una distanza, con il giorno in cui è stato fatto.
 *
 * @param distance la distanza canonica: {@code 5k}, {@code 10k}, {@code half}, {@code marathon}
 * @param seconds il tempo
 * @param when il giorno
 * @param declared vero quando viene da un risultato dichiarato dall'atleta invece che
 *     dall'orologio. <b>È una distinzione che si vede</b>: il tempo ufficiale di una gara e quello
 *     che segna il GPS non coincidono quasi mai, e un record che non dice da dove viene è un record
 *     che qualcuno contesterà guardando l'orologio.
 */
public record PersonalRecord(String distance, int seconds, LocalDate when, boolean declared) {

    /** Il tempo come si legge, {@code 42:07}. Qui e non nel template: è una conversione. */
    public String timeAsWritten() {
        return Durations.asWritten(seconds);
    }
}
