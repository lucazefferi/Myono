package app.myono.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Le correzioni che l'atleta può chiedere su una settimana del programma.
 *
 * <p>Quattro, più «non correggere niente, volevo solo dirtelo». Sono poche <b>di proposito</b>: ogni
 * voce è una cosa che il generatore sa davvero rifare, subito e in modo prevedibile. Un elenco più
 * lungo — "meno ripetute", "sposta il lungo", "più forza" — sarebbe un elenco di promesse, e una
 * promessa non mantenuta in un modulo di feedback si paga due volte, perché l'atleta smette anche di
 * usare le voci che funzionavano.
 *
 * <p>Tutte e quattro spostano un <em>ingresso</em> del calcolo, mai il risultato. È la differenza fra
 * una correzione che si capisce — abbasso il volume, tutto il resto resta com'era — e una
 * rigenerazione, dove cambia tutto e l'atleta non sa più cosa ha ottenuto.
 */
public enum ProgrammeAdjustment {

    /** Troppo. Il fattore di volume scende di un gradino e le dodici settimane si riscrivono. */
    LESS_VOLUME,

    /** Poco. Lo stesso gradino nell'altro verso. */
    MORE_VOLUME,

    /** Un giorno in meno a settimana: la forma si accorcia e le sedute si ridistribuiscono. */
    FEWER_DAYS,

    /** Un giorno in più. */
    MORE_DAYS,

    /**
     * Nessuna correzione: l'atleta ha solo scritto qualcosa.
     *
     * <p>Esiste perché il modulo deve poter essere spedito con la sola nota. Senza, chi vuole dire
     * <i>"il giovedì ho il turno di notte"</i> è costretto a premere una correzione che non voleva, e
     * il programma cambia per un motivo che nessuno ha chiesto.
     */
    NOTE_ONLY;

    /** Di quanto si muove il fattore di volume a ogni pressione. */
    public static final java.math.BigDecimal VOLUME_STEP = new java.math.BigDecimal("0.10");

    public boolean movesVolume() {
        return this == LESS_VOLUME || this == MORE_VOLUME;
    }

    public boolean movesDays() {
        return this == FEWER_DAYS || this == MORE_DAYS;
    }

    public String messageSuffix() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<ProgrammeAdjustment> fromId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String trimmed = id.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(one -> one.name().equals(trimmed)).findFirst();
    }
}
