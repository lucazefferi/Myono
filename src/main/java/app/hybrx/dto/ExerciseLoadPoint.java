package app.hybrx.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Il carico più alto di un esercizio in una seduta, con i due modi in cui l'esercizio si riconosce: l'esercizio del
 * catalogo, fra schede diverse, e la voce della scheda, per le sedute di prima del collegamento (05/10, lotto 6 del
 * catalogo). È {@link LoadPoint} con la chiave in più.
 *
 * @param catalogId      l'esercizio del catalogo della riga della seduta, o null
 * @param planExerciseId la voce della scheda da cui la riga è nata, o null per un esercizio aggiunto in palestra
 * @param when           quando è cominciata la seduta
 * @param kg             il carico più alto fra le serie spuntate
 */
public record ExerciseLoadPoint(String catalogId, UUID planExerciseId, Instant when, BigDecimal kg) {

    /**
     * Se questo punto è dell'esercizio di quella voce: lo stesso esercizio del catalogo, o, per una seduta che il
     * catalogo non lo sapeva ancora, la stessa voce di scheda. Una voce libera - mai collegata, o scollegata
     * dall'atleta - prende le sedute della sua voce, collegate o no: come il foglio del trend, che le legge per voce.
     */
    public boolean belongsTo(String lineCatalogId, UUID linePlanExerciseId) {
        boolean sameLine = planExerciseId != null && planExerciseId.equals(linePlanExerciseId);
        if (lineCatalogId == null || catalogId == null) {
            return sameLine;
        }
        return catalogId.equals(lineCatalogId);
    }
}
