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

    /**
     * «4 MAG 2026», nella lingua dell'atleta.
     *
     * <p>Qui e non con {@code #temporals} nel template, che è la regola tenuta da
     * {@code TemplateTimeZoneTest}: quel formattatore stampa nel fuso del <b>server</b>, e una
     * data formattata dove non si vede il fuso è il genere di cosa che si scopre quando un atleta
     * in un altro paese legge il giorno sbagliato. Stesso formato e stesso metodo di
     * {@code AthleteEventView.dayLabel}.
     */
    public String dayLabel(java.util.Locale locale) {
        return java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy")
                .withLocale(locale).format(when).replace(".", "").toUpperCase(locale);
    }
}
