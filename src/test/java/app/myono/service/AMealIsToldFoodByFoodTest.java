package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.MealEstimate;
import app.myono.dto.MealItem;
import app.myono.dto.TextLimits;

/**
 * Un pasto detto alimento per alimento, ognuno con quello che ha portato (03/11).
 *
 * <p>Luca: <i>«nel dettaglio alimentazione deve mostrare un elenco puntato dei singoli alimenti che lui ha stimato con il
 * valore parziale di calorie e macronutrienti che ogni singolo alimento ha portato»</i>. Il modello li scrive nella
 * stessa risposta del totale; qui si prova quello che il server ne tiene: tutti o nessuno, solo se sommano al pasto, e
 * quando li tiene il totale del pasto e' la loro somma - l'elenco e la riga «Totale» dicono la stessa cosa. E mai un
 * pasto perso per colpa degli alimenti.
 */
class AMealIsToldFoodByFoodTest {

    private static MealEstimateService parser() {
        // Solo parse(), che non tocca i collaboratori: null e non mock, come in AMealIsCountedNotCommentedTest.
        return new MealEstimateService(null, null, null, app.myono.TestJson.mapper(), null, new CoachTopicPolicy(), null);
    }

    /** Il pasto del mock B: 1180 kcal in quattro alimenti. */
    private static final String LUNCH = """
            {"description":"Tagliatelle al ragu di salsiccia, cotoletta e carote","kcal":1150,
             "carbsG":115,"proteinG":50,"fatG":55,"items":[
              {"name":"Tagliatelle fresche cotte","quantity":"250 g","kcal":400,"carbsG":72,"proteinG":14,"fatG":5},
              {"name":"Salsiccia e condimento","quantity":"80 g","kcal":260,"carbsG":1,"proteinG":12,"fatG":23},
              {"name":"Carne impanata fritta","quantity":"150 g","kcal":390,"carbsG":22,"proteinG":24,"fatG":22},
              {"name":"Carote condite","quantity":"150 g","kcal":130,"carbsG":23,"proteinG":2,"fatG":4}]}
            """;

    @Test
    @DisplayName("gli alimenti che sommano al pasto restano, e il totale del pasto diventa la loro somma")
    void theFoodsThatAddUpStay() {
        MealEstimate meal = parser().parse(LUNCH);

        assertThat(meal.isEstimated()).isTrue();
        assertThat(meal.items()).extracting(MealItem::label).containsExactly(
                "Tagliatelle fresche cotte, 250 g", "Salsiccia e condimento, 80 g",
                "Carne impanata fritta, 150 g", "Carote condite, 150 g");
        assertThat(meal.items().get(0)).isEqualTo(new MealItem("Tagliatelle fresche cotte", "250 g", 400, 72, 14, 5));
        assertThat(meal.kcal()).as("1180 e non i 1150 del modello: la riga «Totale» e' la somma che si legge")
                .isEqualTo(1180);
        assertThat(meal.carbsG()).isEqualByComparingTo("118");
        assertThat(meal.proteinG()).isEqualByComparingTo("52");
        assertThat(meal.fatG()).isEqualByComparingTo("54");
    }

    @Test
    @DisplayName("alimenti che non sommano al pasto se ne vanno, e restano le cifre del pasto intero")
    void theFoodsThatDoNotAddUpGo() {
        // 1180 contro 1400: il 16% di scarto, oltre il 10%.
        MealEstimate meal = parser().parse(LUNCH.replace("\"kcal\":1150", "\"kcal\":1400"));

        assertThat(meal.isEstimated()).as("il pasto si registra lo stesso").isTrue();
        assertThat(meal.items()).isEmpty();
        assertThat(meal.kcal()).isEqualTo(1400);
        assertThat(meal.carbsG()).isEqualByComparingTo("115");
    }

    @Test
    @DisplayName("un alimento che non si legge toglie tutto l'elenco: senza di lui gli altri non sommano")
    void oneUnreadableFoodTakesTheListAway() {
        for (String broken : new String[] {
                LUNCH.replace("\"proteinG\":12", "\"proteinG\":null"),
                LUNCH.replace("\"name\":\"Carote condite\"", "\"name\":\"  \""),
                LUNCH.replace("\"kcal\":130", "\"kcal\":-130"),
                LUNCH.replace("\"fatG\":23", "\"fatG\":5000")}) {
            MealEstimate meal = parser().parse(broken);
            assertThat(meal.isEstimated()).isTrue();
            assertThat(meal.items()).as(broken).isEmpty();
            assertThat(meal.kcal()).isEqualTo(1150);
        }
    }

    @Test
    @DisplayName("piu' di quindici alimenti non si tengono")
    void atMostFifteen() {
        StringBuilder many = new StringBuilder("{\"description\":\"Un buffet\",\"kcal\":160,\"items\":[");
        for (int i = 0; i < MealEstimate.MAX_ITEMS + 1; i++) {
            many.append(i == 0 ? "" : ",").append(
                    "{\"name\":\"Oliva\",\"quantity\":\"1\",\"kcal\":10,\"carbsG\":0,\"proteinG\":0,\"fatG\":1}");
        }
        MealEstimate meal = parser().parse(many.append("]}").toString());

        assertThat(meal.isEstimated()).isTrue();
        assertThat(meal.items()).isEmpty();
    }

    @Test
    @DisplayName("un nome lungo si taglia alla colonna, e senza quantita' resta il nome")
    void aLongNameIsCut() {
        String longName = "Pasta ".repeat(40);
        MealEstimate meal = parser().parse("""
                {"description":"Pasta","kcal":300,"items":[
                 {"name":"%s","kcal":300,"carbsG":60,"proteinG":10,"fatG":2}]}
                """.formatted(longName));

        assertThat(meal.items()).hasSize(1);
        assertThat(meal.items().get(0).name()).hasSizeLessThanOrEqualTo(TextLimits.DIET_FOOD);
        assertThat(meal.items().get(0).quantity()).isNull();
        assertThat(meal.items().get(0).label()).isEqualTo(meal.items().get(0).name());
    }

    @Test
    @DisplayName("un caffe' da 5 kcal non si rifiuta per un arrotondamento: lo scarto ha un minimo")
    void aSmallDrinkHasAFloor() {
        MealEstimate coffee = new MealEstimate("Caffe'", 5, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, null)
                .withItems(java.util.List.of(new MealItem("Caffe' con zucchero", "1 tazzina", 20, 5, 0, 0)));

        assertThat(coffee.items()).hasSize(1);
        assertThat(coffee.kcal()).isEqualTo(20);
    }

    @Test
    @DisplayName("una risposta senza alimenti e' il pasto di sempre")
    void noFoodsIsTheMealAsBefore() {
        MealEstimate meal = parser().parse("""
                {"description":"150 g pollo, 60 g orzo","kcal":420,"carbsG":45,"proteinG":38,"fatG":8}
                """);

        assertThat(meal.isEstimated()).isTrue();
        assertThat(meal.items()).isEmpty();
        assertThat(meal.kcal()).isEqualTo(420);
    }
}
