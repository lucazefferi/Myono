package app.myono.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * La scheda com'era scritta, quando il server ha rifiutato di salvare una sua carta (senza script).
 *
 * <p><b>Un invio respinto torna com'era scritto, e la frase si vede</b> ({@code
 * src/main/resources/CLAUDE.md}). La pagina si ridisegna da {@link TrainingPlanView}, cioè da quello
 * che è salvato: un «5000» rifiutato tornava come il 62,5 di prima, cioè il rifiuto buttava via proprio
 * quello che l'atleta doveva correggere. Questa è la scheda salvata con la carta respinta com'era
 * scritta, testo per testo: il «5000», un «70,5», un nome vuoto. Le altre carte, che il modulo non
 * portava, restano come sono salvate (critica dell'architetto, 05/10: con una carta sola nel modulo, la
 * pagina ne mostrava una sola).
 *
 * <p><b>La stessa forma che la pagina legge da una scheda salvata</b>, metodo per metodo - il nome e
 * gli esercizi; di un esercizio id, nome, nota, serie e l'esercizio del catalogo; di una serie id,
 * ripetizioni, {@code weightForInput} e {@code restForInput} - perché il template è uno solo e
 * legge l'una o l'altra ({@code ThePlanSheetComesBackAsTypedTest} le rende tutte e due). Non si
 * aggiungono componenti a {@link PlanSetView}: quella va al modello come JSON
 * ({@code CoachOperations.getGymPlans}), e due campi sempre nulli sarebbero gettoni pagati per niente.
 *
 * <p>Solo gli esercizi di questa scheda: una riga con un id che non è suo non si disegna. Una serie con
 * un id che non è del suo esercizio torna senza id.
 *
 * @param name      il nome come è stato scritto, anche vuoto, o quello salvato se il modulo non lo portava
 * @param exercises gli esercizi nell'ordine della scheda
 */
public record TypedSheet(String name, List<Exercise> exercises) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public TypedSheet {
        exercises = exercises == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exercises));
    }

    /**
     * Un esercizio della scheda, com'era scritto o com'è salvato.
     *
     * @param catalogId l'id del catalogo: quello scelto dalla lista com'era nel modulo, perché un «5000 kg»
     *                  rifiutato non faccia perdere la scelta
     */
    public record Exercise(UUID id, String name, String notes, List<Row> sets, String catalogId) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Exercise {
            sets = sets == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sets));
        }

        /** La prima serie in una riga, com'era scritta: la riga stretta della carta (PlanExerciseView#glance). */
        public String glance(java.util.Locale locale) {
            if (sets == null || sets.isEmpty()) {
                return null;
            }
            Row first = sets.get(0);
            String reps = first.reps() == null || first.reps().isBlank() ? null : first.reps().strip();
            String kg = first.weightTyped() == null || first.weightTyped().isBlank() ? null : first.weightTyped().strip() + " kg";
            if (reps != null && kg != null) {
                return reps + " × " + kg;
            }
            return reps != null ? reps + " rip." : kg;
        }
    }

    /** Una serie com'era scritta: i tre valori come testo, senza leggerli. */
    public record Row(UUID id, String reps, String weightTyped, String restForInput) {

        /** Il carico com'era scritto, nella stessa domanda che la pagina fa a una serie salvata. */
        public String weightForInput(java.util.Locale locale) {
            return weightTyped;
        }
    }

    /** La scheda {@code saved} con le carte che il modulo {@code typed} portava al posto delle loro. */
    public static TypedSheet of(TrainingPlanView saved, PlanSaveForm typed) {
        Map<UUID, PlanSaveForm.ExerciseRow> rows = new java.util.HashMap<>();
        for (PlanSaveForm.ExerciseRow row : nonNull(typed.getExercises())) {
            if (row.getId() != null) {
                rows.putIfAbsent(row.getId(), row);
            }
        }
        List<Exercise> exercises = new ArrayList<>();
        for (PlanExerciseView was : saved.exercises()) {
            PlanSaveForm.ExerciseRow row = rows.get(was.id());
            exercises.add(row == null ? asSaved(was) : asTyped(was, row));
        }
        return new TypedSheet(typed.getName() == null ? saved.name() : typed.getName(), exercises);
    }

    private static Exercise asTyped(PlanExerciseView was, PlanSaveForm.ExerciseRow row) {
        Set<UUID> itsSets = was.sets().stream().map(PlanSetView::id).collect(Collectors.toSet());
        List<Row> sets = new ArrayList<>();
        for (PlanSaveForm.SetRow set : nonNull(row.getSets())) {
            UUID id = set.getId() != null && itsSets.contains(set.getId()) ? set.getId() : null;
            sets.add(new Row(id, set.getReps(), set.getWeightKg(), set.getRestSeconds()));
        }
        return new Exercise(was.id(), row.getName(), row.getNotes(), sets, row.getCatalogId());
    }

    private static Exercise asSaved(PlanExerciseView was) {
        java.util.Locale here = org.springframework.context.i18n.LocaleContextHolder.getLocale();
        List<Row> sets = was.sets().stream()
                .map(set -> new Row(set.id(), set.reps(), set.weightForInput(here), set.restForInput()))
                .toList();
        return new Exercise(was.id(), was.name(), was.notes(), sets, was.catalogId());
    }

    private static <T> List<T> nonNull(List<T> rows) {
        return rows == null ? List.of() : rows.stream().filter(Objects::nonNull).toList();
    }
}
