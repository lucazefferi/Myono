package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

import app.hybrx.dto.WrittenDiet;

/**
 * Turning a model's reply into a plan somebody can cook from.
 *
 * <p>This used to be tested through the writer that asked Hybrx for a plan of its own. That writer is
 * gone — decided by Davide: <i>"elimina tutta la creazione di scheda alimentare, lascia solo la
 * sezione per caricarla o fotografarla"</i> — and the parser is not, because the surviving half of the
 * feature runs through it: a photograph of the plan a nutritionist wrote, transcribed as it stands.
 *
 * <p>Which makes these tests more important rather than less. Everything that reaches the plan page
 * now comes from somebody's real sheet, so a parser that drops a meal or invents a shape is losing a
 * professional's work rather than a machine's guess.
 */
class DietPlanJsonTest {

    private static final ObjectMapper JSON = app.hybrx.TestJson.mapper();

    private static WrittenDiet parse(String reply) {
        return DietPlanJson.read(JSON, reply);
    }

    @Test
    @DisplayName("a reply becomes meals with their dishes and amounts")
    void aPlanIsRead() {
        WrittenDiet diet = parse("""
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
        WrittenDiet diet = parse("""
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
        assertThat(parse("Certo! Ecco la tua dieta:").exists()).isFalse();
        assertThat(parse("{\"meals\":[]}").exists()).isFalse();
        assertThat(parse(null).exists()).isFalse();
    }


    @Test
    @DisplayName("weekday blocks remain separate when a weekly sheet is parsed")
    void weekdayBoundariesArePreserved() {
        WrittenDiet diet = parse("""
                {"days":[
                  {"day":"MONDAY","meals":[
                    {"name":"Cena","dishes":[{"food":"Manzo","amount":"180 g"}]}]},
                  {"day":"TUESDAY","meals":[
                    {"name":"Colazione","dishes":[{"food":"Pancake","amount":"1 porzione"}]},
                    {"name":"Pranzo","dishes":[{"food":"Riso","amount":"100 g"}]}]}]}
                """);

        assertThat(diet.mealsFor(DayOfWeek.MONDAY))
                .extracting(WrittenDiet.Meal::name)
                .containsExactly("Cena");
        assertThat(diet.mealsFor(DayOfWeek.TUESDAY))
                .extracting(WrittenDiet.Meal::name)
                .containsExactly("Colazione", "Pranzo");
        assertThat(diet.mealsFor(DayOfWeek.MONDAY))
                .extracting(WrittenDiet.Meal::name)
                .doesNotContain("Colazione", "Pranzo");
    }

    @Test
    @DisplayName("duplicate and unknown weekday blocks cannot be appended")
    void malformedDayBlocksAreContained() {
        WrittenDiet diet = parse("""
                {"days":[
                  {"day":"MONDAY","meals":[
                    {"name":"Cena","dishes":[{"food":"Manzo"}]}]},
                  {"day":"MONDAY","meals":[
                    {"name":"Colazione duplicata","dishes":[{"food":"Pancake"}]}]},
                  {"day":"FUNDAY","meals":[
                    {"name":"Intruso","dishes":[{"food":"Pane"}]}]}]}
                """);

        assertThat(diet.meals()).extracting(WrittenDiet.Meal::name)
                .containsExactly("Cena");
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

        assertThat(parse(many.toString()).meals())
                .hasSizeLessThanOrEqualTo(WrittenDiet.MAX_MEALS);
    }

    /**
     * Un totale sotto le 500 kcal - un foglio con i soli spuntini, un numero letto male - la colonna
     * lo rifiuta, e la dieta tornava un 500 dopo la chiamata al modello già pagata (scan, giro 3,
     * S-187). Il parser tiene l'intervallo del {@code CHECK}: fuori, il totale non è detto.
     */
    @org.junit.jupiter.api.Test
    void aTotalTheColumnRefusesIsNotSaid() {
        var diet = parse("""
                {"kcal": 450, "meals": [{"name": "Spuntino", "dishes": [{"food": "Yogurt", "amount": "125 g"}]}]}""");
        org.assertj.core.api.Assertions.assertThat(diet.kcal()).isNull();
        var full = parse("""
                {"kcal": 2200, "meals": [{"name": "Pranzo", "dishes": [{"food": "Riso", "amount": "80 g"}]}]}""");
        org.assertj.core.api.Assertions.assertThat(full.kcal()).isEqualTo(2200);
    }
}
