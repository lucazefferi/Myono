package app.koraei.model;

import java.time.DayOfWeek;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Stable seven-bit encoding of the weekdays on which an athlete wants a weight reminder. */
public final class WeightReminderSchedule {

    public static final int KNOWN_MASK = (1 << DayOfWeek.values().length) - 1;

    private WeightReminderSchedule() {
    }

    public static int maskOf(Set<DayOfWeek> days) {
        if (days == null || days.isEmpty()) {
            return 0;
        }
        int mask = 0;
        for (DayOfWeek day : days) {
            if (day == null) {
                throw new IllegalArgumentException("A reminder day cannot be null");
            }
            mask |= bit(day);
        }
        return mask;
    }

    public static Set<DayOfWeek> daysOf(int mask) {
        validate(mask);
        EnumSet<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (DayOfWeek day : DayOfWeek.values()) {
            if ((mask & bit(day)) != 0) {
                days.add(day);
            }
        }
        return days.isEmpty()
                ? Set.of()
                : Collections.unmodifiableSet(EnumSet.copyOf(days));
    }

    public static boolean includes(int mask, DayOfWeek day) {
        validate(mask);
        return day != null && (mask & bit(day)) != 0;
    }

    public static void validate(int mask) {
        if (mask < 0 || (mask & ~KNOWN_MASK) != 0) {
            throw new IllegalArgumentException("Unknown weight-reminder weekday mask");
        }
    }

    private static int bit(DayOfWeek day) {
        return 1 << (day.getValue() - 1);
    }
}
