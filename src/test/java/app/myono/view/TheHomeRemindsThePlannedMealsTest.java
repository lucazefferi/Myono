package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WrittenDiet;

/**
 * Luca, 11/10, con la carta del cibo della home aperta sui pasti di oggi: <i>«aggiungi il reminder della dieta prevista
 * in base al piano alimentare caricato, come era prima. Se non c'è nessun piano non mostrare reminder, se c'è ma non per
 * quel giorno indica "nessuna ricetta per oggi"»</i>. La giornata della prova è sabato 26/09, alle 8:30.
 */
class TheHomeRemindsThePlannedMealsTest {

    /** The plan reminder of the home, the fold or the empty card, or null when there is none. */
    private static String reminderOn(HomePages home) throws Exception {
        String page = home.render(Map.of());
        int at = page.indexOf("class=\"nutrition-next");
        if (at < 0) {
            return null;
        }
        return page.contains("<details class=\"nutrition-next\"")
                ? TemplatePages.element(page, "<details class=\"nutrition-next\"")
                : TemplatePages.element(page, "<div class=\"nutrition-next is-empty\"");
    }

    /**
     * Luca, 10/12, with the home's food box and the plan list crossed out in «Dettagli alimentazione»: <i>«Elimina ciò che è
     * previsto dal piano da dettagli alimentazione e fai in modo che l'elenco si apra cliccando la voce»</i>. The plan of the
     * day is inside the reminder, closed; «Dettagli alimentazione» no longer has it.
     */
    @Test
    @DisplayName("con un piano che ha il sabato: i pasti di oggi dentro al promemoria, chiuso, e non in «Dettagli alimentazione»")
    void thePlanSaysWhatIsOnToday() throws Exception {
        HomePages home = new HomePages();
        when(home.dietPlans.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());

        String reminder = reminderOn(home);

        assertThat(reminder).isNotNull().startsWith("<details class=\"nutrition-next\">")
                .contains("<summary class=\"nutrition-next-sum\">").contains("class=\"plan-meals\"")
                .contains("Pranzo").contains("13:00").contains("Pasta 90 g")
                .as("il lunedì non è oggi").doesNotContain("Fiocchi d&#39;avena").doesNotContain("Riso 100 g");
        String page = home.render(Map.of());
        assertThat(TemplatePages.element(page, "<details class=\"nutrition-fold\""))
                .as("«Dettagli alimentazione» senza il piano").doesNotContain("plan-meals").doesNotContain("Dal tuo piano");
    }

    @Test
    @DisplayName("con un piano senza pasti per oggi né domani: «Nessuna ricetta per oggi», una carta che non si apre")
    void aPlanWithNothingToday() throws Exception {
        HomePages home = new HomePages();
        WrittenDiet full = BodyPages.Diet.plan();
        when(home.dietPlans.current(BodyPages.ATHLETE)).thenReturn(new WrittenDiet(full.writtenAt(), full.kcal(),
                full.proteinG(), full.carbsG(), full.fatG(), List.of(full.meals().get(0)), null, full.source()));

        assertThat(reminderOn(home)).isNotNull().contains("Oggi dal piano").contains("Nessuna ricetta per oggi")
                .doesNotContain("<details").doesNotContain("plan-meals");
    }

    @Test
    @DisplayName("senza un piano: nessun promemoria")
    void noPlanNoReminder() throws Exception {
        HomePages home = new HomePages();

        assertThat(reminderOn(home)).isNull();
    }

    /**
     * Luca, 13/10, con la carta della home e le righe sottolineate: <i>«Comprimi e lascia solo il nome del pasto (colazione
     * pranzo ecc) con V affianco a far capire che è espandibile e cliccandolo apre i dettagli»</i>. Ogni pasto è una piega
     * chiusa: nel titolo il nome, l'ora e «Adesso», i piatti dentro. Dal 01/12 solo in «Oggi mangi» di «Piano alimentare»:
     * sulla home le righe sono quelle del mock del box (la prova sotto).
     */
    @Test
    @DisplayName("in «Piano alimentare» ogni pasto è una piega chiusa: il nome e l'ora fuori, i piatti dentro")
    void everyMealIsAClosedFold() throws Exception {
        HomePages home = new HomePages();
        when(home.dietPlans.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.store.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());

        for (String list : List.of(
                TemplatePages.element(BodyPages.render("diet/plan", diet.plan(Map.of()).model()), "class=\"card diet-today\""))) {
            java.util.regex.Matcher fold = java.util.regex.Pattern.compile(
                    "<details class=\"diet-today-fold\"( open)?>\\s*<summary class=\"diet-today-when\">(.*?)</summary>(.*?)</details>",
                    java.util.regex.Pattern.DOTALL).matcher(list);
            int folds = 0;
            while (fold.find()) {
                folds++;
                assertThat(fold.group(1)).as("chiusa").isNull();
                assertThat(fold.group(2)).as("nel titolo il nome, non i piatti").contains("diet-today-name")
                        .doesNotContain("diet-today-dishes");
                assertThat(fold.group(3)).as("i piatti dentro").contains("diet-today-dishes");
            }
            assertThat(folds).as("una piega per pasto").isPositive();
            assertThat(list.replaceAll("(?s)<details class=\"diet-today-fold\".*?</details>", ""))
                    .as("nessun piatto fuori da una piega").doesNotContain("diet-today-dishes");
        }
    }

    /**
     * Inside the reminder the rows of the box's mock (01/12): the tick, the name with the time, the dishes, the kcal. The day of
     * the test is Saturday at 8:30, so lunch at 13 is still to come and says its time; the summary names it.
     */
    @Test
    @DisplayName("aperto, il promemoria ha le righe del piano: la spunta, il nome con l'ora, i piatti")
    void onTheHomeTheRowsOfTheMock() throws Exception {
        HomePages home = new HomePages();
        when(home.dietPlans.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());

        String fold = reminderOn(home);

        String summary = fold.substring(0, fold.indexOf("</summary>"));
        assertThat(summary).contains("Prossimo dal piano").contains("Pranzo").contains("nutrition-fold-v");
        assertThat(fold.substring(fold.indexOf("</summary>"))).contains("class=\"plan-meal-tick\"")
                .contains("plan-meal-dishes").contains("Pasta 90 g").contains("· 13:00");
    }

    /**
     * Opened, the reminder shows first what the next meal holds, dish by dish, then the line «Il tuo piano di oggi», then the
     * day (Luca, 10/12: «premendo prossimo dal piano deve aprire il dettaglio di cosa è previsto prossimo dal piano, poi una
     * riga "il tuo piano di oggi" e sotto elencare tutto»).
     */
    @Test
    @DisplayName("aperto: i piatti del prossimo pasto, poi «Il tuo piano di oggi», poi la giornata")
    void openedTheNextMealComesFirst() throws Exception {
        HomePages home = new HomePages();
        when(home.dietPlans.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());

        String fold = reminderOn(home);
        String body = fold.substring(fold.indexOf("</summary>"));

        int items = body.indexOf("class=\"plan-next-items\"");
        int title = body.indexOf("class=\"plan-meals-title\"");
        int rows = body.indexOf("class=\"plan-meals\"");
        assertThat(items).as("il dettaglio del prossimo pasto").isNotNegative();
        assertThat(title).as("dopo il dettaglio, la riga").isGreaterThan(items);
        assertThat(rows).as("e sotto la giornata").isGreaterThan(title);
        assertThat(body.substring(items, title)).contains("<span class=\"plan-next-food\">Pasta</span>")
                .contains("<span class=\"plan-next-amount\">90 g</span>");
        assertThat(body.substring(title, rows)).contains("Il tuo piano di oggi");
    }
}
