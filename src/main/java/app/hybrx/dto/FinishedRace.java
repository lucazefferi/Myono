package app.hybrx.dto;

import app.hybrx.service.Durations;

/**
 * Una gara o un test finiti, come li disegna la carta delle attività recenti della home: la data
 * segnata e, quando l'atleta l'ha scritto, il suo risultato.
 *
 * <p>Chiesto così, il 04/10: <i>«le gare completate devono apparire in allenamenti (rinominare in
 * attività recenti)»</i>. Fino ad allora la carta leggeva soltanto la tabella degli allenamenti, e la
 * domenica della mezza diceva la corsa di venerdì. Il fratello di {@link LastSessionCard}, che fa lo
 * stesso per un allenamento: i conti stanno qui e non nel template.
 *
 * @param event la data segnata, già finita
 * @param result il risultato scritto, o null quando non c'è ancora
 * @param zone la zona della frequenza media del risultato, per il massimo dell'atleta, o null
 */
public record FinishedRace(AthleteEventView event, ResultView result, Integer zone) {

    /** Vero quando c'è un numero da dire: una riga del risultato vuota non è un risultato. */
    public boolean hasResult() {
        return result != null && result.saysAnything();
    }

    /**
     * L'ora della partenza come la scrive la carta, «09:30», con le due cifre dell'ora degli allenamenti
     * accanto («09:31 · STRAVA»); null senza un'ora. In Java e non con {@code #temporals}, che i template
     * di questo progetto non usano ({@code TemplateTimeZoneTest}).
     */
    public String startsAtLabel() {
        java.time.LocalTime at = event.startsAt();
        return at == null ? null : String.format(java.util.Locale.ROOT, "%02d:%02d", at.getHour(), at.getMinute());
    }

    /**
     * Il passo medio, «4:49», dal tempo e dalla distanza scritti; null quando ne manca uno.
     *
     * <p>Contato qui, come il passo di un allenamento: diviso nel template sarebbe un calcolo che
     * vive nella vista.
     */
    public String pace() {
        if (result == null || result.distanceKm() == null || result.distanceKm().signum() <= 0) {
            return null;
        }
        Integer seconds = Durations.secondsFrom(result.durationAsWritten());
        if (seconds == null || seconds <= 0) {
            return null;
        }
        return Pace.perKm(seconds / result.distanceKm().doubleValue());
    }
}
