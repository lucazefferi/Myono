package app.myono.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The heart rate of the last twenty-four hours and the stages of the last night, drawn (15/12, Luca: «Le colonne del
 * battito [...] 12 in totale, una ogni due ore», «Sonno a gradini»): the home's tiles and the two pages draw the same
 * shapes, on a 100 by 28 box, so they cannot say two things.
 *
 * @param heart the last twenty-four hours, or null when no slot was read
 * @param sleep the latest night with its stages, or null
 */
public record PhoneShapes(Heart heart, Sleep sleep) {

    /** The box every shape is drawn in; the page stretches it. */
    public static final double WIDTH = 100;
    public static final double HEIGHT = 28;

    /** Nothing to draw. */
    public static PhoneShapes none() {
        return new PhoneShapes(null, null);
    }

    /**
     * Twelve columns of two hours, the oldest first and the slot of now last, each from the lowest to the highest heart
     * rate read in it.
     *
     * @param columns the twelve columns
     * @param low     the lowest heart rate of the twenty-four hours
     * @param high    the highest
     * @param resting  today's resting heart rate, or null
     * @param provider the phone's store that read them, {@code HEALTHKIT} or {@code HEALTH_CONNECT}
     */
    public record Heart(List<Column> columns, int low, int high, Integer resting, String provider) {
        public Heart {
            columns = List.copyOf(columns);
        }

        /** «47–108». */
        public String range() {
            return low + "–" + high;
        }

        /**
         * The columns of the last twenty-four hours from two calendar days, or null when none has a reading.
         *
         * @param yesterday yesterday's twelve slots from midnight, or empty
         * @param today     today's, or empty
         * @param now       the time now, which says the slot the last column is
         * @param resting   today's resting heart rate, or null
         * @param provider  the store that read them
         */
        public static Heart of(List<PhoneShapesText.Band> yesterday, List<PhoneShapesText.Band> today, LocalTime now,
                Integer resting, String provider) {
            int current = now.getHour() / 2;
            List<PhoneShapesText.Band> slots = new ArrayList<>();
            List<Integer> starts = new ArrayList<>();
            for (int i = current + 1; i < HealthHeartUpload.SLOTS; i++) {
                slots.add(slot(yesterday, i));
                starts.add(i * 2);
            }
            for (int i = 0; i <= current; i++) {
                slots.add(slot(today, i));
                starts.add(i * 2);
            }
            int low = Integer.MAX_VALUE;
            int high = Integer.MIN_VALUE;
            for (PhoneShapesText.Band band : slots) {
                if (band != null) {
                    low = Math.min(low, band.min());
                    high = Math.max(high, band.max());
                }
            }
            if (low == Integer.MAX_VALUE) {
                return null;
            }
            double bottom = low - 5.0;
            double top = high + 5.0;
            List<Column> columns = new ArrayList<>();
            for (int i = 0; i < slots.size(); i++) {
                PhoneShapesText.Band band = slots.get(i);
                double x = 2 + i * ((WIDTH - 4) / (HealthHeartUpload.SLOTS - 1));
                columns.add(band == null ? new Column(x, 0, 0, null, null, i == slots.size() - 1, starts.get(i))
                        : new Column(x, y(band.max(), bottom, top), y(band.min(), bottom, top), band.min(), band.max(),
                                i == slots.size() - 1, starts.get(i)));
            }
            return new Heart(columns, low, high, resting, provider);
        }

        private static PhoneShapesText.Band slot(List<PhoneShapesText.Band> day, int index) {
            return day != null && day.size() == HealthHeartUpload.SLOTS ? day.get(index) : null;
        }

        private static double y(int bpm, double bottom, double top) {
            return round(HEIGHT - (bpm - bottom) / (top - bottom) * HEIGHT);
        }
    }

    /**
     * A two-hour column; {@code min} null for a slot with nothing read, which draws nothing.
     *
     * @param x     where it stands
     * @param top   the height of the highest heart rate
     * @param bottom the height of the lowest
     * @param now   true for the slot of now, the white one
     * @param hour  the hour it starts at
     */
    public record Column(double x, double top, double bottom, Integer min, Integer max, boolean now, int hour) {
        /** True when the slot has a reading. */
        public boolean read() {
            return min != null;
        }

        /** The hour under it on the page, every third column: «06». */
        public String label() {
            return String.format(Locale.ROOT, "%02d", hour);
        }
    }

    /**
     * The latest night with stages, as steps: one flat line per stretch on its stage's lane (awake on top, deep at the
     * bottom), and a thin riser where it changes.
     *
     * @param flats   the stretches
     * @param risers  the changes between two stretches
     * @param from    when the first stretch began
     * @param to      when the last ended
     * @param middle  half way, for the page's axis
     * @param asleep  the minutes not awake
     * @param day     the day of waking
     */
    public record Sleep(List<Flat> flats, List<Riser> risers, LocalTime from, LocalTime to, LocalTime middle,
            int asleep, LocalDate day) {
        public Sleep {
            flats = List.copyOf(flats);
            risers = List.copyOf(risers);
        }

        /** The lanes from the top. */
        static final List<String> LANES = List.of("AWAKE", "REM", "CORE", "DEEP");

        /** «23:15»: a time of the night on the page's axis, already the athlete's local time. */
        public String clock(LocalTime time) {
            return String.format(Locale.ROOT, "%02d:%02d", time.getHour(), time.getMinute());
        }

        /** «3h 23m». */
        public String asleepLabel() {
            return asleep / 60 + "h " + String.format(Locale.ROOT, "%02d", asleep % 60) + "m";
        }

        /**
         * The night drawn from its stretches, or null without any.
         *
         * @param day    the day of waking
         * @param stages the stretches in minutes from 18:00 the evening before, local time
         */
        public static Sleep of(LocalDate day, List<PhoneShapesText.Stage> stages) {
            if (stages.isEmpty()) {
                return null;
            }
            int first = stages.get(0).from();
            int last = stages.get(stages.size() - 1).to();
            double span = Math.max(1, last - first);
            double lane = HEIGHT / LANES.size();
            List<Flat> flats = new ArrayList<>();
            List<Riser> risers = new ArrayList<>();
            Double before = null;
            int asleep = 0;
            for (PhoneShapesText.Stage stage : stages) {
                double x1 = round((stage.from() - first) / span * WIDTH);
                double x2 = round((stage.to() - first) / span * WIDTH);
                double y = round(LANES.indexOf(stage.stage()) * lane + lane / 2);
                if (before != null && before != y) {
                    risers.add(new Riser(x1, before, y));
                }
                flats.add(new Flat(x1, x2, y, stage.stage().toLowerCase(Locale.ROOT)));
                before = y;
                if (!"AWAKE".equals(stage.stage())) {
                    asleep += stage.to() - stage.from();
                }
            }
            LocalTime start = LocalTime.of(18, 0);
            return new Sleep(flats, risers, start.plusMinutes(first), start.plusMinutes(last),
                    start.plusMinutes((first + last) / 2), asleep, day);
        }
    }

    /** A stretch: from x1 to x2 at height y, and the stage that names its colour. */
    public record Flat(double x1, double x2, double y, String stage) {}

    /** Where a stretch ends and the next begins on another lane. */
    public record Riser(double x, double y1, double y2) {}

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
