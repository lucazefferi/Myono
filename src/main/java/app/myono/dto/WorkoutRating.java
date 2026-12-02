package app.myono.dto;

import app.myono.model.WorkoutEffectiveness;

/**
 * Il voto di un allenamento sulla carta dell'ultima sessione: la parola, o niente.
 *
 * <p>Fino al 02/12 c'era un terzo stato, «da chiedere», e la casella chiedeva il voto al modello dopo il disegno della
 * pagina, una chiamata automatica per ogni allenamento nuovo. Luca, il 02/12: <i>«voto non si calcola più»</i>: sulla
 * casella c'è «Valuta questo allenamento», che scrive una valutazione quando l'atleta la chiede. Restano i voti scritti
 * prima, nella colonna {@code activities.effectiveness}.
 *
 * @param grade il voto, o null
 */
public record WorkoutRating(WorkoutEffectiveness grade) {

    private static final WorkoutRating NONE = new WorkoutRating(null);

    /** Nessun voto. */
    public static WorkoutRating none() {
        return NONE;
    }

    public static WorkoutRating of(WorkoutEffectiveness grade) {
        return grade == null ? NONE : new WorkoutRating(grade);
    }

    public boolean exists() {
        return grade != null;
    }

    /** The message-key suffix for the word to print, e.g. {@code good}. */
    public String suffix() {
        return grade.suffix();
    }
}
