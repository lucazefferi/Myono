package app.myono.event;

import java.util.UUID;

/**
 * Una pagina ha trovato esercizi non ancora letti nelle schede di un atleta.
 *
 * <p>Un evento e non una chiamata, e il motivo è il deploy del 23/09 che non è partito: chi guarda le
 * gambe ({@code HeavyLegs}) sta sotto al pianificatore della settimana, il pianificatore sotto agli
 * strumenti del coach, gli strumenti sotto al client del modello - e il lettore sopra al client. Una
 * dipendenza diretta chiudeva il cerchio, e Spring rifiuta di avviare un'applicazione con un cerchio.
 * Chi ascolta ({@code ExerciseReader}) decide da sé se è il momento di leggere.
 */
public record UnreadExercisesSeen(UUID userId) {
}
