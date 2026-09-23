package app.hybrx.event;

import java.util.UUID;

/**
 * Pubblicato quando una scrittura può aver aggiunto o rinominato esercizi nelle schede di un atleta.
 *
 * <p>Non dice quali: lo sa la colonna {@code read_name}, che è il posto dove la risposta resta vera
 * anche per una scrittura che nessuno ha annunciato. L'evento dice solo «guarda adesso» - chi lo
 * ascolta ({@code ExerciseReader}) rilegge gli esercizi il cui nome non è quello letto, e nessun
 * altro.
 */
public record PlanExercisesWritten(UUID userId) {
}
