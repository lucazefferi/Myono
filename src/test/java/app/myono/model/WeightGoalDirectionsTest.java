package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Cosa si puo' volere dal proprio peso, e quante di quelle cose insieme.
 *
 * <p><i>"Negli obiettivi nella sezione peso ci deve essere l'opzione mantenimento, ovviamente tutti
 * mutualmente esclusivi tranne ricomposizione che puo' essere sempre messo."</i>
 *
 * <p>Il mantenimento mancava, e la sua assenza non era neutra: chi sta bene com'e' non aveva niente
 * da spuntare, e per il coach "non ho spuntato niente" e "non voglio cambiare peso" sono due cose
 * diverse. La seconda dice a chi scrive la dieta di puntare al pareggio invece che a un deficit.
 */
class WeightGoalDirectionsTest {

    @Test
    @DisplayName("le direzioni sono tre, e la ricomposizione non e' una di esse")
    void thereAreThreeDirections() {
        assertThat(AthleteGoal.weightDirections())
                .containsExactly(AthleteGoal.WEIGHT_LOSS, AthleteGoal.WEIGHT_GAIN,
                        AthleteGoal.WEIGHT_MAINTENANCE);
        assertThat(AthleteGoal.weightDirections())
                .as("la ricomposizione e' cosa fa il corpo a parita' di peso: sta con qualsiasi")
                .doesNotContain(AthleteGoal.BODY_RECOMPOSITION);
    }

    /** Il mantenimento sta nella sezione peso, e non chiede un numero: e' quello di adesso. */
    @Test
    @DisplayName("il mantenimento e' un obiettivo di peso senza numero")
    void maintenanceCarriesNoTarget() {
        assertThat(AthleteGoal.WEIGHT_MAINTENANCE.category())
                .isEqualTo(AthleteGoal.Category.WEIGHT);
        assertThat(AthleteGoal.WEIGHT_MAINTENANCE.needsTargetWeight())
                .as("il peso a cui punta e' quello che ha: chiederlo sarebbe farglielo ribattere")
                .isFalse();
    }

    /**
     * Il rifiuto conta invece di confrontare a coppie.
     *
     * <p>Con due direzioni bastava un {@code &&}; con tre, quel confronto avrebbe lasciato passare
     * "dimagrire + mantenere". Contare vuol dire che la quarta, se mai arrivera', e' un valore in
     * {@code weightDirections()} e nient'altro.
     */
    @Test
    @DisplayName("piu' di una direzione insieme viene rifiutata, in un modo che regge la quarta")
    void twoDirectionsAreRefused() throws IOException {
        String service = Files.readString(
                Path.of("src/main/java/app/myono/service/UserService.java"), StandardCharsets.UTF_8);

        assertThat(service).contains(
                "wanted.stream().filter(AthleteGoal.weightDirections()::contains).count() > 1");
        assertThat(service)
                .as("il confronto a coppie non regge tre valori")
                .doesNotContain("wanted.contains(AthleteGoal.WEIGHT_LOSS) && wanted.contains");
    }

    /** E lo stesso gruppo, lo stesso comportamento, sulla pagina - per chi lo script ce l'ha. */
    @Test
    @DisplayName("anche la pagina spunta una direzione sola")
    void thePageAgrees() throws IOException {
        assertThat(Files.readString(Path.of("src/main/resources/static/js/app.js"),
                StandardCharsets.UTF_8))
                .contains("var DIREZIONI = ['goal-weight_loss', 'goal-weight_gain',"
                        + " 'goal-weight_maintenance'];");
        // Lo script cerca le righe per id: le due pagine lo scrivono. L'ingresso non lo scriveva, e lì le quattro tessere del
        // peso si accendevano tutte (28/11, Davide: «prendere perdere o peso uguale escludono automaticamente le altre due»).
        String id = "th:id=\"'goal-' + ${row.messageSuffix}\"";
        assertThat(Files.readString(Path.of("src/main/resources/templates/fragments/goal-row.html"), StandardCharsets.UTF_8))
                .contains(id);
        assertThat(Files.readString(Path.of("src/main/resources/templates/onboarding/goals.html"), StandardCharsets.UTF_8))
                .contains("fragments/goal-row :: row(");
    }

    @ParameterizedTest
    @DisplayName("ogni obiettivo del peso ha un'etichetta nelle due lingue")
    @EnumSource(value = AthleteGoal.class, names = {"WEIGHT_LOSS", "WEIGHT_GAIN",
            "WEIGHT_MAINTENANCE", "BODY_RECOMPOSITION"})
    void everyWeightGoalIsNamed(AthleteGoal goal) throws IOException {
        for (String bundle : new String[] {"/messages.properties", "/messages_it.properties"}) {
            Properties labels = new Properties();
            try (var stream = WeightGoalDirectionsTest.class.getResourceAsStream(bundle)) {
                labels.load(new java.io.InputStreamReader(stream, StandardCharsets.UTF_8));
            }
            assertThat(labels).containsKey("goals.goal." + goal.messageSuffix());
        }
    }
}
