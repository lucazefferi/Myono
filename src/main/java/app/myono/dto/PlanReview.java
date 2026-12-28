package app.myono.dto;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.myono.dto.PlanWishes.HardRun;
import app.myono.model.SportType;

/**
 * What the coach changed in a new plan after reading it whole (28/12, on weeks Java had written with the legs the day before
 * the long run: «faglielo leggere al modello»), as a closed list. The plan keeps it (V307) and Java applies it every time it
 * writes the weeks again, inside its own rules ({@code MixedWeeks}). The exercises the coach changed are already in the cards.
 *
 * @param days the kind of session of each weekday, for every week; empty when the order was right
 * @param runs the hard runs in the order they take turns; empty when the turn was right
 */
public record PlanReview(Map<DayOfWeek, Slot> days, List<HardRun> runs) implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    /** Nothing to change, or nobody read it. */
    public static final PlanReview NONE = new PlanReview(Map.of(), List.of());

    /** The length of the column: seven days of the longest code, and four hard runs. */
    public static final int COLUMN = 300;

    private static final String RUNS = "RUNS=";

    /**
     * What a session is in the week: for the gym the muscles it loads - {@code WHOLE} is the upper body with some leg work too -,
     * for every other sport how hard or how long it is.
     */
    public enum Role { HARD, LONG, EASY, LEGS, UPPER, WHOLE, LIGHT }

    /** A kind of session, «running-long» or «strength-legs»: the only words the coach can move. */
    public record Slot(SportType sport, Role role) implements java.io.Serializable {

        private static final long serialVersionUID = 1L;

        public String code() {
            return sport.name().toLowerCase(Locale.ROOT) + "-" + role.name().toLowerCase(Locale.ROOT);
        }

        /** The slot of a code, or null when it is none. */
        public static Slot read(String code) {
            int cut = code == null ? -1 : code.lastIndexOf('-');
            if (cut < 1) {
                return null;
            }
            try {
                return new Slot(SportType.valueOf(code.substring(0, cut).strip().toUpperCase(Locale.ROOT)),
                        Role.valueOf(code.substring(cut + 1).strip().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException unknown) {
                return null;
            }
        }
    }

    public PlanReview {
        days = java.util.Collections.unmodifiableMap(inOrder(days));
        runs = java.util.Collections.unmodifiableList(new ArrayList<>(runs == null ? List.of()
                : runs.stream().filter(java.util.Objects::nonNull).limit(PlanWishes.MOST_RUNS).toList()));
    }

    /** The days in the order of the week, in a map of its own. */
    private static EnumMap<DayOfWeek, Slot> inOrder(Map<DayOfWeek, Slot> days) {
        EnumMap<DayOfWeek, Slot> copy = new EnumMap<>(DayOfWeek.class);
        copy.putAll(days == null ? Map.of() : days);
        return copy;
    }

    public boolean isEmpty() {
        return days.isEmpty() && runs.isEmpty();
    }

    /** The form of the column, «MONDAY=strength-legs;SUNDAY=running-long;RUNS=HILLS,THRESHOLD»; null when nothing changed. */
    public String column() {
        List<String> pieces = new ArrayList<>();
        days.forEach((day, slot) -> pieces.add(day.name() + "=" + slot.code()));
        if (!runs.isEmpty()) {
            pieces.add(RUNS + String.join(",", runs.stream().map(HardRun::name).toList()));
        }
        String text = String.join(";", pieces);
        return text.isEmpty() || text.length() > COLUMN ? null : text;
    }

    /** The column read back; a piece that no longer reads is left out, as in {@link PlanWishes#read}. */
    public static PlanReview read(String stored) {
        if (stored == null || stored.isBlank()) {
            return NONE;
        }
        Map<DayOfWeek, Slot> days = new EnumMap<>(DayOfWeek.class);
        List<HardRun> runs = new ArrayList<>();
        for (String piece : stored.split(";")) {
            String[] pair = piece.strip().split("=", 2);
            if (pair.length != 2) {
                continue;
            }
            if (piece.strip().startsWith(RUNS)) {
                for (String one : pair[1].split(",")) {
                    runs.add(hardRun(one));
                }
                continue;
            }
            Slot slot = Slot.read(pair[1]);
            DayOfWeek day = day(pair[0]);
            if (slot != null && day != null) {
                days.put(day, slot);
            }
        }
        return new PlanReview(days, runs);
    }

    /** A weekday by its English name, or null. */
    public static DayOfWeek day(String raw) {
        try {
            return raw == null ? null : DayOfWeek.valueOf(raw.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    /** A hard run by its name, or null. */
    public static HardRun hardRun(String raw) {
        try {
            return raw == null ? null : HardRun.valueOf(raw.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
