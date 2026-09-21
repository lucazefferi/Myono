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
        // The athlete's own assertion, refused when absent: a checkbox that only enables a button
        // is evidence of nothing, and these are article 9 data. Recorded with a moment by
        // HealthConsentRepository.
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
