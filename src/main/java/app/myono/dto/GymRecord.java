package app.myono.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Il carico più alto sollevato in un esercizio, e il giorno.
 *
 * @param exercise  il nome come lo portava la seduta, non come lo porta la scheda oggi
 * @param catalogId l'esercizio del catalogo di questo record, o null per un nome libero: il record scritto a mano si
 *                  accoppia con lui per esercizio, non per nome (05/10, lotto 6 del catalogo)
 */
public record GymRecord(String exercise, BigDecimal weightKg, LocalDate when, String catalogId) {

    /** {@code 110 kg}, senza gli zeri di coda che la colonna porta con sé. */
    public String loadAsWritten() {
        return weightKg.stripTrailingZeros().toPlainString() + " kg";
    }
}
