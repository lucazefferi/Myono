package app.myono.model;

import java.util.Locale;
import java.util.Optional;

/**
 * Where on the body an injury or a pain is drawn (23/12): the areas of {@link BodyArea} and the places finer than them, a closed
 * list the coach chooses from when it reads an injury ({@code InjuryCadenceReader}). Luca, with «Frattura tre costole dx» that
 * the silhouette did not show: <i>«Dolori e infortuni vanno sempre letti dal modello e posizionati nella parte corretta della
 * silouette»</i>. The words of {@link BodyArea#namedIn} knew no ribs, and a list of words never knows every bone.
 *
 * <p>Only for the drawing: what a session loads is still decided by the areas ({@code PainAdaptation}). The {@code CHECK} of
 * V300 is its copy on the side of the database ({@code EveryStoredEnumFitsItsCheckIT}).
 */
public enum BodyPlace {

    HEAD, FACE, NECK, SHOULDER, COLLARBONE, SHOULDER_BLADE, CHEST, STERNUM, RIBS, UPPER_BACK, LOWER_BACK, TAILBONE, CORE,
    UPPER_ARM, BICEPS, TRICEPS, ELBOW, FOREARM, WRIST, HAND, HIP, GROIN, GLUTES, THIGH, QUADS, HAMSTRINGS, KNEE, SHIN, CALF,
    ACHILLES, ANKLE_FOOT, FOOT,
    /** Read, and not one place on the body: an illness, a condition of the whole body. Nothing is drawn. */
    NOWHERE;

    /** The place the coach wrote, or empty: never an exception on a malformed answer. */
    public static Optional<BodyPlace> from(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(raw.strip().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException unknown) {
            return Optional.empty();
        }
    }

    /** The place of an area: the one with its name ({@code BodyPlaceTest} keeps the two lists in step). */
    public static BodyPlace of(BodyArea area) {
        return valueOf(area.name());
    }

    /** The area with the same name, or null for a place finer than the areas. */
    public BodyArea area() {
        return BodyArea.from(name()).orElse(null);
    }

    /** The key of its name in the bundles: the one of its area, or {@code recovery.place.ribs}. */
    public String messageKey() {
        BodyArea area = area();
        return area != null ? area.messageKey() : "recovery.place." + name().toLowerCase(Locale.ROOT);
    }
}
