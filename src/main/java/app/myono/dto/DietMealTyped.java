package app.myono.dto;

import java.util.List;

/**
 * Quello che l'atleta ha scritto nella modifica di un pasto della scheda alimentare, per tornare
 * com'era scritto quando il server la rifiuta (26/09, taglio 6, D7a).
 *
 * <p>Prima un rifiuto tornava su {@code /diet} con la frase in cima alla pagina, la piega chiusa e i
 * campi com'erano nel database: quello che era stato scritto spariva. Il flash sta nella sessione,
 * quindi si serializza; e ogni testo è tagliato un carattere oltre il suo campo, come chiede S-201, con
 * al più {@link WrittenDiet#MAX_DISHES_PER_MEAL} righe: la pagina ne manda quante ne ha il pasto, e
 * una richiesta scritta a mano non porta di più nella sessione.
 *
 * @param at il pasto, come l'ancora della pagina lo chiama: il giorno (o {@code ogni}) e la posizione
 */
public record DietMealTyped(String at, String name, List<String> foods, List<String> amounts,
        String alternative) implements java.io.Serializable {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public DietMealTyped {
        amounts = amounts == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(amounts));
        foods = foods == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(foods));
    }

    /** Quello che è arrivato, tagliato. */
    public static DietMealTyped of(String at, String name, List<String> foods, List<String> amounts,
            String alternative) {
        return new DietMealTyped(at, cut(name, TextLimits.DIET_MEAL_NAME), cutAll(foods, TextLimits.DIET_FOOD),
                cutAll(amounts, TextLimits.DIET_AMOUNT), cut(alternative, TextLimits.DIET_ALTERNATIVE));
    }

    /** L'alimento della riga {@code index}, o null quando la riga non è arrivata. */
    public String food(int index) {
        return index < foods.size() ? foods.get(index) : null;
    }

    /** La porzione della riga {@code index}, o null quando la riga non è arrivata. */
    public String amount(int index) {
        return index < amounts.size() ? amounts.get(index) : null;
    }

    private static List<String> cutAll(List<String> typed, int most) {
        if (typed == null) {
            return List.of();
        }
        return typed.stream().limit(WrittenDiet.MAX_DISHES_PER_MEAL).map(value -> cut(value, most))
                .map(value -> value == null ? "" : value).toList();
    }

    private static String cut(String typed, int most) {
        if (typed == null) {
            return null;
        }
        return typed.length() > most + 1 ? typed.substring(0, most + 1) : typed;
    }
}
