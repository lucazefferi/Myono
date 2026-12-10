package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise;
import app.myono.model.ExerciseLoad;
import app.myono.model.Limb;

/**
 * Gambe, braccia o neutro on every exercise of the catalogue (10/12, Davide: «ogni esercizio a database deve venire
 * etichettato se esercizio per gambe, braccia o neutro (neutro non offre spunta braccio o gamba singola)»).
 */
class EveryExerciseSaysWhereItWorksTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());

    @Test
    @DisplayName("ogni esercizio del catalogo ha la sua etichetta, e una gamba pesante non è mai braccia")
    void everyExerciseIsLabelled() {
        assertThat(CATALOG.all()).allMatch(exercise -> exercise.limb() != null);
        assertThat(CATALOG.all())
                .filteredOn(exercise -> exercise.load() == ExerciseLoad.HEAVY_LEGS || exercise.load() == ExerciseLoad.LIGHT_LEGS)
                .extracting(CatalogExercise::limb).containsOnly(Limb.LEGS);
        assertThat(CATALOG.all()).extracting(CatalogExercise::limb).contains(Limb.LEGS, Limb.ARMS, Limb.NEUTRAL);
    }

    @Test
    @DisplayName("la seduta legge l'etichetta dall'id, o dal nome di un esercizio scritto a mano; un nome sconosciuto non è neutro")
    void theWorkoutReadsTheLabel() {
        CatalogExercise legs = CATALOG.all().stream().filter(e -> e.limb() == Limb.LEGS && !e.retired()).findFirst()
                .orElseThrow();
        assertThat(CATALOG.limbOf(legs.id(), null)).isEqualTo("LEGS");
        assertThat(CATALOG.limbOf(null, legs.nameIt())).isEqualTo("LEGS");
        assertThat(CATALOG.limbOf(null, "Un esercizio che non esiste")).isEqualTo(ExerciseCatalog.UNKNOWN_LIMB);
    }
}
