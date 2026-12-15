package app.myono.dto;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

/** Come i passi: quello che manda il telefono e' input non fidato, le finestre le da' il server. */
public record HealthSleepUpload(
        @NotBlank @Size(max = 36) String ticket,
        // L'asserzione dell'atleta, rifiutata se assente: stessa regola dei passi e degli
        // allenamenti, e questi sono dati dell'articolo 9 come gli altri.
        @NotNull @AssertTrue Boolean consent,
        @NotBlank @Pattern(regexp = "HEALTHKIT|HEALTH_CONNECT") String provider,
        @NotNull @Size(min = 1, max = 7) List<@NotNull @Valid Night> nights) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public HealthSleepUpload {
        nights = nights == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(nights));
    }

    /**
     * {@code date} is the day of waking: a night belongs to the morning that closes it. {@code stages} are its stretches in
     * order, in minutes from the window's start at 18:00 the evening before (15/12, Luca: «Sonno a gradini»); an app
     * installed before sends none.
     */
    public record Night(@NotNull LocalDate date,
            @NotNull @Min(0) @Max(1200)
            @JsonDeserialize(using = MinutesDeserializer.class) Integer minutes,
            @Size(max = MAX_STAGES) List<@NotNull @Valid Stage> stages) {
        /** The list received, copied. */
        public Night {
            stages = stages == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(stages));
        }

        /** The night without stages, as an app installed before 15/12 sends it. */
        public Night(LocalDate date, Integer minutes) {
            this(date, minutes, null);
        }
    }

    /** A stretch of the night: what it was, and from when to when, in minutes from the window's start. */
    public record Stage(
            @NotNull @Pattern(regexp = "AWAKE|REM|CORE|DEEP") String stage,
            @NotNull @Min(0) @Max(WINDOW_MINUTES)
            @JsonDeserialize(using = MinutesDeserializer.class) Integer from,
            @NotNull @Min(0) @Max(WINDOW_MINUTES)
            @JsonDeserialize(using = MinutesDeserializer.class) Integer to) {
        @AssertTrue
        public boolean isForward() {
            return from == null || to == null || from < to;
        }
    }

    /** At most this many stretches a night: a restless night with two sources stays well under it. */
    public static final int MAX_STAGES = 240;
    /** The night's window, 18:00 to 12:00 ({@code HealthReadPlan.sleepWindows}). */
    public static final int WINDOW_MINUTES = 1080;

    /** La coercizione di Jackson da virgola o da stringa nasconderebbe un valore malformato. */
    public static final class MinutesDeserializer extends ValueDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return (Integer) context.handleUnexpectedToken(Integer.class, parser);
            }
            return parser.getIntValue();
        }
    }
}
