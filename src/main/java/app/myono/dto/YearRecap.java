package app.myono.dto;

import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * «Il tuo 2026»: the year of one athlete, as the stories of {@code recap/year} tell it (27/12).
 *
 * <p>Every part is counted on the athlete's own days, and a part without data is null or empty: its story is not drawn
 * ({@link #stories}), and the page never says a number it cannot stand behind.
 *
 * @param daysElapsed the days of the year up to today, or all of them once it is over
 * @param months always twelve, January first, with zeros where nothing happened
 * @param disciplines the slices of the pie, most trained first; the ones after the fourth are one slice without a sport
 * @param distances the disciplines with kilometres, most first; the ones after the fourth are one row without a sport
 * @param longest the longest outing, or null without kilometres
 * @param gym null without a gym workout
 * @param heart null without enough workouts with a heart series
 */
public record YearRecap(int year, int daysElapsed, List<Month> months, List<Discipline> disciplines, List<Distance> distances,
        Longest longest, Gym gym, Heart heart, Records records) {

    /** A month: the days with at least one workout, and the workouts. */
    public record Month(int month, int days, int workouts) {

        /** A dot a day, three in a row from the bottom up: the path of the ones from {@code first} to {@code last}, counted from 1. */
        public static String dots(int first, int last) {
            StringBuilder path = new StringBuilder();
            for (int day = first - 1; day < last; day++) {
                path.append('M').append(4 + day % 3 * 8).append(' ').append(84 - day / 3 * 8).append("h.01");
            }
            return path.toString();
        }
    }

    /**
     * A slice of the pie: a discipline by how many workouts it had.
     *
     * @param sport the name of the {@code SportType}, or null for the slice which adds up the others
     * @param percent whole, and the slices add up to 100: 0 is a slice under one in a hundred
     * @param start where the slice begins, in the percents of the ones before it
     */
    public record Discipline(String sport, int workouts, int percent, int start) {
    }

    /**
     * The metres of a discipline.
     *
     * @param sport the name of the {@code SportType}, or null for the row which adds up the others
     * @param sharePercent against the longest row, for its bar
     */
    public record Distance(String sport, double metres, int sharePercent) {
    }

    /** The longest outing of the year, on the athlete's day. */
    public record Longest(String sport, double metres, LocalDate day) {
    }

    /**
     * The gym.
     *
     * @param sessions every gym workout of the year, one from a watch included
     * @param sessionsWithSets the ones logged in the app, which the kilos, the sets and the muscles come from
     * @param averageMinutes null when no workout has a time
     * @param muscles null when no set can be placed on a muscle
     */
    public record Gym(int sessions, int sessionsWithSets, long kilos, int sets, Integer averageMinutes, MuscleMap muscles) {
    }

    /**
     * The heart.
     *
     * @param workouts how many workouts have a heart series: the page says it, because it is not all of them
     * @param zones the five zones, as the page of a workout shares them
     * @param resting the average resting heart rate of the months which have one, oldest first; may be empty
     */
    public record Heart(long seconds, int workouts, List<HeartRateZone> zones, List<PhoneHistoryView.Point> resting) {

        public Heart {
            zones = List.copyOf(zones);
            resting = List.copyOf(resting);
        }
    }

    /** The records beaten in the year: how many, and the ones shown. */
    public record Records(int beaten, List<BeatenRecord> shown) {

        public Records {
            shown = List.copyOf(shown);
        }
    }

    public YearRecap {
        months = List.copyOf(months);
        disciplines = List.copyOf(disciplines);
        distances = List.copyOf(distances);
    }

    /** The days with at least one workout. A day belongs to one month, so the year is the sum of the months. */
    public int activeDays() {
        return months.stream().mapToInt(Month::days).sum();
    }

    /** Whether the year is at its last day or past it: a leap year has one more. */
    public boolean over() {
        return daysElapsed >= Year.of(year).length();
    }

    /** The workouts of the year, of every discipline. */
    public int workouts() {
        return disciplines.stream().mapToInt(Discipline::workouts).sum();
    }

    /** All the metres of the listed disciplines. */
    public double metres() {
        return distances.stream().mapToDouble(Distance::metres).sum();
    }

    /** The month with most active days; on a tie the one with more workouts, then the earlier. */
    public Month bestMonth() {
        return months.stream().max(Comparator.comparingInt(Month::days).thenComparingInt(Month::workouts)
                .thenComparing(Comparator.comparingInt(Month::month).reversed())).orElseThrow();
    }

    /** The stories to draw, in order: the page, its «1 di N» and the script all count this list. */
    public List<String> stories() {
        List<String> stories = new ArrayList<>(List.of("intro", "days"));
        if (metres() > 0) {
            stories.add("distance");
        }
        if (gym != null) {
            stories.add("gym");
        }
        if (heart != null) {
            stories.add("heart");
        }
        if (records.beaten() > 0) {
            stories.add("records");
        }
        stories.add("end");
        return List.copyOf(stories);
    }
}
