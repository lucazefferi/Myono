package app.myono.model;

import java.util.Locale;

/**
 * The ten tiles of «Che sport pratichi o vuoi iniziare?» at sign-up (31/12), in their order, each with the discipline it writes.
 * Calisthenics is the gym with its place, as in «Crea nuova scheda» ({@link GymPlace#CALISTHENICS}).
 */
public enum SignupSport {
    RUNNING(SportType.RUNNING),
    STRENGTH(SportType.STRENGTH),
    TRAIL(SportType.TRAIL),
    CALISTHENICS(SportType.STRENGTH),
    HYROX(SportType.HYROX),
    CROSSFIT(SportType.CROSSFIT),
    OCR(SportType.OCR),
    HIKING(SportType.HIKING),
    WALKING(SportType.WALKING),
    OTHER(SportType.OTHER);

    private final SportType discipline;

    SignupSport(SportType discipline) {
        this.discipline = discipline;
    }

    public SportType discipline() {
        return discipline;
    }

    /** The suffix of its name in the messages, and of its photo in the stylesheet. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
