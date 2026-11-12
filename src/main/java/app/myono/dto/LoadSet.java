package app.myono.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Una serie spuntata di un esercizio, con il suo carico e le sue ripetizioni.
 *
 * <p>Il foglio del trend le legge tutte e tiene, per ogni seduta, la più pesante — e <b>le
 * ripetizioni di quella serie</b>. Senza, il grafico racconterebbe salite che non ci sono state:
 * 70 kg per 3 dopo 65 kg per 8 è un punto più in alto e quasi sempre non è un progresso.
 *
 * <p>La seduta viaggia per id e non solo per data: due sedute nello stesso giorno sono due sedute,
 * e raggruppandole per giorno diventavano un punto solo — vedi {@link LoadTrendView#fromSets}.
 */
public record LoadSet(UUID sessionId, Instant when, BigDecimal kg, String reps) {
}
