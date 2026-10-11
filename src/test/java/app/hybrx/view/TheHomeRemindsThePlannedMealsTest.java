package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.WrittenDiet;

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
}
