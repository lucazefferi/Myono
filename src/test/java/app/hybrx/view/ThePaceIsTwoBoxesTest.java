package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MvcResult;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.GoalsForm;
import app.hybrx.model.OnboardingStep;

/**
 * Il passo della corsa si scrive in due caselle, minuti e secondi (Luca, 03/10: <i>«il campo passo sui 5 km e km
 * secchi deve essere sempre con le caselle minuti e secondi con i placeholder»</i>).
 *
 * <p><b>Prima</b> era un campo solo, «5:30», con la tastiera numerica del telefono, che non ha i due punti: si
 * scriveva «04.00», o «04,», e «04,» non si leggeva - il server lo prendeva per «non l'ha detto», senza una parola.
 * Ora sono le caselle di ogni durata della casa ({@code fragments/time-box}: «min» e «sec» dentro, in grigio), il
 * server le legge in coppia, e un passo che non si legge torna con le due caselle come erano scritte e la frase
 * sotto. Il dato salvato è quello di prima, i secondi.
 */
class ThePaceIsTwoBoxesTest {

    @Test
    @DisplayName("due caselle per passo, con «min» e «sec» dentro, la tastiera numerica e nessun vincolo del browser")
    void twoBoxesWithTheirUnitsInside() {
        String page = new OnboardingPages().page(OnboardingStep.SPORTS);

        for (String pace : new String[] {"paceOneKm", "paceFiveKm"}) {
            String minutes = OnboardingPages.field(page, "disciplines0." + pace + "Min");
            assertThat(minutes).contains("class=\"time-box\"").contains("type=\"text\"")
                    .contains("inputmode=\"numeric\"").contains("placeholder=\"min\"")
                    .contains("name=\"disciplines[0]." + pace + "Min\"")
                    .doesNotContainPattern("\\s(pattern|min|max|step)=");
            String box = page.substring(page.indexOf(minutes) + minutes.length());
            String seconds = box.substring(box.indexOf("<input"), box.indexOf('>', box.indexOf("<input")) + 1);
            assertThat(seconds).contains("placeholder=\"sec\"").contains("inputmode=\"numeric\"")
                    .contains("name=\"disciplines[0]." + pace + "Sec\"");
        }
        assertThat(page).doesNotContain("name=\"disciplines[0].paceOneKm\"").doesNotContain("placeholder=\"5:30\"");
    }

    @Test
    @DisplayName("4 e 05 si salvano 245 secondi; i secondi vuoti sono zero")
    void minutesAndSecondsAreSaved() {
        OnboardingPages pages = new OnboardingPages();
        pages.post("/welcome/sports", "disciplines[0].sport", "RUNNING", "disciplines[0].selected", "true",
                "disciplines[0].weeklySessions", "3",
                "disciplines[0].paceOneKmMin", "4", "disciplines[0].paceOneKmSec", "05",
                "disciplines[0].paceFiveKmMin", "5", "disciplines[0].paceFiveKmSec", "");

        ArgumentCaptor<GoalsForm> form = ArgumentCaptor.forClass(GoalsForm.class);
        verify(pages.users).updateGoals(eq(OnboardingPages.ATHLETE), form.capture(), any());
        AthleteDiscipline running = form.getValue().selectedDisciplines().get(0);
        assertThat(running.level().paceOneKm()).isEqualTo(245);
        assertThat(running.level().paceFiveKm()).isEqualTo(300);
    }

    @Test
    @DisplayName("«4,» e «75» tornano come erano scritti, con la frase sotto il passo, e niente si salva")
    void anUnreadablePaceComesBackAsTyped() {
        OnboardingPages pages = new OnboardingPages();
        MvcResult result = pages.post("/welcome/sports", "disciplines[0].sport", "RUNNING",
                "disciplines[0].selected", "true", "disciplines[0].weeklySessions", "3",
                "disciplines[0].paceOneKmMin", "4,", "disciplines[0].paceOneKmSec", "75");

        verify(pages.users, never()).updateGoals(any(), any(), any());
        String page = OnboardingPages.render(result);
        assertThat(OnboardingPages.field(page, "disciplines0.paceOneKmMin")).contains("value=\"4,\"");
        assertThat(page).contains("value=\"75\"")
                .contains("Corsa — Scrivi il passo in minuti e secondi, fra 2:00 e 15:00 al km");
    }

    @Test
    @DisplayName("il passo salvato torna nelle due caselle")
    void theSavedPaceComesBackInTheBoxes() {
        OnboardingPages pages = new OnboardingPages();
        org.mockito.Mockito.when(pages.users.getGoalsForm(OnboardingPages.ATHLETE)).thenAnswer(ask ->
                GoalsForm.of(java.util.List.of(), null, java.util.List.of(new AthleteDiscipline(
                        app.hybrx.model.SportType.RUNNING, null, 3, null,
                        new AthleteDiscipline.Level(null, 245, null, null, null)))));

        String page = pages.page(OnboardingStep.SPORTS);

        assertThat(OnboardingPages.field(page, "disciplines0.paceOneKmMin")).contains("value=\"4\"");
        assertThat(page).containsPattern("name=\"disciplines\\[0]\\.paceOneKmSec\"[^>]*value=\"05\"");
    }
}
