package app.myono.dto;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * «4 MAG 2026»: un giorno come lo scrive questa applicazione, in un posto solo.
 *
 * <p>Qui e non con {@code #temporals} nel template, che è la regola tenuta da
 * {@code TemplateTimeZoneTest}: quel formattatore stampa nel fuso del <b>server</b>, e una data
 * formattata dove non si vede il fuso è il genere di cosa che si scopre quando un atleta in un
 * altro paese legge il giorno sbagliato.
 *
 * <p>E in un posto solo perché il formato era già scritto tre volte — nella riga di una gara, in un
 * record di corsa, in un massimale — e tre copie della stessa riga divergono sulla prima che
 * qualcuno tocca.
 */
public final class Days {

    /** Il mese scritto e non numerato: «20 SET 2026», mai «20/09». */
    private static final DateTimeFormatter LABEL = DateTimeFormatter.ofPattern("d MMM yyyy");

    /** Il mese da solo, nella stessa forma breve di {@link #LABEL}. */
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM");

    private Days() {
    }

    public static String label(LocalDate day, Locale locale) {
        return day == null ? null
                : LABEL.withLocale(locale).format(day).replace(".", "").toUpperCase(locale);
    }

    /**
     * Il numero del giorno, «12»: il numero grande della casella a sinistra di una riga (mock 01).
     *
     * <p>Lui e {@link #month} sono in un posto solo perché la casella la disegnano due righe — una
     * gara e una seduta fuori settimana, una sotto l'altra sull'agenda — e due copie dello stesso
     * formato scrivono lo stesso mese in due modi il giorno in cui una cambia (verifica del server,
     * 26/09).
     */
    public static String number(LocalDate day) {
        return Integer.toString(day.getDayOfMonth());
    }

    /**
     * Il mese, «OTT», sotto il numero nella stessa casella: la grafia di {@link #label} - la lingua
     * dell'atleta, senza il punto, maiuscolo.
     */
    public static String month(LocalDate day, Locale locale) {
        return MONTH.withLocale(locale).format(day).replace(".", "").toUpperCase(locale);
    }

    /**
     * «13 SET», e con l'anno solo quando non è quello del giorno di riferimento - oggi, o l'altra data di un
     * intervallo: «28 MAG 2025». La riga piccola di un infortunio (taglio 8) ha due date e poco spazio a 360
     * punti; l'anno che si sa già non dice niente.
     */
    public static String shortLabel(LocalDate day, LocalDate today, Locale locale) {
        if (day == null) {
            return null;
        }
        return day.getYear() == today.getYear() ? number(day) + " " + month(day, locale) : label(day, locale);
    }
}
