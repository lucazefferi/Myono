package app.koraei.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

import app.koraei.model.SorenessArea;

/**
 * Immutable view of a daily check-in. JPA entities never cross into templates or prompt builders.
 */
public record DailyCheckInView(
        LocalDate day,
        int sleepQuality,
        int fatigueLevel,
        int sorenessLevel,
        int stressLevel,
        int motivationLevel,
        Set<SorenessArea> sorenessAreas,
        Instant updatedAt) {

    public DailyCheckInView {
        sorenessAreas = sorenessAreas == null || sorenessAreas.isEmpty()
                ? Set.of()
                : Collections.unmodifiableSet(EnumSet.copyOf(sorenessAreas));
    }

    public boolean hasSorenessAreas() {
        return !sorenessAreas.isEmpty();
    }

    /**
     * High DOMS is a reason for cautious wording, not a diagnosis or an automatic readiness score.
     */
    public boolean needsRecoveryCaution() {
        return sorenessLevel >= 4;
    }
}
