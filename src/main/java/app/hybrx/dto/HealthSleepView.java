package app.hybrx.dto;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Una notte letta, gia' pronta da stampare. Le sorgenti restano distinte e non si sommano mai. */
public record HealthSleepView(String provider, LocalDate date, String timeZone, int minutes) {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);

    /** Il giorno del risveglio, scritto come lo scrive la tabella dei passi. */
    public String dayLabel() {
        return date.format(DAY);
    }

    /**
     * «7h 20m», che e' come si dice una dormita.
     *
     * <p>In Java e non nel template: 440 minuti non si leggono, e un template che fa la divisione
     * e' un template che la rifa' ogni volta che qualcuno ricopia la riga. Stessa ragione per cui
     * la data la formatta questa classe e non {@code #temporals}.
     */
    public String asHoursAndMinutes() {
        return asHoursAndMinutes(minutes);
    }

    /**
     * Lo zero della casella quando la notte di stanotte non è ancora arrivata (26/10, Luca: «deve tornare a zero il
     * sonno»), scritto come ogni altra notte.
     */
    public static final String NOT_YET = asHoursAndMinutes(0);

    private static String asHoursAndMinutes(int minutes) {
        return (minutes / 60) + "h " + String.format(Locale.ROOT, "%02d", minutes % 60) + "m";
    }
}
