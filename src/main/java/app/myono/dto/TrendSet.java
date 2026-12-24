package app.myono.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Una serie fatta di un esercizio, con quello che serve all'andamento per il coach (31/10): il carico, le ripetizioni, il
 * recupero fatto e quello previsto, se è stata spuntata, e la nota che l'atleta ha scritto sotto l'esercizio quella volta.
 *
 * @param sessionId     la seduta
 * @param when          quando è cominciata
 * @param exerciseLogId la riga dell'esercizio in quella seduta: la nota è sua, non della serie
 * @param variant       the variant it was done in that day, or null
 */
public record TrendSet(UUID sessionId, Instant when, UUID exerciseLogId, String catalogId, String exerciseName,
        String variant, String note, BigDecimal kg, String reps, boolean completed, Short restSeconds, Short plannedRestSeconds) {

    /** Quale esercizio era: la chiave dei record ({@link ExerciseKey}). */
    public ExerciseKey key() {
        return ExerciseKey.ofLine(catalogId, exerciseName, variant);
    }
}
