package app.koraei.model;

/**
 * Who wrote the eating plan on file.
 *
 * <p>Not a detail. The two are read differently and warned about differently: a plan this application
 * composed from six numbers is a starting point, and a plan a nutritionist wrote is a professional's
 * work that we have only typed up - the disclaimer under one is wrong under the other. The athlete has
 * to be able to tell them apart at a glance, which they cannot do from the meals alone.
 */
public enum DietPlanSource {

    /** Koræi wrote it, from the athlete's weight, height, sex, lifestyle and goals. */
    COACH,

    /** The athlete photographed a sheet somebody qualified gave them, and it was transcribed. */
    SCANNED;

    /** The message-key suffix, so no template spells a source of its own. */
    public String messageSuffix() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
