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

    private static String reminderOn(HomePages home) throws Exception {
        String page = home.render(Map.of());
        int at = page.indexOf("class=\"nutrition-plan-today\"");
        return at < 0 ? null : TemplatePages.element(page, "class=\"nutrition-plan-today\"");
    }

    @Test
    @DisplayName("con un piano che ha il sabato: i pasti di oggi del piano, sotto i pasti registrati")
    void thePlanSaysWhatIsOnToday() throws Exception {
        HomePages home = new HomePages();
        when(home.dietPlans.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());

        String reminder = reminderOn(home);

        assertThat(reminder).isNotNull().contains("Dal tuo piano").contains("Pranzo").contains("13:00").contains("Pasta 90 g")
                .as("il lunedì non è oggi").doesNotContain("Fiocchi d&#39;avena").doesNotContain("Riso 100 g");
        String page = home.render(Map.of());
        assertThat(page.indexOf("class=\"nutrition-plan-today\"")).as("sotto i pasti di oggi")
                .isGreaterThan(page.indexOf("id=\"pasti\""));
    }

    @Test
    @DisplayName("con un piano senza pasti per oggi: «Nessuna ricetta per oggi»")
    void aPlanWithNothingToday() throws Exception {
        HomePages home = new HomePages();
        WrittenDiet full = BodyPages.Diet.plan();
        when(home.dietPlans.current(BodyPages.ATHLETE)).thenReturn(new WrittenDiet(full.writtenAt(), full.kcal(),
                full.proteinG(), full.carbsG(), full.fatG(), List.of(full.meals().get(0)), null, full.source()));

        assertThat(reminderOn(home)).isNotNull().contains("Dal tuo piano").contains("Nessuna ricetta per oggi")
                .doesNotContain("diet-today-list");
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
     * Sulla home, dal 01/12, il piano di oggi come nel mock del box (Luca: «le grafiche di dettagli alimentazione [...] deve
     * essere uguale come stile grafico»): righe aperte, con la spunta, il nome, i piatti sotto e le calorie, e accanto al titolo
     * quanti pasti hanno l'ora alle spalle. Niente pieghe. La giornata della prova è sabato alle 8:30: il pranzo delle 13 è da
     * venire, e dice l'ora.
     */
    @Test
    @DisplayName("sulla home il piano di oggi è a righe aperte: la spunta, il nome con l'ora, i piatti, il conto accanto al titolo")
    void onTheHomeTheRowsOfTheMock() throws Exception {
        HomePages home = new HomePages();
        when(home.dietPlans.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());

        String list = reminderOn(home);

        assertThat(list).doesNotContain("<details").contains("class=\"plan-meals\"").contains("class=\"plan-meal-tick\"")
                .contains("plan-meal-dishes").contains("Pasta 90 g").contains("· 13:00")
                .containsPattern("class=\"nutrition-meals-total\">\\d+ di \\d+<");
        // E il promemoria sopra ai comandi: alle 8:30 il prossimo pasto di oggi (DietReminder, DietReminderTest per le altre strade).
        String page = home.render(Map.of());
        assertThat(TemplatePages.element(page, "<div class=\"nutrition-next\"")).contains("Prossimo dal piano").contains("Pranzo");
    }
}
