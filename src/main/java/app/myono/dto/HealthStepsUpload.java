package app.myono.dto;

import java.time.LocalDate;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;
import java.io.IOException;

/** Device data is untrusted input; ownership and time windows are supplied by the server. */
public record HealthStepsUpload(
        @NotBlank @Size(max = 36) String ticket,
        // The page's word that the athlete agreed, refused when absent - and not enough: since
        // taglio 9 (D6, 27/09) the server reads the consent it keeps before writing anything
        // (HealthConsentRepository.readUnderConsent), and a withdrawn one is a 409 CONSENT whatever
        // the body says. The body used to be believed, and a page left open gave a consent back.
        @NotNull @AssertTrue Boolean consent,
        @NotBlank @Pattern(regexp = "HEALTHKIT|HEALTH_CONNECT") String provider,
        @NotNull @Size(min = 1, max = 7) List<@NotNull @Valid Day> days) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public HealthStepsUpload {
        days = days == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(days));
    }

    /**
     * Un giorno: i passi, e dal 20/10 (V168) le calorie attive e quelle a riposo che il telefono ha sommato fino alla lettura.
     * Le calorie sono facoltative: un'app di prima non le manda, e un permesso negato le lascia fuori - null, non zero.
     */
    public record Day(@NotNull LocalDate date,
            @NotNull @Min(0) @Max(200000)
            @JsonDeserialize(using = StepCountDeserializer.class) Integer steps,
            @Min(0) @Max(20000) @JsonDeserialize(using = StepCountDeserializer.class) Integer activeKcal,
            @Min(0) @Max(10000) @JsonDeserialize(using = StepCountDeserializer.class) Integer basalKcal) {

        /** Solo i passi: com'erano i giorni prima del 20/10, e come li manda un'app di prima. */
        public Day(LocalDate date, Integer steps) {
            this(date, steps, null, null);
        }
    }

    /** Jackson's default float/string coercion would hide a malformed device count (steps, and the calories since 20/10). */
    public static final class StepCountDeserializer extends ValueDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return (Integer) context.handleUnexpectedToken(Integer.class, parser);
            }
            return parser.getIntValue();
        }
    }
}
