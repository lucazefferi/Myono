package app.hybrx.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Una serie spuntata di un esercizio, con il suo carico e le sue ripetizioni.
 *
 * <p>Il foglio del trend le legge tutte e tiene, per ogni seduta, la più pesante — e <b>le
 * ripetizioni di quella serie</b>. Senza, il grafico racconterebbe salite che non ci sono state:
 * 70 kg per 3 dopo 65 kg per 8 è un punto più in alto e quasi sempre non è un progresso.
 */
public record LoadSet(Instant when, BigDecimal kg, String reps) {
}
