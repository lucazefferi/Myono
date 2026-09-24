package app.hybrx.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Il carico più alto sollevato in un esercizio, e il giorno.
 *
 * @param exercise il nome come lo portava la seduta, non come lo porta la scheda oggi
 */
public record GymRecord(String exercise, BigDecimal weightKg, LocalDate when) {

    /** {@code 110 kg}, senza gli zeri di coda che la colonna porta con sé. */
    public String loadAsWritten() {
        return weightKg.stripTrailingZeros().toPlainString() + " kg";
    }
}
