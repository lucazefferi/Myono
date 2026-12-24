package app.myono.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Il carico più alto di una riga di seduta, con quello che serve a dire quale esercizio era: il trend dei carichi e
 * «l'ultima volta» del coach lo raggruppano per esercizio ({@link #key()}), non per voce di scheda.
 *
 * <p>Dal 05/10 la voce non decide più niente: «Sostituisci» lascia la voce e cambia l'esercizio, e le sedute di prima
 * restano dell'esercizio con cui sono state fatte (Luca, sulla panca piana sostituita con l'inclinata).
 *
 * @param planExerciseId la voce della scheda da cui la riga è nata, o null per un esercizio aggiunto in palestra
 * @param catalogId      l'esercizio del catalogo della riga, o null
 * @param exerciseName   il nome della riga quel giorno
 * @param variant        the variant it was done in that day, or null
 * @param when           quando è cominciata la seduta
 * @param kg             il carico più alto fra le serie spuntate
 */
public record ExerciseLoadPoint(UUID planExerciseId, String catalogId, String exerciseName, String variant,
        Instant when, BigDecimal kg) {

    /** Quale esercizio era: la chiave dei record ({@link ExerciseKey}). */
    public ExerciseKey key() {
        return ExerciseKey.ofLine(catalogId, exerciseName, variant);
    }
}
