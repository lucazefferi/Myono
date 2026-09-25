package app.hybrx.dto;

/**
 * The athlete's average night over the twelve months kept, and how many nights it is made of.
 *
 * <p>S-188, Davide 25/09: «si mostra la media del sonno sui 12 mesi». The count goes with it
 * because an average of three nights and one of three hundred are different statements.
 *
 * @param minutes the average minutes asleep, one reading per night
 */
public record SleepAverage(int minutes, int nights) {

    public int hours() {
        return minutes / 60;
    }

    public int minutesPastTheHour() {
        return minutes % 60;
    }
}
