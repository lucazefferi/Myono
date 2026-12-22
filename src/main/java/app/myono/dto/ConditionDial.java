package app.myono.dto;

import java.util.List;
import java.util.stream.IntStream;

/**
 * The dial of the condition on the Vetro home (22/12, Luca: «anello più fine e raffinato»): a thin arc with a knob at its end,
 * and around it sixty ticks lit up to the score, from the accent to the detail colour.
 *
 * @param score from 0 to 100, or null when there is nothing to read yet: then the dial is dark
 */
public record ConditionDial(Integer score) {

    /** The radius of the arc, in a box of 160. */
    public static final int RADIUS = 61;

    private static final int TICKS = 60;

    /** The colours between the accent and the detail: one class each in the sheet. */
    private static final int SHADES = 9;

    /**
     * One tick.
     *
     * @param angle in degrees from twelve o'clock
     * @param major one in five, longer
     * @param look  the class of its colour, {@code is-0} to {@code is-8} when lit and {@code is-off} when not
     */
    public record Tick(int angle, boolean major, String look) {
    }

    public List<Tick> ticks() {
        return IntStream.range(0, TICKS).mapToObj(i -> new Tick(i * 360 / TICKS, i % 5 == 0,
                i < share() * TICKS ? "is-" + i * SHADES / TICKS : "is-off")).toList();
    }

    /** The whole length of the arc. */
    public int length() {
        return (int) Math.round(2 * Math.PI * RADIUS);
    }

    /** How much of it stays dark. */
    public int offset() {
        return (int) Math.round(2 * Math.PI * RADIUS * (1 - share()));
    }

    /** Where the arc ends, in degrees from twelve o'clock. */
    public int end() {
        return (int) Math.round(share() * 360);
    }

    private double share() {
        return score == null ? 0 : Math.max(0, Math.min(100, score)) / 100.0;
    }
}
