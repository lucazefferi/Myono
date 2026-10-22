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
     * «Giovedì 22 ottobre» - il titolo della home, nella lingua dell'atleta.
     *
     * <p>Era l'occhiello «domenica 13 settembre, 22:09», sopra a «Ciao, Davide» (13/09). Dal 22/10 il saluto non c'è più
     * e il giorno ne prende il posto (chiesto con la cattura della home di Davide, il saluto barrato: <i>«anziché solo l'ora metti
     * giorno e data»</i>); l'ora se n'è andata con lui, e al suo posto l'occhiello dice l'ultima sincronizzazione
     * ({@link #when}). Il giorno della settimana per esteso resta la metà che serve: la settimana di allenamento finisce
     * domenica notte, e vederlo scritto rende leggibile il resto della pagina. Ed è ancora lo stesso valore che entra
     * nei prompt: se un coach sbagliasse giorno, il titolo dice subito se ha sbagliato lui o l'applicazione intera.
     */
    public String day(Locale locale) {
        String weekday = today.getDayOfWeek().getDisplayName(TextStyle.FULL, locale);
        String month = today.getMonth().getDisplayName(TextStyle.FULL, locale);
        String said = weekday + " " + today.getDayOfMonth() + " " + month;
        return said.substring(0, 1).toUpperCase(locale) + said.substring(1);
    }

    /**
     * Un istante passato, come si legge accanto a oggi: «23:20» se è di oggi, «21/10, 08:14» se no. Nel fuso
     * dell'atleta, al minuto. Per «Ultima sincronizzazione» sulla home: senza la data, una lettura di ieri sera alle
     * 23:20 sembrerebbe di stasera.
     */
    public String when(Instant instant) {
        ZonedDateTime local = instant.atZone(zone);
        String clock = String.format("%02d:%02d", local.getHour(), local.getMinute());
        if (local.toLocalDate().equals(today)) {
            return clock;
        }
        return String.format("%02d/%02d, %s", local.getDayOfMonth(), local.getMonthValue(), clock);
    }
}
