package app.myono.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * The series of a phone workout, read from Health or Health Connect, whatever device wrote them (05/12 the heart rate;
 * 13/12 every series the workout has: Luca, «tutti quei grafici dobbiamo tramite Salute o tramite Health Connect
 * prenderli»). One workout per request, after its summary ({@link HealthWorkoutUpload}); the phone thins the points so
 * the body stays under {@code HealthRequestFilter.MAX_WORKOUT_BYTES}.
 *
 * <p>{@code offsets} are seconds from the workout's start; every other list is optional, as long as the offsets, and
 * may hold nulls where that series has no reading. Real numbers only ({@link HealthWorkoutUpload.StrictInteger},
 * {@link HealthWorkoutUpload.StrictDouble}). Cadence is as a phone counts it, both feet for running. No position and
 * no absolute instant ever: the altitude is the route's height alone, the coordinates stay on the phone. Empty
 * offsets are the phone saying it found nothing, so the server can write that down; with {@code failed}, the code of
 * why the phone could not read at all (13/12: no series ever reached the server, and nothing said where it stopped).
 */
public record HealthSeriesUpload(
        @NotBlank @Size(max = 36) String ticket,
        @NotNull @AssertTrue Boolean consent,
        @NotBlank @Pattern(regexp = "HEALTHKIT|HEALTH_CONNECT") String provider,
        @NotBlank @Pattern(regexp = "[A-Za-z0-9._:-]{1,120}") String externalId,
        @NotNull @Size(max = MOST_POINTS)
        @JsonDeserialize(contentUsing = HealthWorkoutUpload.StrictInteger.class)
        List<@NotNull @Min(0) @Max(604800) Integer> offsets,
        @Size(max = MOST_POINTS) @JsonDeserialize(contentUsing = HealthWorkoutUpload.StrictInteger.class)
        List<@Min(25) @Max(250) Integer> heartRate,
        @Size(max = MOST_POINTS) @JsonDeserialize(contentUsing = HealthWorkoutUpload.StrictDouble.class)
        List<@DecimalMin("0") @DecimalMax("40") Double> speed,
        @Size(max = MOST_POINTS) @JsonDeserialize(contentUsing = HealthWorkoutUpload.StrictInteger.class)
        List<@Min(0) @Max(400) Integer> cadence,
        @Size(max = MOST_POINTS) @JsonDeserialize(contentUsing = HealthWorkoutUpload.StrictInteger.class)
        List<@Min(0) @Max(3000) Integer> power,
        @Size(max = MOST_POINTS) @JsonDeserialize(contentUsing = HealthWorkoutUpload.StrictDouble.class)
        List<@DecimalMin("-500") @DecimalMax("9000") Double> altitude,
        @Size(max = MOST_POINTS) @JsonDeserialize(contentUsing = HealthWorkoutUpload.StrictDouble.class)
        List<@DecimalMin("0") @DecimalMax("1000000") Double> distance,
        @Size(max = MOST_POINTS) @JsonDeserialize(contentUsing = HealthWorkoutUpload.StrictInteger.class)
        List<@Min(0) @Max(2000) Integer> groundContact,
        @Size(max = MOST_POINTS) @JsonDeserialize(contentUsing = HealthWorkoutUpload.StrictDouble.class)
        List<@DecimalMin("0") @DecimalMax("400") Double> verticalOscillation,
        @Size(max = MOST_POINTS) @JsonDeserialize(contentUsing = HealthWorkoutUpload.StrictDouble.class)
        List<@DecimalMin("0") @DecimalMax("5") Double> strideLength,
        @Pattern(regexp = "[A-Z_]{1,24}") String failed) {

    /** As {@code TelemetryIntake.MOST_SAMPLES_KEPT}: the phone sends no more, and the server keeps no more. */
    public static final int MOST_POINTS = 3_600;

    /** Copies what it receives, keeping the nulls (DECISIONI 2026-11-13 (17)). */
    public HealthSeriesUpload {
        offsets = offsets == null ? null : Collections.unmodifiableList(new ArrayList<>(offsets));
        heartRate = heartRate == null ? null : Collections.unmodifiableList(new ArrayList<>(heartRate));
        speed = speed == null ? null : Collections.unmodifiableList(new ArrayList<>(speed));
        cadence = cadence == null ? null : Collections.unmodifiableList(new ArrayList<>(cadence));
        power = power == null ? null : Collections.unmodifiableList(new ArrayList<>(power));
        altitude = altitude == null ? null : Collections.unmodifiableList(new ArrayList<>(altitude));
        distance = distance == null ? null : Collections.unmodifiableList(new ArrayList<>(distance));
        groundContact = groundContact == null ? null : Collections.unmodifiableList(new ArrayList<>(groundContact));
        verticalOscillation = verticalOscillation == null ? null : Collections.unmodifiableList(new ArrayList<>(verticalOscillation));
        strideLength = strideLength == null ? null : Collections.unmodifiableList(new ArrayList<>(strideLength));
    }

    /** A heart-rate series alone, the shape of the app before 13/12. */
    public static HealthSeriesUpload ofHeartRate(String ticket, String provider, String externalId,
            List<Integer> offsets, List<Integer> heartRate) {
        return new HealthSeriesUpload(ticket, true, provider, externalId, offsets, heartRate,
                null, null, null, null, null, null, null, null, null);
    }

    /** Every list the same length as the offsets, and the seconds only forward: otherwise it is a refusal. */
    @AssertTrue
    public boolean isPaired() {
        if (offsets == null) {
            return false;
        }
        boolean sameLength = series().allMatch(list -> list == null || list.size() == offsets.size());
        if (!sameLength) {
            return false;
        }
        for (int i = 1; i < offsets.size(); i++) {
            if (offsets.get(i) == null || offsets.get(i - 1) == null || offsets.get(i) <= offsets.get(i - 1)) {
                return false;
            }
        }
        return true;
    }

    /** Which series came with at least one reading, by their JSON names: what the log says was found. */
    public List<String> found() {
        List<String> found = new ArrayList<>();
        String[] names = {"heartRate", "speed", "cadence", "power", "altitude", "distance", "groundContact",
                "verticalOscillation", "strideLength"};
        List<List<?>> lists = series().toList();
        for (int i = 0; i < names.length; i++) {
            List<?> list = lists.get(i);
            if (list != null && list.stream().anyMatch(java.util.Objects::nonNull)) {
                found.add(names[i]);
            }
        }
        return found;
    }

    private Stream<List<?>> series() {
        return Stream.of(heartRate, speed, cadence, power, altitude, distance, groundContact, verticalOscillation,
                strideLength);
    }
}
