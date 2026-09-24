package app.hybrx.dto;

import java.time.LocalDate;

import app.hybrx.service.Durations;

/**
 * Il miglior tempo su una distanza, con il giorno in cui è stato fatto.
 *
 * @param distance la distanza canonica: {@code 5k}, {@code 10k}, {@code half}, {@code marathon}
 * @param seconds il tempo
 * @param when il giorno
 * @param origin da dove viene: {@link #DETECTED} l'orologio, {@link #RACE} un risultato di gara
 *     dichiarato dall'atleta, {@link #MANUAL} un allenamento scritto a mano. <b>È una distinzione che
 *     si vede</b>: il tempo ufficiale di una gara e quello che segna il GPS non coincidono quasi
 *     mai, e un record che non dice da dove viene è un record che qualcuno contesterà guardando
 *     l'orologio. Era un sì/no, e una corsa scritta a mano risultava «Rilevato» (scan, giro 3,
 *     S-170). Non {@code hand}: quello è il record scritto fra i propri, e una riga che lo dice il
 *     nascondiglio la salta - la X su una corsa a mano non toglieva niente (scan, giro 4).
 */
public record PersonalRecord(String distance, int seconds, LocalDate when, String origin) {

    /**
     * Da dove viene un numero di record: il suffisso della chiave {@code records.from.*}, scritto qui
     * una volta. Le usano la query dei record, il servizio e {@code RecordRow};
     * {@code EveryRecordOriginHasItsWordsTest} vuole la chiave per ognuna, nelle due lingue.
     */
    public static final String DETECTED = "detected";
    public static final String RACE = "race";
    public static final String MANUAL = "manual";
    /** Il record che l'atleta ha scritto fra i propri: la matita lo corregge, la X lo toglie. */
    public static final String HAND = "hand";

    /** Tutte, per la prova delle chiavi. */
    public static final java.util.List<String> ORIGINS = java.util.List.of(DETECTED, RACE, MANUAL, HAND);

    /** Il tempo come si legge, {@code 42:07}. Qui e non nel template: è una conversione. */
    public String timeAsWritten() {
        return Durations.asWritten(seconds);
    }
}
