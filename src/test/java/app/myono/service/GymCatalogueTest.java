package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Equipment;
import app.myono.dto.CatalogExercise.Pattern;
import app.myono.model.BodyArea;
import app.myono.model.GymPlace;

/**
 * <b>Il catalogo che riceve il coach è tutto, meno l'impossibile</b> (28/11, Luca: un prefiltraggio «che ha senso»). Fino
 * ad allora Java sceglieva quattro candidati per spazio, e a un intermedio in palestra completa toglieva lo squat con il
 * bilanciere. Il catalogo vero; i dolori e il luogo sono quelli che la prova dice.
 */
class GymCatalogueTest {

    private static final List<CatalogExercise> ALL = new ExerciseCatalog(app.myono.TestJson.mapper()).all();
    private static final Set<BodyArea> NO_PAIN = EnumSet.noneOf(BodyArea.class);

    private static List<String> ids(GymCatalogue.Allowed allowed) {
        return allowed.exercises().stream().map(CatalogExercise::id).toList();
    }

    @Test
    @DisplayName("in palestra completa e senza dolori il coach riceve ogni esercizio, fondamentali con il bilanciere compresi")
    void theWholeCatalogueInAFullGym() {
        GymCatalogue.Allowed allowed = GymCatalogue.allowed(ALL, GymPlace.FULL_GYM, NO_PAIN, false);

        assertThat(allowed.exercises()).hasSameSizeAs(ALL.stream().filter(exercise -> !exercise.retired()).toList());
        assertThat(ids(allowed)).contains("Barbell_Squat", "Barbell_Deadlift", "Barbell_Bench_Press_-_Medium_Grip");
    }

    @Test
    @DisplayName("il luogo toglie quello che lì non c'è: a corpo libero nessun bilanciere, nessun cavo e nessun manubrio")
    void thePlaceRemovesWhatIsNotThere() {
        GymCatalogue.Allowed bodyweight = GymCatalogue.allowed(ALL, GymPlace.BODYWEIGHT, NO_PAIN, false);

        assertThat(bodyweight.exercises()).isNotEmpty().extracting(CatalogExercise::equipment)
                .doesNotContain(Equipment.BARBELL, Equipment.CABLE, Equipment.DUMBBELL);
        assertThat(GymCatalogue.allowed(ALL, GymPlace.HOME_DUMBBELLS, NO_PAIN, false).exercises())
                .hasSizeGreaterThan(bodyweight.exercises().size());
    }

    /**
     * Dal 30/11 (DA-FARE §115 B): un dolore forte toglie solo i pesanti della zona. Roberto, trainer della prova: <i>«non ti fa
     * fare più niente»</i>; Luca: <i>«non possiamo correre il rischio che consigli di fare squat con 120 kg se segnali un
     * dolore alla schiena»</i>.
     */
    @Test
    @DisplayName("un dolore forte al ginocchio toglie lo squat con il bilanciere e gli affondi carichi; la pressa e la panca restano")
    void aStrongPainRemovesTheHeavyWorkOfItsZone() {
        GymCatalogue.Allowed allowed = GymCatalogue.allowed(ALL, GymPlace.FULL_GYM, EnumSet.of(BodyArea.KNEE), false);

        assertThat(ids(allowed)).doesNotContain("Barbell_Squat").contains("Leg_Press", "Barbell_Bench_Press_-_Medium_Grip");
        assertThat(allowed.exercises()).as("niente di pesante sulle gambe")
                .noneMatch(one -> one.pattern() == Pattern.SQUAT && GymCatalogue.heavy(one));
        assertThat(ids(GymCatalogue.allowed(ALL, GymPlace.FULL_GYM, EnumSet.of(BodyArea.LOWER_BACK), false)))
                .as("la schiena: via lo squat e lo stacco con il bilanciere").doesNotContain("Barbell_Squat", "Barbell_Deadlift");
    }

    @Test
    @DisplayName("una spalla che fa male toglie il lavoro sopra la testa, e solo quello")
    void aSoreShoulderRemovesTheOverheadWork() {
        GymCatalogue.Allowed allowed = GymCatalogue.allowed(ALL, GymPlace.FULL_GYM, NO_PAIN, true);

        assertThat(allowed.exercises()).extracting(CatalogExercise::pattern)
                .doesNotContain(Pattern.VERTICAL_PUSH, Pattern.VERTICAL_PULL);
        assertThat(ids(allowed)).doesNotContainAnyElementsOf(GymCatalogue.OVERHEAD)
                .contains("Barbell_Squat", "Barbell_Bench_Press_-_Medium_Grip");
    }

    /**
     * Ogni id della lista «sopra la testa» è un esercizio vero: un id rinominato nel catalogo resterebbe qui a non togliere
     * niente, e la spalla dell'atleta non sarebbe più protetta da quell'esercizio.
     */
    @Test
    @DisplayName("ogni esercizio «sopra la testa» esiste nel catalogo")
    void everyOverheadIdIsInTheCatalogue() {
        assertThat(ALL.stream().map(CatalogExercise::id).toList()).containsAll(GymCatalogue.OVERHEAD);
    }

    /**
     * Il testo per il coach è sempre lo stesso per lo stesso luogo: è così che il fornitore lo tiene in cache, e che due
     * atleti senza dolori pagano il catalogo una volta sola. Una riga per esercizio, un titolo per schema.
     */
    @Test
    @DisplayName("il blocco del catalogo: una riga per esercizio, un titolo per schema, sempre lo stesso testo")
    void thePromptBlockIsStable() {
        GymCatalogue.Allowed allowed = GymCatalogue.allowed(ALL, GymPlace.FULL_GYM, NO_PAIN, false);
        String block = allowed.promptBlock();

        assertThat(block).isEqualTo(GymCatalogue.allowed(ALL, GymPlace.FULL_GYM, NO_PAIN, false).promptBlock());
        for (CatalogExercise exercise : allowed.exercises()) {
            assertThat(block).as(exercise.id()).contains("\n" + exercise.id() + " | ");
        }
        for (Pattern pattern : Pattern.values()) {
            assertThat(block.split("\n" + pattern.name() + ":\n", -1)).as(pattern.name()).hasSizeLessThanOrEqualTo(2);
        }
        assertThat(block).contains("Barbell_Squat | Barbell back squat | barbell | main | t3 | - | quadriceps | ");
    }
}
