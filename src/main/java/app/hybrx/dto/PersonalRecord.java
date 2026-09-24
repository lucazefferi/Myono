package app.hybrx.dto;

import java.time.LocalDate;

import app.hybrx.service.Durations;

/**
 * Il miglior tempo su una distanza, con il giorno in cui è stato fatto.
 *
 * @param distance la distanza canonica: {@code 5k}, {@code 10k}, {@code half}, {@code marathon}
 * @param seconds il tempo
 * @param when il giorno
 * @param origin da dove viene: {@code detected} l'orologio, {@code race} un risultato di gara
 *     dichiarato dall'atleta, {@code hand} un allenamento scritto a mano. <b>È una distinzione che
 *     si vede</b>: il tempo ufficiale di una gara e quello che segna il GPS non coincidono quasi
 *     mai, e un record che non dice da dove viene è un record che qualcuno contesterà guardando
 *     l'orologio. Era un sì/no, e una corsa scritta a mano risultava «Rilevato» (scan, giro 3,
 *     S-170).
 */
public record PersonalRecord(String distance, int seconds, LocalDate when, String origin) {

    /** Il tempo come si legge, {@code 42:07}. Qui e non nel template: è una conversione. */
    public String timeAsWritten() {
        return Durations.asWritten(seconds);
    }
}
