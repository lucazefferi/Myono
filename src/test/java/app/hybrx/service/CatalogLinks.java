package app.hybrx.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import app.hybrx.model.SupportedLanguage;

/** Il collegamento al catalogo per le prove che non lo guardano: un catalogo vuoto, che non collega niente. */
public final class CatalogLinks {

    public static final CatalogLink NO_CATALOG = on(ExerciseCatalog.of(List.of()));

    /** Un catalogo vuoto, per le prove che non lo guardano. */
    public static final ExerciseCatalog EMPTY_CATALOG = ExerciseCatalog.of(List.of());

    /** I simili di «Sostituisci» sullo stesso catalogo vuoto: nessuno. */
    public static final GymCandidates NO_SWAPS = new GymCandidates(EMPTY_CATALOG);

    /** Uno storico degli esercizi vuoto, per le prove che non lo guardano: nessun carico dell'ultima volta. */
    public static final ExerciseHistory NO_HISTORY =
            new ExerciseHistory(mock(app.hybrx.repository.WorkoutSessionRepository.class));

    private CatalogLinks() {
    }

    /** Il collegamento su questo catalogo, per un atleta che legge l'italiano: il nome standard è quello italiano. */
    public static CatalogLink on(ExerciseCatalog catalog) {
        return on(catalog, SupportedLanguage.ITALIAN);
    }

    /** Lo stesso, per un atleta che legge questa lingua. */
    public static CatalogLink on(ExerciseCatalog catalog, SupportedLanguage language) {
        AthleteLanguage languages = mock(AthleteLanguage.class);
        when(languages.of(any())).thenReturn(language);
        return new CatalogLink(catalog, languages,
                org.mockito.Mockito.mock(app.hybrx.repository.TrainingPlanExerciseRepository.class));
    }
}
