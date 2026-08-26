package app.koraei.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

import app.koraei.model.SorenessArea;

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
        Instant createdAt,
        Instant updatedAt) {

    /** Compatibility constructor for callers that do not carry optional feedback yet. */
    public DailyCheckInView(
            LocalDate day,
            int sleepQuality,
            int fatigueLevel,
            int sorenessLevel,
            int stressLevel,
            int motivationLevel,
            Set<SorenessArea> sorenessAreas,
            Instant updatedAt) {
        this(
                day,
                sleepQuality,
                fatigueLevel,
                sorenessLevel,
                stressLevel,
                motivationLevel,
                sorenessAreas,
                null,
                updatedAt,
                updatedAt);
    }

    public DailyCheckInView {
        sorenessAreas = sorenessAreas == null || sorenessAreas.isEmpty()
                ? Set.of()
                : Collections.unmodifiableSet(EnumSet.copyOf(sorenessAreas));
        feedback = feedback == null || feedback.isBlank() ? null : feedback.strip();
    }

    public boolean hasSorenessAreas() {
        return !sorenessAreas.isEmpty();
    }

    public boolean needsRecoveryCaution() {
        return sorenessLevel >= 4;
    }
}
