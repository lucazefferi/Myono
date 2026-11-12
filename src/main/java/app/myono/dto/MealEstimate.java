package app.myono.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * What a meal was estimated to contain, before any of it reaches the database.
 *
 * <p>Failure is a value rather than an exception, the same choice {@link ChatReply},
 * {@link GymCoachReply} and {@link ScannedSchedule} make: an athlete photographing their lunch
 * should be told "I could not read that" and keep their day's log, not meet an error page
 * (spec §9.10).
 *
 * <p>Every macro is nullable and that is deliberate. A plate photographed from above has
 * nothing else; a photograph may give kcal and fat and no honest number for the rest. Null means
 * "not known", which a zero would misreport as "none".
 *
 * @param description what the model understood it to be, shown on the row so the numbers are
 *                    reviewable — "620 kcal" is unreviewable, "150g pollo, 60g orzo" is not
 * @param messageKey  i18n key explaining why there is no estimate; null on success
 * @param items       gli alimenti uno per uno, con le loro cifre (03/11): vuoto quando il modello non li ha dati o non
 *                    tornavano con il totale ({@link #withItems}), mai null
 */
public record MealEstimate(String description, Integer kcal, BigDecimal carbsG, BigDecimal proteinG,
        BigDecimal fatG, String messageKey, List<MealItem> items) {

    public MealEstimate {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /** Una stima senza alimenti: un pasto riusato di prima del 03/11, un rifiuto, una prova. */
    public MealEstimate(String description, Integer kcal, BigDecimal carbsG, BigDecimal proteinG,
            BigDecimal fatG, String messageKey) {
        this(description, kcal, carbsG, proteinG, fatG, messageKey, List.of());
    }

    /**
     * What a plausible meal may contain, past which a figure is a misread rather than a meal.
     *
     * <p>Here rather than in the service that estimates, because they are facts about these numbers
     * rather than about one caller. There is one way in again — the correction form used to be a
     * second, taking figures typed by hand, and had to be held to the same ceilings so that what the
     * estimator threw away could not be typed in instead. Now a correction changes the words and the
     * figures are estimated from them, so everything that reaches these columns has come through
     * here.
     */
    public static final int MAX_KCAL = 10_000;
    public static final BigDecimal MAX_MACRO_G = new BigDecimal("2000");

    /** As long as the column, so a description is cut rather than failing an insert. */
    public static final int MAX_DESCRIPTION = TextLimits.MEAL_TEXT;

    /**
     * Quanti alimenti tiene un pasto al piu'. Quindici: una tavola vera ne ha quattro o cinque, e oltre il modello sta
     * elencando condimenti uno per uno - il prompt gli chiede di raggrupparli. Un elenco piu' lungo non si tiene.
     */
    public static final int MAX_ITEMS = 15;

    /**
     * Di quanto la somma delle calorie degli alimenti puo' scostarsi dalle calorie del pasto: il 10%, e mai meno di
     * {@link #ITEMS_KCAL_FLOOR} kcal (un caffe' da 5 kcal non si rifiuta per un arrotondamento).
     */
    public static final BigDecimal ITEMS_TOLERANCE = new BigDecimal("0.10");
    public static final int ITEMS_KCAL_FLOOR = 20;

    /**
     * Questa stima con i suoi alimenti, se tornano; altrimenti la stessa stima, senza.
     *
     * <p>La regola (03/11): gli alimenti si tengono solo se sono da uno a {@link #MAX_ITEMS}, e la somma delle loro calorie
     * sta entro {@link #ITEMS_TOLERANCE} delle calorie del pasto. E quando si tengono, <b>il totale del pasto diventa la
     * loro somma</b>, calorie e macro: l'elenco e la riga «Totale» sotto devono dire la stessa cosa, o l'atleta legge
     * quattro alimenti che non fanno il loro totale e non si fida di nessuno dei due numeri. Lo scarto concesso e' dentro
     * all'incertezza di una stima, quindi il totale si muove di poco. Fuori da quello scarto le due letture non sono lo
     * stesso pasto, e si tiene quella del pasto intero, che e' quella che c'era prima: gli alimenti non fanno mai fallire
     * il pasto.
     */
    public MealEstimate withItems(List<MealItem> candidates) {
        if (candidates == null || candidates.isEmpty() || candidates.size() > MAX_ITEMS || kcal == null) {
            return withoutItems();
        }
        int sumKcal = 0;
        int sumCarbs = 0;
        int sumProtein = 0;
        int sumFat = 0;
        for (MealItem item : candidates) {
            sumKcal += item.kcal();
            sumCarbs += item.carbsG();
            sumProtein += item.proteinG();
            sumFat += item.fatG();
        }
        BigDecimal allowed = BigDecimal.valueOf(kcal).multiply(ITEMS_TOLERANCE)
                .max(BigDecimal.valueOf(ITEMS_KCAL_FLOOR));
        boolean coherent = BigDecimal.valueOf(Math.abs(sumKcal - kcal)).compareTo(allowed) <= 0;
        if (!coherent || sumKcal > MAX_KCAL || BigDecimal.valueOf(Math.max(sumCarbs, Math.max(sumProtein, sumFat)))
                .compareTo(MAX_MACRO_G) > 0) {
            return withoutItems();
        }
        return new MealEstimate(description, sumKcal, grams(sumCarbs), grams(sumProtein), grams(sumFat), messageKey,
                candidates);
    }

    /** La stessa stima senza alimenti: quando non tornano, o quando il loro testo non passa il controllo. */
    public MealEstimate withoutItems() {
        return new MealEstimate(description, kcal, carbsG, proteinG, fatG, messageKey, List.of());
    }

    private static BigDecimal grams(int grams) {
        return BigDecimal.valueOf(grams).setScale(1);
    }

    public static MealEstimate unavailable(String messageKey) {
        return new MealEstimate(null, null, null, null, null, messageKey);
    }

    /** True when the model answered and something usable came back. */
    public boolean isEstimated() {
        return messageKey == null && description != null && !isEmpty();
    }

    /** True when nothing at all was estimated — a row like this is not worth storing. */
    public boolean isEmpty() {
        return kcal == null && carbsG == null && proteinG == null && fatG == null;
    }
}
