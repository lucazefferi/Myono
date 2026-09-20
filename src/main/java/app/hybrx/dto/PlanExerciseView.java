package app.hybrx.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** One exercise and its sets, in order. */
public record PlanExerciseView(UUID id, String name, String notes, List<PlanSetView> sets) {

    /**
     * The sets as a coach would write them: "4x8" when they are all the same, the count otherwise.
     *
     * <p>Most schedules repeat one prescription, and collapsing it is what makes a card scannable —
     * four rows saying "8" tell you less than one line saying "4x8". A pyramid does not collapse, so
     * it gets the count alone rather than a number that would be a lie about three of its four sets.
     *
     * @return null when there are no sets, so the caller can leave the line out entirely
     */
    public String describeSets() {
        if (sets.isEmpty()) {
            return null;
        }
        String first = sets.get(0).reps();
        boolean uniform = sets.stream().allMatch(set -> Objects.equals(set.reps(), first));
        return uniform && first != null ? sets.size() + "x" + first : String.valueOf(sets.size());
    }

    /**
     * The rest, when every set shares one — "90", for the card to render as "90s rest".
     *
     * <p>Same rule as {@link #describeSets()}: a single number is printed only when it is true of
     * every set. Mixed rests print nothing rather than the first one.
     */
    public Short uniformRestSeconds() {
        if (sets.isEmpty()) {
            return null;
        }
        Short first = sets.get(0).restSeconds();
        boolean uniform = sets.stream().allMatch(set -> Objects.equals(set.restSeconds(), first));
        return uniform ? first : null;
    }

    /**
     * Il carico, quando è lo stesso su tutte le serie.
     *
     * <p>Stessa regola di {@link #describeSets()} e {@link #uniformRestSeconds()}: un numero solo si
     * stampa soltanto quando è vero di tutte, perché il primo spacciato per tutti è una bugia su
     * tre serie su quattro. Confronto con {@code compareTo} e non {@code equals}: 60 e 60.0 sono lo
     * stesso carico e due {@code BigDecimal} diversi, e la colonna che dovrebbe collassare
     * resterebbe aperta per una cifra decimale che nessuno ha scritto.
     *
     * @return il carico comune, o null se cambia (o se nessuna serie ne ha uno)
     */
    public BigDecimal uniformWeightKg() {
        if (sets.isEmpty()) {
            return null;
        }
        BigDecimal first = sets.get(0).weightKg();
        if (first == null) {
            return null;
        }
        boolean uniform = sets.stream()
                .allMatch(set -> set.weightKg() != null && set.weightKg().compareTo(first) == 0);
        return uniform ? first : null;
    }

    /**
     * Quattro serie identiche si leggono come una riga sola con un «4×» davanti.
     *
     * <p>È la forma normale di una scheda — nove su dieci sono ripetizioni e carico uguali — e
     * stamparle una per una vuol dire quattro righe che dicono la stessa cosa. Quando invece
     * cambiano, e allora c'è davvero qualcosa da leggere riga per riga, la tabella si apre.
     *
     * <p>Il corpo libero conta come uniforme: non è un carico mancante, è un carico che non c'è per
     * tutte.
     */
    public boolean hasUniformSets() {
        if (sets.isEmpty()) {
            return false;
        }
        String reps = sets.get(0).reps();
        boolean sameReps = sets.stream().allMatch(set -> Objects.equals(set.reps(), reps));
        boolean noWeight = sets.stream().allMatch(set -> set.weightKg() == null);
        return sameReps && (noWeight || uniformWeightKg() != null);
    }
}
