package app.myono.model;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Body areas an athlete can mark for delayed-onset muscle soreness (DOMS).
 *
 * <p>This is a closed vocabulary rather than athlete-authored text. It keeps the twenty-second
 * check-in keyboard-free, gives the coach structured context, and prevents arbitrary input from
 * reaching either the database or the AI prompt. The bit values are stable storage identifiers:
 * never reorder or reuse one after release.
 */
public enum SorenessArea {

    NECK(1, "checkin.area.neck"),
    SHOULDERS(1 << 1, "checkin.area.shoulders"),
    BACK(1 << 2, "checkin.area.back"),
    CHEST(1 << 3, "checkin.area.chest"),
    ARMS(1 << 4, "checkin.area.arms"),
    CORE(1 << 5, "checkin.area.core"),
    GLUTES(1 << 6, "checkin.area.glutes"),
    LEGS(1 << 7, "checkin.area.legs"),
    CALVES(1 << 8, "checkin.area.calves");

    /** All currently recognised bits; the schema refuses anything outside this mask. */
    public static final int KNOWN_MASK = (1 << values().length) - 1;

    private final int bit;
    private final String messageKey;

    SorenessArea(int bit, String messageKey) {
        this.bit = bit;
        this.messageKey = messageKey;
    }

    public String messageKey() {
        return messageKey;
    }

    /**
     * Le zone del corpo che questa zona dei DOMS copre (lotto 3 del dolore, 06/10), solo muscoli: un indolenzimento
     * dopo uno sforzo sta nel muscolo, non nell'articolazione. Uno {@code switch} completo, così una zona nuova del
     * check-up non compila finché qualcuno non dice cosa copre, e le due liste restano allineate dal compilatore.
     */
    public Set<BodyArea> parts() {
        return switch (this) {
            case NECK -> EnumSet.of(BodyArea.NECK);
            case SHOULDERS -> EnumSet.of(BodyArea.SHOULDER);
            case BACK -> EnumSet.of(BodyArea.UPPER_BACK, BodyArea.LOWER_BACK);
            case CHEST -> EnumSet.of(BodyArea.CHEST);
            case ARMS -> EnumSet.of(BodyArea.BICEPS, BodyArea.TRICEPS);
            case CORE -> EnumSet.of(BodyArea.CORE);
            case GLUTES -> EnumSet.of(BodyArea.GLUTES);
            case LEGS -> EnumSet.of(BodyArea.QUADS, BodyArea.HAMSTRINGS);
            case CALVES -> EnumSet.of(BodyArea.CALF);
        };
    }

    /** Encodes a typed, server-controlled set into the compact database representation. */
    public static int maskOf(Set<SorenessArea> areas) {
        if (areas == null || areas.isEmpty()) {
            return 0;
        }
        int mask = 0;
        for (SorenessArea area : areas) {
            if (area == null) {
                throw new IllegalArgumentException("A soreness area cannot be null");
            }
            mask |= area.bit;
        }
        return mask;
    }

    /** Decodes only known bits; corrupt or future values fail closed instead of being guessed. */
    public static Set<SorenessArea> fromMask(int mask) {
        if (mask < 0 || (mask & ~KNOWN_MASK) != 0) {
            throw new IllegalArgumentException("Unknown soreness-area mask");
        }
        EnumSet<SorenessArea> found = EnumSet.noneOf(SorenessArea.class);
        for (SorenessArea area : values()) {
            if ((mask & area.bit) != 0) {
                found.add(area);
            }
        }
        return found.isEmpty()
                ? Set.of()
                : Collections.unmodifiableSet(EnumSet.copyOf(found));
    }
}
