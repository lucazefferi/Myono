package app.hybrx.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * Che ora e' per questo atleta: un istante solo, letto una volta e passato a tutti.
 *
 * <p><b>Il difetto che chiude, riferito con quattro schermate della stessa sera.</b> Domenica 13
 * settembre alle 22, un coach diceva <i>"domani la priorita' e' arrivare fresco per la gara"</i> con
 * la gara segnata a calendario per il 20; un altro, cinque minuti dopo, parlava della <i>"gara di
 * domenica"</i>. Nel riquadro nutrizionale, alle 22:09 di domenica, <i>"ci sono ancora un paio di
 * sessioni da completare questa settimana"</i>. E due totali diversi per la stessa settimana - 14,5
 * km e 19,4 km - a cinque minuti di distanza.
 *
 * <p><b>Non erano quattro difetti.</b> Costruire un prompt leggeva l'orologio venti volte: ogni
 * blocco chiamava {@code clock.today(userId)} per conto suo, ogni chiamata rileggeva il fuso
 * dell'atleta dal database, e nessuno dei venti valori era dichiarato come <em>il</em> riferimento.
 * Venti letture sono venti risposte che di solito coincidono - e che a mezzanotte, o fra due prompt
 * scritti a cinque minuti l'uno dall'altro, non coincidono piu'. Chiesto cosi': <i>"fa' si' che
 * tutti i coach siano sempre a conoscenza della data corrente"</i>, <i>"in modo che tutti i prompt
 * prendano come riferimento un'unica data fissa"</i>.
 *
 * <p>Quindi l'istante si legge <b>una volta sola</b>, all'inizio della richiesta, e da li' viaggia.
 * Un blocco che volesse sapere che giorno e' non ha piu' un orologio da interrogare: ha questo
 * valore, e se e' sbagliato e' sbagliato dappertutto allo stesso modo - che e' la proprieta' che
 * serve. Un coach che sbaglia data su una carta e la indovina su un'altra e' peggio di uno che
 * sbaglia su tutte e due, perche' nessuno dei due errori si nota.
 *
 * <p>E' anche cio' che la home mostra in cima, dalla stessa istanza: la data che l'atleta legge e
 * quella che il coach usa sono lo stesso oggetto, quindi non possono divergere.
 *
 * @param zone  il fuso dell'atleta, dal suo account o quello predefinito
 * @param today il giorno di calendario dove si trova
 * @param time  l'ora locale, al minuto: i secondi non decidono niente e cambiano un prompt a ogni
 *              richiesta, il che rende due prompt identici impossibili da confrontare
 */
public record AthleteNow(ZoneId zone, LocalDate today, LocalTime time) {

    /** L'istante in cui si trova, per chi ha bisogno del momento intero e non delle sue meta'. */
    public ZonedDateTime moment() {
        return ZonedDateTime.of(today, time, zone);
    }

    /**
     * Un momento preciso, letto dal fuso indicato.
     *
     * <p>La sola porta d'ingresso oltre all'orologio di sistema, ed e' cio' che rende verificabile
     * la regola: un test puo' chiedere che cosa succede alle 22:09 di domenica senza aspettare
     * domenica sera.
     */
    public static AthleteNow at(ZoneId zone, Instant instant) {
        ZonedDateTime local = instant.atZone(zone);
        return new AthleteNow(zone, local.toLocalDate(),
                local.toLocalTime().truncatedTo(ChronoUnit.MINUTES));
    }

    /** Adesso, dove si trova l'atleta. */
    public static AthleteNow in(ZoneId zone) {
        return at(zone, Instant.now());
    }

    /**
     * "domenica 13 settembre" — il giorno come lo legge una persona, nella sua lingua.
     *
     * <p>Per la riga in cima alla home. Il giorno della settimana per esteso e' la meta' che serve:
     * chi apre l'applicazione la domenica sera sa che e' domenica, ma la settimana di allenamento
     * finisce quella notte, e vederlo scritto e' cio' che rende leggibile tutto il resto della
     * pagina. L'ora la riga la dice a parte, come «ultima sincronizzazione» ({@link #clock}).
     */
    public String date(Locale locale) {
        String weekday = today.getDayOfWeek().getDisplayName(TextStyle.FULL, locale);
        String month = today.getMonth().getDisplayName(TextStyle.FULL, locale);
        return weekday + " " + today.getDayOfMonth() + " " + month;
    }

    /** "22:09": l'ora al minuto, come la scrive la riga in cima alla home. */
    public String clock() {
        return String.format("%02d:%02d", time.getHour(), time.getMinute());
    }
}
