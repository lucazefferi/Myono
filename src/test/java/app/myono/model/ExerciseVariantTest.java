package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ExerciseKey;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.TextLimits;

/**
 * The variant of an exercise is a free text with one stored form (23/12, Luca: «La variante è un testo libero scelto da
 * utente», «ogni esercizio ha uno storico diverso per le varianti»): what the columns' check of V302 accepts, and what the
 * key of the history compares.
 */
class ExerciseVariantTest {

    @Test
    @DisplayName("una variante si tiene pulita: uno spazio fra le parole, niente «|», al più 40 caratteri, vuota è nessuna")
    void aVariantIsStoredClean() {
        assertThat(ExerciseVariant.clean("  braccio \n singolo  ")).isEqualTo("braccio singolo");
        assertThat(ExerciseVariant.clean("con|sbarra")).as("the bar splits the key: never inside a variant").isEqualTo("con/sbarra");
        assertThat(ExerciseVariant.clean("   ")).isNull();
        assertThat(ExerciseVariant.clean(null)).isNull();
        String long41 = "a".repeat(39) + " b";
        assertThat(ExerciseVariant.clean(long41)).as("cut at the limit, and never left with a space at the end")
                .isEqualTo("a".repeat(39));
        assertThat(ExerciseVariant.clean("è".repeat(60))).hasSize(TextLimits.EXERCISE_VARIANT);
        assertThat(ExerciseVariant.MAX).as("one number for the box of the page and for the column").isEqualTo(40)
                .isEqualTo(TextLimits.EXERCISE_VARIANT);
    }

    @Test
    @DisplayName("la variante è un esercizio suo: un'altra chiave dello storico, uguale con maiuscole e spazi diversi")
    void aVariantIsAnExerciseOfItsOwn() {
        ExerciseKey plain = ExerciseKey.ofLine("Triceps_Pushdown", "Push down al cavo", null);
        ExerciseKey oneArm = ExerciseKey.ofLine("Triceps_Pushdown", "Push down al cavo", "Braccio singolo");

        assertThat(oneArm).isNotEqualTo(plain);
        assertThat(oneArm).isEqualTo(ExerciseKey.ofLine("Triceps_Pushdown", "x", "  braccio   SINGOLO "));
        assertThat(oneArm.hasVariant()).isTrue();
        assertThat(plain.hasVariant()).isFalse();
        assertThat(ExerciseKey.ofLine("Triceps_Pushdown", "x", " ")).as("an empty variant is the exercise").isEqualTo(plain);
        assertThat(ExerciseVariant.key("Braccio Singolo")).isEqualTo("braccio singolo");
        assertThat(ExerciseVariant.key("")).isNull();
    }

    @Test
    @DisplayName("dove c'è una riga sola il nome porta la variante: «Push down al cavo · braccio singolo»")
    void theNameCarriesTheVariant() {
        assertThat(ExerciseVariant.named("Push down al cavo", "braccio singolo")).isEqualTo("Push down al cavo · braccio singolo");
        assertThat(ExerciseVariant.named("Push down al cavo", null)).isEqualTo("Push down al cavo");
        assertThat(ExerciseVariant.named("Push down al cavo", "  ")).isEqualTo("Push down al cavo");
        assertThat(new PlanExerciseView(null, "Push down al cavo", null, java.util.List.of(), "Triceps_Pushdown", null, false,
                null, "con sbarra").named()).isEqualTo("Push down al cavo · con sbarra");
    }
}
