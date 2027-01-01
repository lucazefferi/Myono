package app.myono.dto;

/**
 * Un alimento di un pasto, con quello che ha portato (03/11).
 *
 * <p>Luca: <i>«nel dettaglio alimentazione deve mostrare un elenco puntato dei singoli alimenti che lui ha stimato con il
 * valore parziale di calorie e macronutrienti che ogni singolo alimento ha portato»</i>. Li scrive il modello nella stessa
 * risposta delle cifre del pasto ({@link app.myono.service.MealEstimateService}), e il server li tiene solo se tornano con
 * il totale ({@link MealEstimate#withItems}).
 *
 * <p>Cifre intere e tutte e quattro, a differenza del pasto: un alimento senza le sue cifre non scompone niente, e con i
 * grammi interi l'elenco somma esattamente al totale che la riga sotto stampa (con i decimali, quattro arrotondamenti
 * davano un grammo di differenza fra la somma letta e il totale scritto).
 *
 * @param name     cosa era, pulito e non piu' lungo di {@link TextLimits#DIET_FOOD}
 * @param quantity quanto («250 g», «un bicchiere»), non piu' lungo di {@link TextLimits#DIET_AMOUNT}; null se il modello
 *                 non l'ha detto
 */
public record MealItem(String name, String quantity, int kcal, int carbsG, int proteinG, int fatG) {

    /** Il nome e la quantita' in una riga: «Tagliatelle fresche cotte, 250 g». */
    public String label() {
        return quantity == null || quantity.isBlank() ? name : name + ", " + quantity;
    }

    /** Its macros as the parts of its calories, for the bar under its name. */
    public MacroSplit split() {
        return new MacroSplit(proteinG, carbsG, fatG);
    }
}
