package app.hybrx.dto;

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

    private Days() {
    }

    public static String label(LocalDate day, Locale locale) {
        return day == null ? null
                : LABEL.withLocale(locale).format(day).replace(".", "").toUpperCase(locale);
    }
}
