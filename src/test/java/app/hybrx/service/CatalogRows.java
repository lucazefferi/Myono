package app.hybrx.service;

import java.util.List;

import app.hybrx.dto.CatalogExercise;
import app.hybrx.model.ExerciseLoad;
import app.hybrx.model.GymPlace;

/** Una riga del catalogo per le prove che guardano i nomi: il resto ha valori che passano i controlli del file. */
public final class CatalogRows {

    private CatalogRows() {
    }

    public static CatalogExercise row(String id, String it, String en, List<String> aliases, List<String> words,
            boolean retired) {
        return new CatalogExercise(id, "hybrx", it, en, aliases, words, CatalogExercise.Pattern.CORE,
                CatalogExercise.Equipment.BODY_ONLY, CatalogExercise.Level.BEGINNER, CatalogExercise.Role.ACCESSORY, 1,
                false, ExerciseLoad.CORE, GymPlace.BODYWEIGHT, List.of(), CatalogExercise.Dose.REPS, "Come si fa.",
                "How it is done.", List.of(CatalogExercise.Muscle.ABDOMINALS), List.of(), retired);
    }
}
