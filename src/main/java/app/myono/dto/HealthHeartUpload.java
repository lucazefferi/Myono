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

    /** At least one of the two values: a day with neither is not sent. */
    public record Day(@NotNull LocalDate date,
            @Min(RESTING_MIN) @Max(RESTING_MAX)
            @JsonDeserialize(using = HealthSleepUpload.MinutesDeserializer.class) Integer restingBpm,
            @Min(HRV_MIN) @Max(HRV_MAX)
            @JsonDeserialize(using = HealthSleepUpload.MinutesDeserializer.class) Integer hrvMs) {
        @AssertTrue
        public boolean isSaid() {
            return restingBpm != null || hrvMs != null;
        }
    }

    /** The same bounds as the CHECKs of V278 and the native readers. */
    public static final int RESTING_MIN = 25;
    public static final int RESTING_MAX = 130;
    public static final int HRV_MIN = 1;
    public static final int HRV_MAX = 300;
}
