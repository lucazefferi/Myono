package app.myono.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import app.myono.model.Sex;

/**
 * «Il tuo 2026»: the year of one athlete, as the stories of {@code recap/year} tell it (27/12).
 *
 * <p>Every part is counted on the athlete's own days, and a part without data is null or empty: its story is not drawn
 * ({@link #stories}), and the page never says a number it cannot stand behind.
 *
 * @param sex who the sentences are said to, or null when the athlete did not say it
 * @param since the first day told: the first workout, or the first of January for who already trained before
 * @param daysElapsed the days from {@code since} to today, or to the end of the year once it is over
 * @param months the ones from {@code since} to December, with zeros where nothing happened
 * @param disciplines the slices of the pie, most trained first; the ones after the fourth are one slice without a sport
 * @param distances the disciplines with kilometres, most first; the ones after the fourth are one row without a sport
 * @param longest the longest outing, or null without kilometres
 * @param gym null without a gym workout
 * @param portrait what kind of athlete the year says; null when it says none
 * @param fitness null when no run of the year says it
 */
public record YearRecap(int year, Sex sex, LocalDate since, int daysElapsed, List<Month> months,
        List<Discipline> disciplines, List<Distance> distances, Longest longest, Gym gym, Records records,
        Totals totals, Portrait portrait, Fitness fitness) {

    private static final double MARATHON_METRES = 42_195;

    /** The minutes of sport a week Eurostat counts the adults of the European Union by: 37% of men reach them, 29% of women (2019). */
    private static final int MINUTES_EUROPE_IS_COUNTED_BY = 150;
    private static final int MEN_WHO_REACH_THEM = 37;
    private static final int WOMEN_WHO_REACH_THEM = 29;
    private static final int ADULTS_WHO_REACH_THEM = 33;

    /** Who trains on five days a week is one of the 9% of Europeans who do (Eurobarometer, September 2026). */
    private static final int DAYS_OF_THE_FEW = 5;
    private static final int THE_FEW = 9;

    /** Under two a row of weeks is not a row. */
    private static final int A_ROW = 2;

    /** A month: the days with at least one workout, and the workouts. */
    public record Month(int month, int days, int workouts) {

        /** A dot a day, {@code across} in a row from the bottom up: the path of the ones from {@code first} to {@code last}, from 1. */
        public static String dots(int first, int last, int across) {
            int floor = height(across) - 4;
            StringBuilder path = new StringBuilder();
            for (int day = first - 1; day < last; day++) {
                path.append('M').append(4 + day % across * 8).append(' ').append(floor - day / across * 8).append("h.01");
            }
            return path.toString();
        }

        /** How tall the dots of the longest month stand, {@code across} in a row: every month has the same floor and roof. */
        public static int height(int across) {
            return (31 + across - 1) / across * 8;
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
     * @param averageKilos what one of the workouts logged in the app lifts, on average; zero without kilos
     * @param favourite the exercise with most ticked sets, null without any
     * @param averageMinutes null when no workout has a time; told only of an athlete whose workouts come from a watch alone
     * @param muscles null when no set can be placed on a muscle
     */
    public record Gym(int sessions, long kilos, long averageKilos, Favourite favourite, Integer averageMinutes, MuscleMap muscles) {

        /** An adult male African elephant, about six tonnes. */
        private static final long ELEPHANT_KILOS = 6000;

        /** How many whole elephants were lifted; zero under the first. */
        public long elephants() {
            return kilos / ELEPHANT_KILOS;
        }
    }

    /**
     * The exercise done most.
     *
     * @param known the catalogue's, whose name follows the language; null for one it does not have
     * @param written the name on the card, null when the catalogue has it
     */
    public record Favourite(CatalogExercise known, String written) {

        public String name(String language) {
            return known == null ? written : known.name(language);
        }
    }

    /** The records beaten in the year: how many, and the ones shown. */
    public record Records(int beaten, List<BeatenRecord> shown) {

        public Records {
            shown = List.copyOf(shown);
        }
    }

    /**
     * The figures of the cover.
     *
     * @param weeksInARow the longest row of weeks with at least one workout each
     * @param races the races done, not the ones only marked
     * @param sports how many sports have a workout
     * @param weeklyMinutes the time of training a week, over all the year told
     * @param weeklyDays the whole days of training a week, over the same time
     */
    public record Totals(int weeksInARow, int races, int sports, int weeklyMinutes, int weeklyDays) {

        public boolean row() {
            return weeksInARow >= A_ROW;
        }
    }

    /**
     * The aerobic fitness, from the run of the year which is worth most.
     *
     * @param years the age whose middle person has the same fitness
     * @param younger how many years that is under the athlete's own; zero or more
     * @param betterThan the share of people of their sex and age with less, 50 to 90
     */
    public record Fitness(int years, int younger, int betterThan) {

        /** «Top 12%», from three quarters up; under it nobody is told a rank by fitness (28/12, Luca: «Questa è orribile»). */
        public boolean top() {
            return betterThan >= 75;
        }
    }

    /** The kinds of athlete, the first nine by the zones of the heart rate and the last four without one. */
    public enum Kind {
        FEARLESS, ALL_OUT, GRITTY, RHYTHM, STRATEGIC, CAREFUL, RELAXED, PATIENT, COMPLETE,
        UNSHAKEABLE, LOYAL, HYBRID, CURIOUS;

        /** The suffix of its message keys. */
        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Whether its number counts something, weeks or sports, instead of being a share. */
        public boolean counted() {
            return this == UNSHAKEABLE || this == CURIOUS;
        }
    }

    /**
     * What kind of athlete the year says.
     *
     * @param number the share of the time or of the workouts, or how many
     * @param from the first of the zones the share is of, 1 to 5, and {@code to} the last; 0 without a heart rate
     * @param sport the sport the kind is about, and {@code other} the second one; null when it is about none
     * @param effort null without enough workouts with a heart rate
     */
    public record Portrait(Kind kind, int number, int from, int to, String sport, String other, Effort effort) {
    }

    /**
     * The time in the zones of the heart rate, the gym left out.
     *
     * @param hard the whole percent over the threshold, zones 4 and 5
     * @param zones the whole percents of the five, lightest first
     */
    public record Effort(int hard, List<Integer> zones) {

        public Effort {
            zones = List.copyOf(zones);
        }

        /** How high the column of a zone stands, out of {@code full}: the longest takes it all, and a short one is still seen. */
        public long column(int zone, int full) {
            int most = zones.stream().mapToInt(Integer::intValue).max().orElse(0);
            int share = zones.get(zone - 1);
            return share == 0 ? 0 : Math.max(4, Math.round((double) share * full / most));
        }
    }

    /**
     * One comparison with other people.
     *
     * @param by what they are compared on and with whom, the end of its message keys: «days», «fitness.woman», «minutes.any»
     * @param share «top 9%», or how many out of a hundred the athlete is over
     */
    public record Rank(String by, int share, boolean top) {
    }

    /** The comparisons that are true and flatter, the best first and two at most: how often, how fit, how much. */
    public List<Rank> ranks() {
        List<Rank> ranks = new ArrayList<>();
        String who = sex == null ? "any" : sex == Sex.FEMALE ? "woman" : "man";
        if (totals.weeklyDays() >= DAYS_OF_THE_FEW) {
            ranks.add(new Rank("days", THE_FEW, true));
        }
        if (fitness != null && fitness.top()) {
            ranks.add(new Rank("fitness." + who, 100 - fitness.betterThan(), true));
        }
        if (ranks.size() < 2 && totals.weeklyMinutes() >= MINUTES_EUROPE_IS_COUNTED_BY && totals.weeklyDays() < DAYS_OF_THE_FEW) {
            int reach = sex == null ? ADULTS_WHO_REACH_THEM : sex == Sex.FEMALE ? WOMEN_WHO_REACH_THEM : MEN_WHO_REACH_THEM;
            ranks.add(new Rank("minutes." + who, 100 - reach, false));
        }
        return List.copyOf(ranks);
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

    /** Whether the year is at its last day or past it. */
    public boolean over() {
        return since.plusDays(daysElapsed).getYear() > year;
    }

    /** Whether all the year is told: who began on the way is told from there (28/12). */
    public boolean whole() {
        return since.getDayOfYear() == 1;
    }

    /** The dots in a row of a month: with fewer months each is wider, and as tall as the twelve are. */
    public int dotsAcross() {
        int shown = months.size();
        return shown > 10 ? 3 : shown > 6 ? 4 : shown > 3 ? 6 : 7;
    }

    /** The workouts of the year, of every discipline. */
    public int workouts() {
        return disciplines.stream().mapToInt(Discipline::workouts).sum();
    }

    /** All the metres of the listed disciplines. */
    public double metres() {
        return distances.stream().mapToDouble(Distance::metres).sum();
    }

    /** How many whole marathons the kilometres make; zero under the first. */
    public long marathons() {
        return (long) (metres() / MARATHON_METRES);
    }

    /** The month with most active days; on a tie the one with more workouts, then the earlier. */
    public Month bestMonth() {
        return months.stream().max(Comparator.comparingInt(Month::days).thenComparingInt(Month::workouts)
                .thenComparing(Comparator.comparingInt(Month::month).reversed())).orElseThrow();
    }

    /**
     * The photograph of each story, a name of {@code /img/anno/atleta-*.webp}. The two posters are the athlete's own year: the
     * last one, which people share, is the discipline trained most, and the cover is the next one with another photograph. A
     * swimmer who sees a runner, or a runner who sees a barbell, has somebody else's year in their hands (28/12).
     */
    public Map<String, String> photos() {
        List<String> own = disciplines.stream().map(Discipline::sport).filter(Objects::nonNull).map(YearRecap::photoOf)
                .distinct().toList();
        String last = own.isEmpty() ? "corsa" : own.getFirst();
        boolean swum = !distances.isEmpty() && "SWIMMING".equals(distances.getFirst().sport());
        return Map.of("intro", own.size() > 1 ? own.get(1) : last, "days", "scarpa", "distance", swum ? "vasca" : "vivo",
                "gym", "squat", "records", "front", "rank", "presa", "fitness", "busto", "portrait", "trail", "end", last);
    }

    private static String photoOf(String sport) {
        return switch (sport) {
            case "STRENGTH", "CROSSFIT", "HYROX", "TRAINING" -> "stacco";
            case "SWIMMING" -> "nuoto";
            default -> "corsa";
        };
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
        if (records.beaten() > 0) {
            stories.add("records");
        }
        if (!ranks().isEmpty()) {
            stories.add("rank");
        }
        if (fitness != null) {
            stories.add("fitness");
        }
        if (portrait != null) {
            stories.add("portrait");
        }
        stories.add("end");
        return List.copyOf(stories);
    }
}
