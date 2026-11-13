package app.myono.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

import app.myono.model.SorenessArea;

/** Immutable, template-safe view of one daily check-up. */
public record DailyCheckInView(
        LocalDate day,
        int sleepQuality,
        int fatigueLevel,
        int sorenessLevel,
        int stressLevel,
        int motivationLevel,
        Set<SorenessArea> sorenessAreas,
        String feedback,
        Instant updatedAt) {

    public DailyCheckInView {
        sorenessAreas = sorenessAreas == null || sorenessAreas.isEmpty()
                ? Set.of()
                : Collections.unmodifiableSet(EnumSet.copyOf(sorenessAreas));
        feedback = feedback == null || feedback.isBlank() ? null : feedback.strip();
        sorenessAreas = sorenessAreas == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(sorenessAreas));
    }

    public boolean hasSorenessAreas() {
        return !sorenessAreas.isEmpty();
    }

    public boolean needsRecoveryCaution() {
        return sorenessLevel >= 4;
    }
}
