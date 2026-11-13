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

    /** {@code date} e' il giorno del risveglio: una notte appartiene alla mattina che la chiude. */
    public record Night(@NotNull LocalDate date,
            @NotNull @Min(0) @Max(1200)
            @JsonDeserialize(using = MinutesDeserializer.class) Integer minutes) {}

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
