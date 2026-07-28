package app.koraei.model;

/**
 * Where a logged meal's numbers came from.
 *
 * <p>Shown on the row, because the three deserve different amounts of scepticism: a number the
 * athlete typed off a packet is worth more than one a model estimated from a photograph, and the
 * athlete is the only one who can judge which. Hiding the difference would make every total look
 * equally solid.
 */
public enum NutritionSource {

    /** Estimated by the model from a description the athlete typed. */
    TEXT,

    /** Estimated by the model from a photograph, read once and never stored. */
    PHOTO,

    /** Entered by the athlete as figures, with no model involved. */
    MANUAL;

    /** Message key suffix, so a new value cannot be shown without a label existing for it. */
    public String messageSuffix() {
        return name().toLowerCase();
    }
}
