package app.myono.model;

/**
 * How hard an exercise of a card is pushed (21/12, Luca: «Non lasciane due ma RIR», «alcuni devono essere a cedimento e deve
 * scrivere "CED"»): 0 is to failure, 1 to 5 the repetitions left in reserve. One place for the range, read by the coach's
 * answer, the forms and the column's check (V298).
 */
public final class Effort {

    /** To failure: no repetition left. */
    public static final short FAILURE = 0;

    /** The most repetitions in reserve a target says. */
    public static final short MOST_IN_RESERVE = 5;

    private Effort() {
    }

    /** The value when it is a target, or null. */
    public static Short valid(Number value) {
        if (value == null) {
            return null;
        }
        int effort = value.intValue();
        return effort >= FAILURE && effort <= MOST_IN_RESERVE ? (short) effort : null;
    }

    /**
     * A form's value: «» or absent is no target, «0» to «5» one; anything else is no target too.
     *
     * @return the target, or null
     */
    public static Short ofForm(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return valid(Integer.parseInt(value.strip()));
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }
}
