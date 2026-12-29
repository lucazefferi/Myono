package app.myono.dto;

import java.io.Serializable;
import java.time.DayOfWeek;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * What the athlete decided of the gym of a plan (29/12): one of their cards on a day, what Myono's card of a day has to train,
 * and the cards they want on whichever day. A day that is not here is Myono's to fill. A tester had given three cards their days
 * in words, and found them on others.
 *
 * @param cards  the athlete's own card of a day; the same one can have two days
 * @param asked  what the card Myono writes for a day is about, in the athlete's words; never beside a card of theirs
 * @param anyDay their cards named without a day
 */
public record GymDays(Map<DayOfWeek, UUID> cards, Map<DayOfWeek, String> asked, List<UUID> anyDay) implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final GymDays NONE = new GymDays(Map.of(), Map.of(), List.of());

    public GymDays {
        cards = Collections.unmodifiableMap(copyOf(cards));
        Map<DayOfWeek, String> words = copyOf(asked);
        words.keySet().removeAll(cards.keySet());
        words.values().removeIf(String::isBlank);
        asked = Collections.unmodifiableMap(words);
        anyDay = List.copyOf(anyDay == null ? List.of() : anyDay.stream().distinct().toList());
    }

    private static <T> Map<DayOfWeek, T> copyOf(Map<DayOfWeek, T> days) {
        Map<DayOfWeek, T> copy = new EnumMap<>(DayOfWeek.class);
        copy.putAll(days == null ? Map.of() : days);
        return copy;
    }

    public boolean isEmpty() {
        return cards.isEmpty() && asked.isEmpty() && anyDay.isEmpty();
    }

    /** The days that have a gym session because the athlete put one there. */
    public Set<DayOfWeek> days() {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        days.addAll(cards.keySet());
        days.addAll(asked.keySet());
        return days;
    }

    /** The athlete's own cards, as many times as they are in a week: the ones with a day first, in the order of the week. */
    public List<UUID> theirs() {
        return Stream.concat(cards.values().stream(), anyDay.stream().filter(one -> !cards.containsValue(one))).toList();
    }

    /** Only on these days: one that left the plan takes its card with it. */
    public GymDays within(Set<DayOfWeek> days) {
        return without(EnumSet.complementOf(days.isEmpty() ? EnumSet.noneOf(DayOfWeek.class) : EnumSet.copyOf(days)));
    }

    /** What was decided before, and then this: on the same day the last one wins. */
    public GymDays then(GymDays later) {
        GymDays before = without(later.days());
        Map<DayOfWeek, UUID> theirs = new EnumMap<>(DayOfWeek.class);
        theirs.putAll(before.cards);
        theirs.putAll(later.cards);
        Map<DayOfWeek, String> words = new EnumMap<>(DayOfWeek.class);
        words.putAll(before.asked);
        words.putAll(later.asked);
        return new GymDays(theirs, words, Stream.concat(anyDay.stream(), later.anyDay.stream()).toList());
    }

    private GymDays without(Set<DayOfWeek> days) {
        Map<DayOfWeek, UUID> theirs = new EnumMap<>(DayOfWeek.class);
        theirs.putAll(cards);
        theirs.keySet().removeAll(days);
        Map<DayOfWeek, String> words = new EnumMap<>(DayOfWeek.class);
        words.putAll(asked);
        words.keySet().removeAll(days);
        return new GymDays(theirs, words, anyDay);
    }
}
