package app.hybrx.dto;

import java.time.LocalDate;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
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
    public record Day(@NotNull LocalDate date,
            @NotNull @Min(0) @Max(200000)
            @JsonDeserialize(using = StepCountDeserializer.class) Integer steps) {}

    /** Jackson's default float/string coercion would hide a malformed device count. */
    public static final class StepCountDeserializer extends JsonDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return (Integer) context.handleUnexpectedToken(Integer.class, parser);
            }
            return parser.getIntValue();
        }
    }
}
