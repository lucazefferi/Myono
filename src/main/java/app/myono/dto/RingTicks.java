package app.myono.dto;

/**
 * The ticks of an instrument of the condition sheet, as the dashes of one SVG circle: thirty-six lines each would have been two
 * hundred elements in every home. The circle has radius 27.5, so a tick and its gap are 4.8 units, a thirty-sixth of it.
 */
final class RingTicks {

    static final int ALL = 36;

    private static final String TICK = "1.8 3 ";

    private RingTicks() {
    }

    /** The dashes of a ring lit for this share of its ticks, from none to all of them; what weighs at all lights one at least. */
    static String lit(double share) {
        int ticks = share <= 0 ? 0 : (int) Math.max(1, Math.min(ALL, Math.round(share * ALL)));
        return TICK.repeat(ticks) + "0 200";
    }
}
