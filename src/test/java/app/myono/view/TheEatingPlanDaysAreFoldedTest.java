package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Le giornate della scheda alimentare arrivano chiuse, e si aprono toccandole (25/10). Luca, con quattro catture di una
 * settimana scritta dalla nutrizionista: <i>«I piani alimentari devono essere caricati di default con le giornate
 * compresse, espandendole si vede il contenuto. Più mobile friendly»</i>. Sette giorni aperti erano sette schermate di
 * pasti prima di arrivare in fondo alla pagina.
 *
 * <p>Una giornata si apre da sola solo dove l'atleta ha appena lavorato: il pasto che ha modificato, o quello respinto
 * con la frase. Una scheda di un giorno solo non ha niente da piegare.
 */
class TheEatingPlanDaysAreFoldedTest {

    private static String day(String page, String label) {
        int at = page.indexOf(">" + label + "<");
        assertThat(at).as("la giornata %s c'è", label).isGreaterThan(-1);
        return page.substring(page.lastIndexOf("<details class=\"diet-plan-day\"", at), at);
    }

    @Test
    @DisplayName("le giornate nascono chiuse, con il nome del giorno e quanti pasti ha")
    void theDaysAreClosed() {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.store.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());

        String page = BodyPages.render("diet/plan", diet.plan(Map.of()).model());

        assertThat(day(page, "Lunedì")).as("chiusa").doesNotContain(" open");
        assertThat(day(page, "Sabato")).doesNotContain(" open");
        assertThat(page).containsPattern(">Lunedì</h3>\\s*<span class=\"diet-plan-day-count\">2 pasti</span>")
                .containsPattern(">Sabato</h3>\\s*<span class=\"diet-plan-day-count\">1 pasto</span>")
                .as("i pasti sono dentro la piega, non accanto").contains("id=\"pasto-MONDAY-0\"");
    }

    @Test
    @DisplayName("si apre la giornata del pasto appena modificato, o respinto, e nessun'altra")
    void theDayJustTouchedIsOpen() throws Exception {
        for (String refused : new String[] {null, "diet.edit.error"}) {
            BodyPages.Diet diet = new BodyPages.Diet();
            when(diet.store.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());
            when(diet.store.updateMeal(eq(BodyPages.ATHLETE), anyString(), anyString(), anyInt(), anyString(),
                    anyString(), any(), any())).thenReturn(refused);

            var answer = BodyPages.perform(diet.mvc, MockMvcRequestBuilders.post("/diet/meal")
                    .param("writtenAt", BodyPages.Diet.WRITTEN.toString())
                    .param("day", "MONDAY").param("mealIndex", "1").param("name", "Pranzo")
                    .param("food", "Riso", "Tonno").param("amount", "100 g", "120 g"));
            String page = BodyPages.render("diet/plan", diet.plan(answer.flash()).model());

            assertThat(day(page, "Lunedì")).as("respinto: %s", refused).contains(" open");
            assertThat(day(page, "Sabato")).doesNotContain(" open");
        }
    }

    @Test
    @DisplayName("una scheda di un giorno solo non si piega")
    void aOneDayPlanIsNotFolded() {
        BodyPages.Diet diet = new BodyPages.Diet();
        var oneDay = new app.myono.dto.WrittenDiet(BodyPages.Diet.WRITTEN, 2100, (short) 120, (short) 260, (short) 60,
                List.of(new app.myono.dto.WrittenDiet.Meal(null, "Colazione", "07:30",
                        List.of(new app.myono.dto.WrittenDiet.Dish("Yogurt", "200 g")), 300, null)),
                null, app.myono.model.DietPlanSource.SCANNED);
        when(diet.store.current(BodyPages.ATHLETE)).thenReturn(oneDay);

        String page = BodyPages.render("diet/plan", diet.plan(Map.of()).model());

        assertThat(page).contains("Yogurt").doesNotContain("<details class=\"diet-plan-day\"");
    }

    /**
     * «Piano alimentare» del menu (25/10, Luca: «Raggiungi voce qua») porta a {@code #scheda-alimentare}: la scheda, se
     * c'è; se non c'è, la carta da cui si carica. Puntava alla sezione, e si arrivava sopra all'avviso e a «Oggi mangi»,
     * con la scheda sotto lo schermo.
     */
    @Test
    @DisplayName("il menu arriva sulla scheda, o dove si carica quando non c'è")
    void theMenuLandsOnThePlan() {
        BodyPages.Diet withPlan = new BodyPages.Diet();
        when(withPlan.store.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());
        assertThat(BodyPages.render("diet/plan", withPlan.plan(Map.of()).model()))
                .containsPattern("<section class=\"card diet-plan\" id=\"scheda-alimentare\"");

        BodyPages.Diet none = new BodyPages.Diet();
        String empty = BodyPages.render("diet/plan", none.plan(Map.of()).model());
        assertThat(empty).containsPattern("<section class=\"card diet-professional\" id=\"scheda-alimentare\"");
        assertThat(empty.split("id=\"scheda-alimentare\"", -1)).as("una volta sola").hasSize(2);
    }

    /**
     * «Modifica» di un pasto è la penna (25/10, Luca, con la cattura: <i>«Togli scritta modifica e metti icona penna»</i>):
     * la tessera da 27 con il segno da 17 di ogni penna, in alto a destra del pasto, sulla riga del nome. La parola resta
     * nel sommario a corpo zero, per chi legge con lo schermo; la freccina della piega non c'è più.
     */
    @Test
    @DisplayName("«Modifica» è una penna da 27 in alto a destra del pasto, senza parola a vista")
    void theEditIsAPen() throws java.io.IOException {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.store.current(BodyPages.ATHLETE)).thenReturn(BodyPages.Diet.plan());
        String page = BodyPages.render("diet/plan", diet.plan(Map.of()).model());
        String fold = TemplatePages.element(page, "<details class=\"diet-edit\"");
        String summary = fold.substring(fold.indexOf("<summary"), fold.indexOf("</summary>"));
        assertThat(summary).contains("class=\"diet-edit-pen\"").contains("Modifica").doesNotContain("session-detail-mark");

        Cascade sheet = Cascade.app();
        List<Cascade.El> pen = Cascade.chain("html", "body", "main.app-shell", "section.card.diet-plan",
                "details.diet-plan-day", "div.diet-meal", "details.diet-edit", "summary.diet-edit-pen");
        assertThat(Cascade.px(sheet.winner(pen, "width", Cascade.Context.PHONE, "::before"))).as("la tessera").isEqualTo(27);
        assertThat(Cascade.px(sheet.winner(pen, "width", Cascade.Context.PHONE, "::after"))).as("il segno").isEqualTo(17);
        assertThat(sheet.winner(pen, "font-size", Cascade.Context.PHONE).value()).as("la parola a corpo zero").isEqualTo("0");
        assertThat(sheet.winner(pen, "position", Cascade.Context.PHONE).value()).as("sulla riga del nome").isEqualTo("absolute");
    }
}
