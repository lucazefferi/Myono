package app.myono.service;

import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

import app.myono.dto.CatalogExercise;

/**
 * Gli esercizi che possono prendere il posto di un altro su una scheda: «Sostituisci». Tutto in memoria, sul catalogo:
 * nessuna query, nessun modello.
 *
 * <p>Fino al 28/11 questa classe sceglieva anche i quattro candidati di ogni spazio di una scheda nuova, con un
 * punteggio, e il modello sceglieva fra quelli. Ora la scheda la progetta il coach da tutto il catalogo
 * ({@link GymDesigner}, {@link GymCatalogue}), e qui resta la sostituzione, che è dell'atleta.
 */
@Component
public class GymCandidates {

    /** Quanti simili proporre in «Sostituisci»: abbastanza per scegliere, pochi per un foglio corto. */
    public static final int HOW_MANY = 4;

    private final ExerciseCatalog catalog;

    public GymCandidates(ExerciseCatalog catalog) {
        this.catalog = catalog;
    }

    /**
     * Gli esercizi che possono prendere il posto di questo su una scheda: «Sostituisci» (§8, lotto 4), calcolati qui e
     * senza modello. Lo stesso schema di movimento, contati allo stesso modo (ripetizioni, secondi o metri: la
     * sostituzione tiene le ripetizioni, e un plank sostituito con un dead bug restava «30-45"» - scan del ramo,
     * 05/10), non ritirati; prima quelli che si fanno dove si fa lui (il luogo dell'atleta la scheda non lo sa) e con
     * una tecnica non più difficile, poi quelli dello stesso ruolo, e a pari merito il più comune, che il catalogo
     * mette prima. Al più {@value #HOW_MANY}; niente per un id che il catalogo non conosce, e niente per chi è il
     * solo del suo movimento contato così (il sollevamento del sandbag, il solo trasporto a ripetizioni; il farmer's walk
     * lo era fino al 24/11, quando sono arrivati quello con i kettlebell e i trasporti sopra la testa).
     */
    public List<CatalogExercise> similarTo(String catalogId) {
        CatalogExercise exercise = catalog.find(catalogId).orElse(null);
        if (exercise == null) {
            return List.of();
        }
        return catalog.all().stream()
                .filter(other -> !other.retired() && !other.id().equals(exercise.id())
                        && other.pattern() == exercise.pattern() && other.dose() == exercise.dose())
                .sorted(Comparator.comparingInt((CatalogExercise other) ->
                                GymCatalogue.PLACES.indexOf(other.minPlace()) <= GymCatalogue.PLACES.indexOf(exercise.minPlace())
                                        && other.technique() <= exercise.technique() ? 0 : 1)
                        .thenComparingInt(other -> other.role() == exercise.role() ? 0 : 1))
                .limit(HOW_MANY)
                .toList();
    }

    /**
     * Tutti gli esercizi che possono prendere il posto di questo, oltre ai simili (25/11, il catalogo con i filtri in
     * «Sostituisci»: «O cerca fra tutti»): quelli contati allo stesso modo - ripetizioni, secondi o metri, perché la
     * sostituzione tiene le serie e i recuperi della carta - non ritirati, e non lui. Qualunque schema: chi cerca fra tutti
     * sceglie da sé, i filtri del foglio partono dalla sua zona e dal suo tipo. Nell'ordine del catalogo; niente per un id
     * che il catalogo non conosce.
     */
    public List<CatalogExercise> countedAlike(String catalogId) {
        CatalogExercise exercise = catalog.find(catalogId).orElse(null);
        if (exercise == null) {
            return List.of();
        }
        return catalog.all().stream()
                .filter(other -> !other.retired() && !other.id().equals(exercise.id()) && other.dose() == exercise.dose())
                .toList();
    }

    /** Se un esercizio può prendere il posto di un altro: uno dei simili, o uno contato allo stesso modo. */
    public boolean canReplace(String catalogId, String withId) {
        return withId != null && countedAlike(catalogId).stream().anyMatch(other -> other.id().equals(withId));
    }
}
