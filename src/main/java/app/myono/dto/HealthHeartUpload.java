package app.myono.dto;

import tools.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;

/**
 * The resting heart rate and HRV of each day, as the phone averaged them (09/12): untrusted input, like the steps and the
 * nights, with the days taken from the server's windows. A value out of what a body can show refuses the whole upload.
 */
public record HealthHeartUpload(
        @NotBlank @Size(max = 36) String ticket,
        @NotNull @AssertTrue Boolean consent,
        @NotBlank @Pattern(regexp = "HEALTHKIT|HEALTH_CONNECT") String provider,
        @NotNull @Size(min = 1, max = 7) List<@NotNull @Valid Day> days) {
    /** The lists received, copied: the record does not change with whoever passed them (DECISIONI 2026-11-13 (17)). */
    public HealthHeartUpload {
        days = days == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(days));
    }

    /**
     * At least one of the values: a day with none is not sent. {@code bands} are the day's twelve two-hour slots from
     * midnight, each the lowest and the highest heart rate read in it or null (15/12, Luca: «12 colonne, una ogni due ore»);
     * an app installed before sends none.
     */
    public record Day(@NotNull LocalDate date,
            @Min(RESTING_MIN) @Max(RESTING_MAX)
            @JsonDeserialize(using = HealthSleepUpload.MinutesDeserializer.class) Integer restingBpm,
            @Min(HRV_MIN) @Max(HRV_MAX)
            @JsonDeserialize(using = HealthSleepUpload.MinutesDeserializer.class) Integer hrvMs,
            @Size(min = SLOTS, max = SLOTS) List<@Valid Band> bands) {
        /** The list received, copied, nulls kept: a slot with nothing read is a null. */
        public Day {
            bands = bands == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(bands));
        }

        /** The day without slots, as an app installed before 15/12 sends it. */
        public Day(LocalDate date, Integer restingBpm, Integer hrvMs) {
            this(date, restingBpm, hrvMs, null);
        }

        @AssertTrue
        public boolean isSaid() {
            return restingBpm != null || hrvMs != null || hasBands();
        }

        /** True when at least one slot has a reading. */
        public boolean hasBands() {
            return bands != null && bands.stream().anyMatch(java.util.Objects::nonNull);
        }
    }

    /** The lowest and the highest heart rate of a two-hour slot. */
    public record Band(
            @NotNull @Min(BPM_MIN) @Max(BPM_MAX)
            @JsonDeserialize(using = HealthSleepUpload.MinutesDeserializer.class) Integer min,
            @NotNull @Min(BPM_MIN) @Max(BPM_MAX)
            @JsonDeserialize(using = HealthSleepUpload.MinutesDeserializer.class) Integer max) {
        @AssertTrue
        public boolean isInOrder() {
            return min == null || max == null || min <= max;
        }
    }

    /** The two-hour slots of a day. */
    public static final int SLOTS = 12;
    /** The bounds of a heart rate in a slot, the same as the native readers and V292's shape (two or three digits). */
    public static final int BPM_MIN = 25;
    public static final int BPM_MAX = 250;

    /** The same bounds as the CHECKs of V278 and the native readers. */
    public static final int RESTING_MIN = 25;
    public static final int RESTING_MAX = 130;
    public static final int HRV_MIN = 1;
    public static final int HRV_MAX = 300;
}
