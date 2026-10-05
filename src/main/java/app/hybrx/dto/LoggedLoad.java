package app.hybrx.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Il carico di una serie spuntata, con la seduta e la riga da cui viene: quanto basta per prendere le serie
 * dell'ultima volta di un esercizio, nell'ordine in cui sono state fatte ({@code ExerciseHistory.lastLoads}).
 *
 * @param sessionId     la seduta
 * @param exerciseLogId la riga dell'esercizio in quella seduta: lo stesso esercizio due volte nella stessa seduta sono
 *                      due righe, e si prende la prima
 * @param kg            il carico, mai zero
 */
public record LoggedLoad(UUID sessionId, UUID exerciseLogId, BigDecimal kg) {
}
