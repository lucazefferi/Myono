package app.myono.event;

import java.util.UUID;

/**
 * Pubblicato quando una scrittura può aver aggiunto o rinominato esercizi nelle schede di un atleta.
 *
 * <p>Non dice quali: lo sa la colonna {@code read_name}, che è il posto dove la risposta resta vera
 * anche per una scrittura che nessuno ha annunciato. L'evento dice solo «guarda adesso» - chi lo
 * ascolta ({@code ExerciseReader}) rilegge gli esercizi il cui nome non è quello letto, e nessun
 * altro.
 *
 * @param askTheModel se è il salvataggio di una scheda (10/12): allora i nomi che Java non sa leggere vanno al modello, una
 *                    volta; un gruppo muscolare scelto nell'esecuzione si legge solo in Java
 */
public record PlanExercisesWritten(UUID userId, boolean askTheModel) {

    /** Il salvataggio di una scheda: Java, e il modello per quello che Java non sa. */
    public PlanExercisesWritten(UUID userId) {
        this(userId, true);
    }
}
