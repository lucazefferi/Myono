package app.myono.dto;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.Instant;
import java.util.List;

/** Summary-only native workouts. Device input is untrusted and never supplies the owner or load. */
public record HealthWorkoutUpload(
        @NotBlank @Size(max = 36) String ticket,
        // See HealthStepsUpload: asserted per upload, and checked against the consent kept per scope.
        @NotNull @AssertTrue Boolean consent,
        @NotBlank @Pattern(regexp = "HEALTHKIT|HEALTH_CONNECT") String provider,
        @NotNull @Size(min = 1, max = 100) List<@NotNull @Valid Workout> workouts) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public HealthWorkoutUpload {
        workouts = workouts == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(workouts));
    }

    public record Workout(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9._:-]{1,120}") String externalId,
            @Size(max = 120) String title,
            @NotNull Instant startTime,
            @NotNull Instant endTime,
            @NotBlank @Pattern(regexp = "[A-Za-z][A-Za-z0-9_ -]{0,39}") String sportType,
            @Min(1) @Max(604800) @JsonDeserialize(using = StrictInteger.class)
            Integer movingTimeSeconds,
            @DecimalMin(value = "0", inclusive = false) @DecimalMax("1000000")
            @JsonDeserialize(using = StrictDouble.class) Double distanceMeters,
            @Min(20) @Max(300) @JsonDeserialize(using = StrictInteger.class)
            Integer averageHeartRate,
            @Min(20) @Max(300) @JsonDeserialize(using = StrictInteger.class)
            Integer maxHeartRate,
            @Min(1) @Max(5000) @JsonDeserialize(using = StrictInteger.class)
            Integer averagePowerWatts,
            @Min(1) @Max(5000) @JsonDeserialize(using = StrictInteger.class)
            Integer maxPowerWatts,
            @DecimalMin(value = "0", inclusive = false) @DecimalMax("500")
            @JsonDeserialize(using = StrictDouble.class) Double averageCadenceSpm,
            @DecimalMin("0") @DecimalMax("100000")
            @JsonDeserialize(using = StrictDouble.class) Double elevationGainMeters,
            @Min(1) @Max(50000) @JsonDeserialize(using = StrictInteger.class)
            Integer calories,
            // I lap come li ha scritti l'app nel telefono, in ordine (Luca, 25/09: «I lap servono
            // assolutamente anche con healthkit e connect»). Al più quanti ne tiene la tabella.
            @Size(max = ActivityLap.MOST_LAPS) List<@NotNull @Valid Lap> laps,
            // Se il telefono conta già questo allenamento nelle attive del suo giorno: su iPhone, registrato da Apple (V243,
            // 20/11). Un sì o un no, mai il nome dell'app; assente da un'app di prima, e allora l'allenamento si somma.
            @JsonDeserialize(using = StrictBoolean.class) Boolean inThePhoneDay) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Workout {
            laps = laps == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(laps));
        }

        /** Senza il segno del giorno del telefono: un'app di prima della build del 20/11, e le prove. */
        public Workout(String externalId, String title, Instant startTime, Instant endTime, String sportType,
                Integer movingTimeSeconds, Double distanceMeters, Integer averageHeartRate, Integer maxHeartRate,
                Integer averagePowerWatts, Integer maxPowerWatts, Double averageCadenceSpm, Double elevationGainMeters,
                Integer calories, List<Lap> laps) {
            this(externalId, title, startTime, endTime, sportType, movingTimeSeconds, distanceMeters, averageHeartRate,
                    maxHeartRate, averagePowerWatts, maxPowerWatts, averageCadenceSpm, elevationGainMeters, calories, laps,
                    null);
        }
    }

    /**
     * Un lap: il suo tempo, pause comprese, e la sua distanza quando l'app l'ha scritta. Gli stessi
     * limiti di {@link ActivityLap#keep} e della pagina ({@code health-sync.js}).
     */
    public record Lap(
            @NotNull @DecimalMin(value = "0", inclusive = false) @DecimalMax("86400")
            @JsonDeserialize(using = StrictDouble.class) Double elapsedSeconds,
            @DecimalMin("0") @DecimalMax("1000000")
            @JsonDeserialize(using = StrictDouble.class) Double distanceMeters) {}

    /** Rejects Jackson's default float/string coercion for integer device measurements. */
    public static final class StrictInteger extends ValueDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return (Integer) context.handleUnexpectedToken(Integer.class, parser);
            }
            return parser.getIntValue();
        }
    }

    /** Solo un booleano JSON: né «true» fra virgolette né un numero. */
    public static final class StrictBoolean extends ValueDeserializer<Boolean> {
        @Override
        public Boolean deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_TRUE) && !parser.hasToken(JsonToken.VALUE_FALSE)) {
                return (Boolean) context.handleUnexpectedToken(Boolean.class, parser);
            }
            return parser.getBooleanValue();
        }
    }

    /** Accepts JSON numbers but not numeric strings, NaN or infinities. */
    public static final class StrictDouble extends ValueDeserializer<Double> {
        @Override
        public Double deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)
                    && !parser.hasToken(JsonToken.VALUE_NUMBER_FLOAT)) {
                return (Double) context.handleUnexpectedToken(Double.class, parser);
            }
            double value = parser.getDoubleValue();
            if (!Double.isFinite(value)) {
                return (Double) context.handleWeirdNumberValue(
                        Double.class, value, "Health metric must be finite");
            }
            return value;
        }
    }
}
