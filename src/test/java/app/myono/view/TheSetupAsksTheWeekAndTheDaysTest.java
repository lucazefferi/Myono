package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import app.myono.dto.DayAvailability;
import app.myono.dto.TrainingPlanView;
import app.myono.model.OnboardingStep;

/**
 * I due passi nuovi dell'ingresso (31/10, «Fai tutte le selezioni che hai proposto in tabella»): «Quando puoi
 * allenarti», che scrive la settimana tipo degli orari, e «La tua scheda palestra» divisa per giorni, con le foto di
 * ogni giorno lette dalla strada di «Nuova scheda».
 */
class TheSetupAsksTheWeekAndTheDaysTest {

    @Test
    @DisplayName("la settimana: sette righe, una per giorno, con le ore")
    void theWeekHasSevenRows() {
        String page = LayoutPages.main(new OnboardingPages().page(OnboardingStep.HOURS));
        assertThat(page.split("class=\"onboarding-hours-row\"", -1).length - 1).isEqualTo(7);
        assertThat(page).contains("name=\"giorno\" value=\"MONDAY\"").contains("name=\"minuti_SUNDAY\"")
                .contains("Lunedì").contains("Domenica");
    }

    @Test
    @DisplayName("la settimana: i giorni spuntati con le loro ore, gli altri di riposo, e il passo dopo")
    void theTickedDaysAreWritten() {
        OnboardingPages pages = new OnboardingPages();
        MvcResult result = pages.post("/welcome/hours", "giorno", "TUESDAY", "giorno", "THURSDAY",
                "minuti_TUESDAY", "180", "minuti_THURSDAY", "60", "minuti_MONDAY", "120");

        assertThat(result.getModelAndView().getViewName()).isEqualTo("redirect:/welcome/goals");
        ArgumentCaptor<DayAvailability> days = ArgumentCaptor.forClass(DayAvailability.class);
        verify(pages.weeks, times(7)).saveDay(eq(OnboardingPages.ATHLETE), any(), any(), days.capture());
        Map<DayOfWeek, DayAvailability> written = days.getAllValues().stream()
                .collect(Collectors.toMap(DayAvailability::day, day -> day));
        assertThat(written.get(DayOfWeek.TUESDAY).minutes()).isEqualTo(180);
        assertThat(written.get(DayOfWeek.THURSDAY).minutes()).isEqualTo(60);
        assertThat(written.get(DayOfWeek.MONDAY).trains())
                .as("le ore di un giorno non spuntato non contano: è di riposo").isFalse();
        assertThat(written.get(DayOfWeek.SUNDAY).trains()).isFalse();
    }

    @Test
    @DisplayName("la settimana: nessun giorno, o ore fuori scala, torna con la frase e non scrive")
    void aWrongWeekIsRefused() {
        OnboardingPages none = new OnboardingPages();
        String page = OnboardingPages.render(none.post("/welcome/hours", "minuti_MONDAY", "60"));
        assertThat(page).contains("Spunta almeno un giorno");
        verify(none.weeks, never()).saveDay(any(), any(), any(), any());

        OnboardingPages wrong = new OnboardingPages();
        String refused = OnboardingPages.render(wrong.post("/welcome/hours", "giorno", "MONDAY", "minuti_MONDAY", "999"));
        assertThat(refused).contains("Scegli quanto tempo hai");
        verify(wrong.weeks, never()).saveDay(any(), any(), any(), any());
    }

    @Test
    @DisplayName("la scheda per giorni: i giorni già letti si aprono nell'editor, quelli che mancano hanno le foto")
    void theScheduleIsAskedDayByDay() {
        OnboardingPages pages = new OnboardingPages();
        UUID push = UUID.randomUUID();
        when(pages.plans.library(OnboardingPages.ATHLETE)).thenReturn(List.of(
                new TrainingPlanView(push, "Push", null, List.of(), 0)));

        String page = LayoutPages.main(OnboardingPages.render(pages.perform(MockMvcRequestBuilders
                .get("/welcome/plan").param("giorni", "3").locale(java.util.Locale.ITALIAN))));

        assertThat(page).contains("href=\"/plans/" + push + "\"").contains("Giorno 1 · nessun esercizio");
        assertThat(page.split("class=\"magic-fill-form onboarding-gym-day\"", -1).length - 1)
                .as("i giorni 2 e 3").isEqualTo(2);
        assertThat(page).contains("action=\"/plans/import?ritorno=welcome&amp;giorni=3\"")
                .contains("Giorno 2").contains("Giorno 3").doesNotContain("Giorno 4");
    }

    @Test
    @DisplayName("la scheda per giorni: un numero fuori dai sei non si chiede")
    void tooManyDaysAreNotAsked() {
        OnboardingPages pages = new OnboardingPages();
        String page = LayoutPages.main(OnboardingPages.render(pages.perform(MockMvcRequestBuilders
                .get("/welcome/plan").param("giorni", "40").locale(java.util.Locale.ITALIAN))));
        assertThat(page.split("class=\"magic-fill-form onboarding-gym-day\"", -1).length - 1).isBetween(1, 6);
    }

    /**
     * La sezione dell'allenamento, l'ultima (31/10, Luca: «Alla fine metti sezione per creare un piano di allenamento,
     * upload foto o creazione schede palestra mettila in questa sezione»): il piano per tutti, i piani aperti in elenco, e
     * le schede della palestra solo a chi la fa.
     */
    @Test
    @DisplayName("la sezione del piano: il piano per tutti, le schede della palestra solo a chi la fa")
    void thePlanSectionIsForEverybody() {
        OnboardingPages runner = new OnboardingPages();
        runner.inTheGym = false;
        UUID plan = UUID.randomUUID();
        when(runner.book.openPlans(any(), any())).thenReturn(List.of(new app.myono.dto.PlanCard(plan, "Mezza di Roma",
                List.of(), null, null, null, null, true, false, false, false, 1, 12, List.of())));
        String page = LayoutPages.main(runner.page(OnboardingStep.PLAN));
        assertThat(page).contains("Crea un piano di allenamento").contains("href=\"/piani/nuovo\"")
                .contains("href=\"/piani/" + plan + "\"").contains("Mezza di Roma")
                .doesNotContain("Le schede della palestra").doesNotContain("onboarding-gym-day");

        String gym = LayoutPages.main(new OnboardingPages().page(OnboardingStep.PLAN));
        assertThat(gym).contains("Crea un piano di allenamento").contains("Le schede della palestra")
                .contains("onboarding-gym-day");
    }
}
