package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise;

/**
 * 10/12, Davide, with the schedule «Metabolico» full of dumbbells where the pictures should be: «guarda quanti esercizi senza
 * immagine», and «togliamo del tutto il richiamo al modello [...] se riesci a interpretarlo già va bene». Java recognises a
 * hand-written name from the catalogue's names and aliases: the most specific key whose every word is in the name.
 */
class AHandWrittenNameIsRecognisedTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());

    private static String idOf(String name) {
        return CATALOG.recognised(name).map(CatalogExercise::id).orElse(null);
    }

    @Test
    @DisplayName("i nomi della cattura diventano l'esercizio del catalogo")
    void theNamesOfTheScreenshotAreRecognised() {
        assertThat(idOf("Leg extension BFR")).isEqualTo("Leg_Extensions");
        assertThat(idOf("Curl braccio singolo su panca Scott")).isEqualTo("Preacher_Curl");
        assertThat(idOf("Tirate al viso")).isEqualTo("Face_Pull");
        assertThat(idOf("Femorali alla macchina")).isEqualTo("Lying_Leg_Curls");
        assertThat(idOf("Croci al cavo basso")).isEqualTo("Low_Cable_Crossover");
        assertThat(idOf("Push down ai cavi braccio singolo")).isEqualTo("Triceps_Pushdown");
        assertThat(idOf("Crunch su panca")).isEqualTo("Crunches");
    }

    @Test
    @DisplayName("una parola sola vale solo come prima parola, finale a parte: «presa» non è la pressa")
    void aOneWordKeyMustBeTheFirstWord() {
        assertThat(idOf("Distensioni - presa stretta")).isEqualTo("Close-Grip_Barbell_Bench_Press");
        assertThat(idOf("Rematore con barra lat - busto eretto")).isEqualTo("Seated_Cable_Rows");
        assertThat(idOf("Spinte strane")).as("«spinte» non è «spinning»").isNull();
        assertThat(idOf("Abduzioni")).isEqualTo("hip-abduction");
    }

    @Test
    @DisplayName("un nome che non dice niente al catalogo resta scritto a mano")
    void aNameNobodyKnowsStaysUnknown() {
        assertThat(CATALOG.recognised("Il giro della morte")).isEmpty();
        assertThat(CATALOG.recognised("")).isEmpty();
        assertThat(CATALOG.withPhotos(null, "Il giro della morte")).isNull();
        assertThat(CATALOG.groupOf("Il giro della morte")).isNull();
        assertThat(CATALOG.isHandWritten(null, "Il giro della morte")).as("non si riconosce: si chiede").isTrue();
        assertThat(CATALOG.isHandWritten(null, "Crunch su panca")).as("si riconosce: non si chiede").isFalse();
    }
}
