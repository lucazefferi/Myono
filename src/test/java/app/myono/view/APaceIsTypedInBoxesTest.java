package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.DisciplineChoice;
import app.myono.dto.GoalsForm;
import app.myono.model.OnboardingStep;
import app.myono.model.SportType;

/**
 * <b>Un tempo si scrive in caselle, non con i due punti</b> (26/11, la foto del telefono di un tester: nella registrazione il
 * passo sul km non si poteva scrivere, perché il campo era uno solo, «5:30», con la tastiera numerica, e la tastiera numerica
 * dell'iPhone non ha i due punti). Luca: come il passo di «Nuovo piano», minuti e secondi in due caselle. Vale anche per il passo
 * sui 100 m del nuoto e i tempi di Hyrox, che avevano lo stesso difetto.
 */
class APaceIsTypedInBoxesTest {

    @Test
    @DisplayName("la registrazione: il passo in due caselle numeriche, Hyrox in tre, e nessun campo che chieda i due punti")
    void theSetupHasBoxes() {
        String page = new OnboardingPages().page(OnboardingStep.SPORTS);
        String list = page;

        assertThat(list).contains("name=\"disciplines[0].parts[oneKmM]\"").contains("name=\"disciplines[0].parts[oneKmS]\"")
                .contains("name=\"disciplines[0].parts[fiveKmM]\"").contains("name=\"disciplines[0].parts[fiveKmS]\"")
                .doesNotContain("name=\"disciplines[0].paceOneKm\"")
                .doesNotContain("placeholder=\"5:30\"").doesNotContain("placeholder=\"1:25:00\"")
                .doesNotContain("placeholder=\"1:45\"");
        assertThat(OnboardingPages.field(page, "disciplines0.oneKmM")).contains("inputmode=\"numeric\"")
                .contains("placeholder=\"5\"");
        assertThat(OnboardingPages.field(page, "disciplines0.oneKmS")).contains("placeholder=\"30\"");
        assertThat(list).containsPattern("parts\\[fullH\\]").containsPattern("parts\\[halfS\\]")
                .containsPattern("parts\\[hundredM\\]");
    }

    @Test
    @DisplayName("le caselle mandate dal telefono diventano il passo e i tempi salvati")
    void theBoxesArrive() {
        OnboardingPages pages = new OnboardingPages();
        pages.post("/welcome/sports", "disciplines[0].sport", "RUNNING", "disciplines[0].selected", "true",
                "disciplines[0].parts[oneKmM]", "4", "disciplines[0].parts[oneKmS]", "45",
                "disciplines[0].parts[fiveKmM]", "5", "disciplines[0].parts[fiveKmS]", "5");

        ArgumentCaptor<GoalsForm> form = ArgumentCaptor.forClass(GoalsForm.class);
        verify(pages.users).updateGoals(eq(OnboardingPages.ATHLETE), form.capture(), any());
        AthleteDiscipline running = form.getValue().selectedDisciplines().get(0);
        assertThat(running.level().paceOneKm()).isEqualTo(285);
        assertThat(running.level().paceFiveKm()).as("«5» nei secondi è 5:05").isEqualTo(305);
    }

    @Test
    @DisplayName("corsa senza nessun passo: non si salva, e la riga dice di scriverne uno; con i soli 5 km va; il nuoto non lo chiede")
    void aRunPaceIsRequired() {
        OnboardingPages pages = new OnboardingPages();
        org.springframework.test.web.servlet.MvcResult result = pages.post("/welcome/sports", "disciplines[0].sport", "RUNNING",
                "disciplines[0].selected", "true", "disciplines[0].yearsTraining", "3");

        verify(pages.users, org.mockito.Mockito.never()).updateGoals(any(), any(), any());
        assertThat(OnboardingPages.render(result)).contains("Scrivi il passo sul chilometro secco o quello sui 5 km");

        OnboardingPages five = new OnboardingPages();
        five.post("/welcome/sports", "disciplines[0].sport", "RUNNING", "disciplines[0].selected", "true",
                "disciplines[0].parts[fiveKmM]", "5", "disciplines[0].parts[fiveKmS]", "10");
        ArgumentCaptor<GoalsForm> form = ArgumentCaptor.forClass(GoalsForm.class);
        verify(five.users).updateGoals(eq(OnboardingPages.ATHLETE), form.capture(), any());
        AthleteDiscipline.Level level = form.getValue().selectedDisciplines().get(0).level();
        assertThat(level.paceOneKm()).isNull();
        assertThat(level.flatKilometre()).as("il km secco ricavato dai 5 km, per piani, schede e test").isBetween(275, 285);

        OnboardingPages swim = new OnboardingPages();
        swim.post("/welcome/sports", "disciplines[5].sport", "SWIMMING", "disciplines[5].selected", "true");
        verify(swim.users).updateGoals(eq(OnboardingPages.ATHLETE), any(), any());
    }

    @Test
    @DisplayName("Hyrox e nuoto: le ore vuote si tolgono, una casella che non è un numero non è un tempo")
    void raceTimesAndSwim() {
        DisciplineChoice hyrox = new DisciplineChoice(SportType.HYROX);
        hyrox.setSelected(true);
        hyrox.getParts().put("fullH", "1");
        hyrox.getParts().put("fullM", "25");
        hyrox.getParts().put("fullS", "0");
        hyrox.getParts().put("halfM", "45");
        AthleteDiscipline.Level level = hyrox.toDiscipline().level();
        assertThat(level.hyroxFull()).isEqualTo(5100);
        assertThat(level.hyroxHalf()).isEqualTo(2700);

        DisciplineChoice swim = new DisciplineChoice(SportType.SWIMMING);
        swim.setSelected(true);
        swim.getParts().put("hundredM", "1");
        swim.getParts().put("hundredS", "45");
        assertThat(swim.toDiscipline().level().paceHundredM()).isEqualTo(105);

        DisciplineChoice wrong = new DisciplineChoice(SportType.RUNNING);
        wrong.setSelected(true);
        wrong.getParts().put("oneKmM", "4:45");
        assertThat(wrong.toDiscipline().level().paceOneKm()).isNull();
    }

    @Test
    @DisplayName("un tempo salvato riempie le sue caselle, e il tempo scritto intero vale ancora")
    void aSavedTimeFillsItsBoxes() {
        DisciplineChoice running = new DisciplineChoice(SportType.RUNNING);
        running.setPaceOneKm("4:45");
        assertThat(running.part("oneKm", 0)).isEqualTo("4");
        assertThat(running.part("oneKm", 1)).isEqualTo("45");
        assertThat(running.part("fiveKm", 0)).isNull();

        DisciplineChoice hyrox = new DisciplineChoice(SportType.HYROX);
        hyrox.setHyroxHalf("42:00");
        assertThat(hyrox.part("half", 0)).isNull();
        assertThat(hyrox.part("half", 1)).isEqualTo("42");
        assertThat(hyrox.part("half", 2)).isEqualTo("00");

        running.setSelected(true);
        assertThat(running.toDiscipline().level().paceOneKm()).isEqualTo(285);
    }
}
