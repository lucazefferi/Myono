package app.hybrx.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Il foglio «Modifica scheda» com'era scritto, quando il server ha rifiutato di salvarlo.
 *
 * <p><b>Un invio respinto torna com'era scritto, e la frase si vede</b> ({@code
 * src/main/resources/CLAUDE.md}). Il foglio si ridisegna da {@link TrainingPlanView}, cioè da quello
 * che è salvato: un «5000» rifiutato tornava come il 62,5 di prima, e le tre serie aggiunte col «+»
 * sparivano, cioè il rifiuto buttava via proprio quello che l'atleta doveva correggere. Questo è lo
 * stesso foglio con i valori del modulo, testo per testo: il «5000», un «70,5», un nome vuoto.
 *
 * <p><b>La stessa forma che il foglio legge da una scheda salvata</b>, metodo per metodo - il nome e
 * gli esercizi; di un esercizio id, nome, nota, serie e l'esercizio del catalogo scelto; di una serie id, ripetizioni,
 * {@code weightForInput} e {@code restForInput} - perché il template è uno solo e
 * legge l'una o l'altra ({@code ThePlanSheetComesBackAsTypedTest} le rende tutte e due). Non si
 * aggiungono componenti a {@link PlanSetView}: quella va al modello come JSON
 * ({@code CoachOperations.getGymPlans}), e due campi sempre nulli sarebbero gettoni pagati per niente.
 *
 * <p>Solo gli esercizi di questa scheda: una riga con un id che non è suo non si disegna, come
 * {@code applySnapshot} non la scrive. Una serie con un id che non è del suo esercizio torna come
 * serie nuova, senza id.
 *
 * @param name      il nome come è stato scritto, anche vuoto
 * @param exercises gli esercizi nell'ordine del modulo, cioè dello schermo
 */
public record TypedSheet(String name, List<Exercise> exercises) {

    /**
     * Un esercizio del foglio com'era scritto.
     *
     * @param catalogId l'id scelto dalla lista com'era nel modulo: un «5000 kg» rifiutato non fa perdere la scelta
     */
    public record Exercise(UUID id, String name, String notes, List<Row> sets, String catalogId) {
    }

    /** Una serie del foglio com'era scritta: i tre valori come testo, senza leggerli. */
    public record Row(UUID id, String reps, String weightForInput, String restForInput) {
    }

    /** Il foglio della scheda {@code saved} con quello che il modulo {@code typed} portava. */
    public static TypedSheet of(TrainingPlanView saved, PlanSaveForm typed) {
        Map<UUID, PlanExerciseView> ours = saved.exercises().stream()
                .collect(Collectors.toMap(PlanExerciseView::id, Function.identity()));
        List<Exercise> exercises = new ArrayList<>();
        for (PlanSaveForm.ExerciseRow row : nonNull(typed.getExercises())) {
            PlanExerciseView was = row.getId() == null ? null : ours.get(row.getId());
            if (was == null) {
                continue;
            }
            Set<UUID> itsSets = was.sets().stream().map(PlanSetView::id).collect(Collectors.toSet());
            List<Row> sets = new ArrayList<>();
            for (PlanSaveForm.SetRow set : nonNull(row.getSets())) {
                UUID id = set.getId() != null && itsSets.contains(set.getId()) ? set.getId() : null;
                sets.add(new Row(id, set.getReps(), set.getWeightKg(), set.getRestSeconds()));
            }
            exercises.add(new Exercise(was.id(), row.getName(), row.getNotes(), sets, row.getCatalogId()));
        }
        return new TypedSheet(typed.getName() == null ? saved.name() : typed.getName(), exercises);
    }

    private static <T> List<T> nonNull(List<T> rows) {
        return rows == null ? List.of() : rows.stream().filter(Objects::nonNull).toList();
    }
}
