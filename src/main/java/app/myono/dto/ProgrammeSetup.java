package app.myono.dto;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.Set;

/**
 * I numeri di partenza con cui si scrive un programma, più le correzioni che l'atleta ci ha messo
 * sopra.
 *
 * <p>I primi tre vengono dal modulo: <i>"richiesta del race pace desiderato, dei giorni disponibili
 * e, dato cruciale, del chilometraggio massimo gestito nel mese precedente, per stabilire un punto di
 * partenza sicuro senza impennate"</i>.
 *
 * <p>Gli ultimi due vengono dal feedback, e sono la ragione per cui questo record esiste invece di
 * passare tre parametri sciolti: <b>il feedback non è un commento, è un ingresso del calcolo.</b>
 * "Troppo volume" sposta {@code volumeFactor} e le dodici settimane si riscrivono tutte, subito,
 * senza spendere un'interazione con il modello. Un feedback che finisce solo in una nota è un
 * feedback che l'atleta scrive una volta sola, perché la seconda volta ha già visto che non cambia
 * niente.
 */
public record ProgrammeSetup(
        short daysPerWeek,
        BigDecimal baselineKmPerWeek,
        int baselinePaceSecPerKm,

        /**
         * Un fattore, non dei chilometri. "Troppo volume" vuol dire "troppo per me", e il taglio
         * deve valere per tutte e dodici le settimane nella stessa proporzione: sottrarre dieci
         * chilometri alla settimana di scarico e alla settimana di picco è la stessa cifra e non è
         * la stessa cosa.
         */
        BigDecimal volumeFactor,

        /** I giorni in cui l'atleta ha detto che non può. La seduta si sposta, non sparisce. */
        Set<DayOfWeek> unavailable) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public ProgrammeSetup {
        unavailable = unavailable == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(unavailable));
    }

    /** Lo stesso, con altri giorni in cui non si può: quelli di riposo degli orari, per lo scheletro del piano. */
    public ProgrammeSetup withUnavailable(Set<DayOfWeek> days) {
        return new ProgrammeSetup(daysPerWeek, baselineKmPerWeek, baselinePaceSecPerKm, volumeFactor, days);
    }

    /** Quanti giorni di allenamento ci stanno davvero, tolti quelli occupati. */
    public int usableDays() {
        return Math.max(1, Math.min(daysPerWeek, 7 - unavailable.size()));
    }
}
