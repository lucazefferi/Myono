package app.hybrx.dto;

import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/**
 * Un giorno della settimana come lo vede una casella da spuntare: il valore che torna indietro, e il
 * nome che l'atleta legge.
 *
 * <p>Il nome è del JDK, che lo sa in tutte e due le lingue, e si compone in Java come ogni altra
 * data di questa applicazione — il template non conosce nessun formato. Vedi
 * {@code WeekAtAGlance.dayName}, che fa la stessa cosa per la striscia in home.
 */
public record WeekdayChoice(String id, String label) {

    /** I sette, da lunedì, nella lingua di chi guarda. */
    public static List<WeekdayChoice> week(Locale locale) {
        return java.util.Arrays.stream(DayOfWeek.values())
                .map(day -> new WeekdayChoice(day.name(),
                        day.getDisplayName(TextStyle.SHORT, locale)))
                .toList();
    }
}
