package app.hybrx.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * One set as the builder shows it.
 *
 * <p>No {@code completed} here: since V12 a template carries no notion of having been done, only of
 * being planned. That belongs to a {@code WorkoutSetLogView}, made when the athlete executes it.
 *
 * @param reps     text, not a number: "8-10", "max", "30s per side" are all real
 * @param weightKg null when bodyweight, or when the athlete has not decided yet
 */
public record PlanSetView(UUID id, short position, String reps, BigDecimal weightKg, Short restSeconds) {

    /**
     * Il carico nella sua scatola: «60» e «62,5», non «60.00» né «62.5».
     *
     * <p>La colonna e' {@code NUMERIC(6,2)}, e la scatola stampava «62.50». Con la virgola della lingua, come il
     * trend e come la scatola del tracker ({@code WorkoutSetLogView.weightForInput}): dal 05/10 la scheda si
     * modifica dove si legge, e la scatola e' la lettura. Il server legge la virgola e il punto
     * ({@code SetFields}), quindi salvare senza toccarla non cambia il carico.
     */
    public String weightForInput(java.util.Locale locale) {
        return SetDescription.kg(weightKg, locale);
    }

    /** Il recupero nella sua scatola, in secondi; null senza recupero. */
    public String restForInput() {
        return restSeconds == null ? null : restSeconds.toString();
    }
}
