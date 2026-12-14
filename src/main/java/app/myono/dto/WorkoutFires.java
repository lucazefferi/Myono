package app.myono.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The flames on one workout (V289, 14/12, Luca: «le fiammelle tipo like, tu e altri 11»): how many, whether the viewer gave
 * one, and the names of up to two others who did, newest first. The sentence under the flame is chosen here, the words
 * come from the bundle ({@code fire.*}).
 *
 * @param count how many flames, the viewer's included
 * @param mine  whether the viewer gave one
 * @param names up to two other people who gave one, newest first; fewer than the others when somebody cannot be named
 */
public record WorkoutFires(int count, boolean mine, List<String> names) {

    /** No flame yet. */
    public static final WorkoutFires NONE = new WorkoutFires(0, false, List.of());

    public WorkoutFires {
        names = names == null ? null : Collections.unmodifiableList(new ArrayList<>(names));
    }

    /** The key of the sentence under the flame, or null when there is nobody to name. */
    public String key() {
        int others = count - (mine ? 1 : 0);
        if (mine) {
            if (others == 0) {
                return "fire.you";
            }
            return others == 1 && !names.isEmpty() ? "fire.youAndOne" : "fire.youAndMore";
        }
        if (count == 0 || names.isEmpty()) {
            return null;
        }
        if (count == 1) {
            return "fire.one";
        }
        return count == 2 && names.size() > 1 ? "fire.two" : "fire.more";
    }

    /** The arguments of {@link #key()}, in its order. */
    public Object[] args() {
        int others = count - (mine ? 1 : 0);
        String first = names.isEmpty() ? "" : names.get(0);
        String second = names.size() > 1 ? names.get(1) : "";
        String key = key();
        if (key == null) {
            return new Object[0];
        }
        return switch (key) {
            case "fire.youAndOne", "fire.one" -> new Object[] { first };
            case "fire.youAndMore" -> new Object[] { others };
            case "fire.two" -> new Object[] { first, second };
            case "fire.more" -> new Object[] { first, count - 1 };
            default -> new Object[0];
        };
    }
}
