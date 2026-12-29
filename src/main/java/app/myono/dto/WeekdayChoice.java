package app.myono.dto;

import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/**
 * Un giorno della settimana come lo vede una casella da spuntare: il valore che torna indietro, il
 * nome corto che l'atleta legge sulla casella, e il nome intero per una frase.
 *
 * <p>I nomi sono del JDK, che li sa in tutte e due le lingue, e si compongono in Java come ogni altra
 * data di questa applicazione — il template non conosce nessun formato. Vedi
 * {@code WeekAtAGlance.dayName}, che fa la stessa cosa per la striscia in home.
 *
 * <p>Il nome intero serve al riepilogo del foglio «Fissa una gara o un evento» («mai mercoledì e
 * venerdì»), che lo compone app.js da quello che si e' appena spuntato: lo legge dalla casella
 * ({@code data-day-name}). Prima lo script si scriveva l'elenco dei sette giorni e chiedeva i nomi a
 * {@code Intl} - un secondo elenco dei valori di {@code DayOfWeek}, contro la regola del foglio a
 * passi (src/main/resources/CLAUDE.md).
 */
public record WeekdayChoice(String id, String label, String name, String letter) {

    /** Without the letter of the seven big keys of «Che giorni puoi?». */
    public WeekdayChoice(String id, String label, String name) {
        this(id, label, name, null);
    }

    /** I sette, da lunedì, nella lingua di chi guarda. */
    public static List<WeekdayChoice> week(Locale locale) {
        return java.util.Arrays.stream(DayOfWeek.values())
                .map(day -> new WeekdayChoice(day.name(),
                        day.getDisplayName(TextStyle.SHORT, locale),
                        day.getDisplayName(TextStyle.FULL, locale),
                        day.getDisplayName(TextStyle.NARROW, locale)))
                .toList();
    }
}
