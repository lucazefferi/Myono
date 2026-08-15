package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import app.koraei.dto.WrittenDiet;

/**
 * The written eating plan, and the two things that make it worth having.
 *
 * <p>Davide asked for a "scheda alimentare seria e ben fatta, con piatti e grammature coerenti con
 * peso sesso altezza stile di vita e obiettivi". Both halves of that are testable in different ways:
 * the coherence is a property of the prompt — the five figures have to reach it, and the targets this
 * application already computes have to be handed over rather than asked for again — and the dishes and
 * grammages are a property of the parser, which is what decides whether a reply becomes a plan.
 *
 * <p>What is deliberately not tested is whether the model writes a good plan. That is not checkable
 * here and a mocked provider would only test the mock.
 */
class DietPlanWriterTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/koraei/service/DietPlanWriter.java");

    private static String source() throws IOException {
        return Files.readString(SERVICE, StandardCharsets.UTF_8);
    }

    private static DietPlanWriter parser() {
        // Only parse() is exercised and it touches none of the collaborators, so they are nulls
        // rather than mocks: a mock would suggest they take part.
        return new DietPlanWriter(null, null, null, null, null, null, null, null, null,
                new ObjectMapper());
    }

    @Test
    @DisplayName("a reply becomes meals with their dishes and amounts")
    void aPlanIsRead() {
        WrittenDiet diet = parser().parse("""
                {"meals":[
                  {"name":"Colazione","at":"07:30","kcal":620,
                   "dishes":[{"food":"Fiocchi d'avena","amount":"80 g"},
                             {"food":"Latte parzialmente scremato","amount":"200 ml"}],
                   "alternative":"Pane integrale 80 g con ricotta 100 g"},
                  {"name":"Pranzo","at":"13:00","kcal":800,
                   "dishes":[{"food":"Riso basmati","amount":"100 g a crudo"}]}],
                 "kcal":2700,"proteinG":150,"carbsG":330,"fatG":75,
                 "notes":"Punto di partenza."}
                """);

        assertThat(diet.exists()).isTrue();
        assertThat(diet.meals()).hasSize(2);
        assertThat(diet.meals().get(0).dishes()).hasSize(2);
        assertThat(diet.meals().get(0).dishes().get(0).amount()).isEqualTo("80 g");
        assertThat(diet.meals().get(0).hasAlternative()).isTrue();
        assertThat(diet.meals().get(1).at()).isEqualTo("13:00");
        assertThat(diet.kcal()).isEqualTo(2700);
        assertThat(diet.proteinG()).isEqualTo((short) 150);
        assertThat(diet.hasNote()).isTrue();
    }

    /** A meal with nothing in it is not a meal. */
    @Test
    @DisplayName("empty meals are dropped rather than drawn empty")
    void emptyMealsAreDropped() {
        WrittenDiet diet = parser().parse("""
                {"meals":[{"name":"Spuntino","dishes":[]},
                          {"name":"Cena","dishes":[{"food":"Salmone","amount":"180 g"}]}]}
                """);

        assertThat(diet.meals()).hasSize(1);
        assertThat(diet.meals().get(0).name()).isEqualTo("Cena");
    }

    /** And a reply that is not a plan does not become an empty page pretending to be one. */
    @Test
    @DisplayName("prose, or nothing at all, is not a plan")
    void rubbishIsRefused() {
        assertThat(parser().parse("Certo! Ecco la tua dieta:").exists()).isFalse();
        assertThat(parser().parse("{\"meals\":[]}").exists()).isFalse();
        assertThat(parser().parse(null).exists()).isFalse();
    }

    /** Nothing arrives from a model unbounded. */
    @Test
    @DisplayName("a reply with fifty meals is cut to the ceiling")
    void theCapsHold() {
        StringBuilder many = new StringBuilder("{\"meals\":[");
        for (int i = 0; i < 50; i++) {
            many.append(i > 0 ? "," : "")
                    .append("{\"name\":\"Pasto\",\"dishes\":[{\"food\":\"Pane\",\"amount\":\"50 g\"}]}");
        }
        many.append("]}");

        assertThat(parser().parse(many.toString()).meals())
                .hasSizeLessThanOrEqualTo(WrittenDiet.MAX_MEALS);
    }

    /**
     * The five figures Davide named, and the sixth thing that keeps the plan honest.
     *
     * <p>The targets are handed over rather than asked for again. An athlete whose monitor says 2700
     * kcal and whose plan adds up to 2200 has two applications, not one — and the monitor's figure is
     * the one computed from the profile, so it is the one both must use.
     */
    @Test
    @DisplayName("the prompt carries weight, sex, height, lifestyle, goals and the day's targets")
    void thePlanIsBuiltFromTheAthlete() throws IOException {
        String source = source();

        assertThat(source)
                .contains("- Weight: ").contains("- Height: ").contains("- Sex: ")
                .contains("- Daily activity outside training: ")
                .contains("WHAT THEY ARE TRAINING FOR: ")
                .contains("WHAT THEY TRAIN IN A WEEK");
        assertThat(source)
                .as("the same targets the monitor shows, not a second computation of them")
                .contains("nutrition.estimatedTargets(userId)")
                .contains("THE DAY'S TARGETS, already computed");
        assertThat(source)
                .as("and which way the weight is going, in the shared wording")
                .contains("WeightTrendPrompt.appendTo(text, weights.trendFor(userId))");
    }

    /** Grammages are the request, so the rule is first and it is not a suggestion. */
    @Test
    @DisplayName("every dish is required to carry an amount")
    void theAmountsAreThePoint() throws IOException {
        assertThat(source())
                .contains("EVERY DISH CARRIES AN AMOUNT")
                .contains("A dish without one is not a plan");
    }

    /**
     * The two things that would make this a prescription, both refused.
     *
     * <p>A floor under the calories, and no therapeutic diet. The floor is computed from the
     * athlete's own target rather than being a constant, because 1200 kcal is a floor for one person
     * and a third of a day for another.
     */
    @Test
    @DisplayName("it will not write a starvation plan or a diet for a condition")
    void itStaysOnTheRightSideOfTheLine() throws IOException {
        String source = source();

        assertThat(source).contains("NEVER GO BELOW the calorie floor");
        assertThat(source).contains("- FLOOR: never write a plan under ");
        assertThat(source).contains("Math.max(1200, (int) Math.round(targets.kcal() * 0.75))");
        assertThat(source)
                .contains("NO THERAPEUTIC DIET")
                .contains("belongs with a dietitian or a doctor");
    }
}
