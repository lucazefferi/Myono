package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MvcResult;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.BodyMeasureField;
import app.hybrx.dto.BodyWeightField;
import app.hybrx.dto.GoalsForm;
import app.hybrx.dto.ProfileForm;
import app.hybrx.model.OnboardingStep;
import app.hybrx.model.SportType;

/**
 * La configurazione prende la virgola (taglio 10, D6, 27/09).
 *
 * <p><b>Prima</b> peso, altezza, circonferenze, km e peso target erano {@code type="number"}, e Chromium in
 * italiano perde la virgola scritta con la tastiera: «62,5» diventava 625 e tornava con «Inserisci un peso tra 25
 * e 400 kg», il motivo sbagliato; <b>«39,5» diventava 395, valido, salvato nel profilo e come pesata di oggi</b>;
 * «12,5» km erano 125, salvati. Ora sono campi di testo con {@code inputmode="decimal"}; il server guarda la forma
 * prima del numero, rifiuta con la frase della casa quello che non legge, e rimette nel campo il testo scritto.
 *
 * <p>Di questo difetto <b>la parte rossa è il markup</b>: il server leggeva già la virgola, e «39,5 → 395»
 * succede solo in Chromium (lo guarda il controllo col dito). E <b>nessun vincolo del browser su un campo che si
 * può nascondere</b> (critica della pagina, E1 ed E2): il peso target dentro l'area chiusa, le sedute, gli anni e
 * i km in una riga nascondibile. Un campo invalido e nascosto ferma «Avanti» senza una parola; lo rifiuta il
 * server, per le discipline spuntate soltanto (E3).
 */
class TheSetupTakesACommaTest {

    @Test
    @DisplayName("il corpo: peso e altezza di testo, con la forma del server e il valore con la virgola")
    void theBodyFieldsAreText() {
        String page = new OnboardingPages().page(OnboardingStep.BODY);

        assertThat(OnboardingPages.field(page, "weightKg")).contains("type=\"text\"").contains("inputmode=\"decimal\"")
                .contains("pattern=\"" + BodyWeightField.PATTERN + "\"").contains("value=\"62\"");
        assertThat(OnboardingPages.field(page, "heightCm")).contains("type=\"text\"")
                .contains("inputmode=\"decimal\"").contains("pattern=\"" + BodyMeasureField.HEIGHT + "\"")
                .contains("value=\"168\"");
    }

    @Test
    @DisplayName("il corpo: «62,5» e «168,5» si salvano così")
    void theBodySavesTheComma() {
        OnboardingPages pages = new OnboardingPages();
        pages.post("/welcome/body", "displayName", "Giulia Rossi", "birthDate", "1993-04-12",
                "weightKg", "62,5", "heightCm", "168,5", "sex", "female");

        ArgumentCaptor<ProfileForm> form = ArgumentCaptor.forClass(ProfileForm.class);
        verify(pages.users).updateProfile(eq(OnboardingPages.ATHLETE), form.capture(), any());
        assertThat(form.getValue().getWeightKg()).isEqualByComparingTo("62.5");
        assertThat(form.getValue().getHeightCm()).isEqualByComparingTo("168.5");
    }

    @Test
    @DisplayName("il corpo: «abc», «٦٢», «+62», «6.25e1» tornano con la frase della casa, niente scritto")
    void theBodyRefusesWhatItCannotRead() {
        for (String typed : List.of("abc", "٦٢", "+62", "6.25e1")) {
            OnboardingPages pages = new OnboardingPages();
            MvcResult result = pages.post("/welcome/body", "displayName", "Giulia Rossi", "birthDate", "1993-04-12",
                    "weightKg", typed, "heightCm", "168", "sex", "female");

            verify(pages.users, never()).updateProfile(any(), any(), any());
            String page = OnboardingPages.render(result);
            assertThat(page).as(typed).doesNotContain("Failed to convert").contains("Scrivi un numero come 62,5");
            assertThat(OnboardingPages.field(page, "weightKg")).as(typed).contains("value=\"" + typed + "\"");
        }
    }

    @Test
    @DisplayName("le misure: «80,5» nell'addome si salva, «ottanta» torna scritto")
    void theShapeTakesTheCommaToo() {
        OnboardingPages pages = new OnboardingPages();
        pages.post("/welcome/shape", "neckCm", "34", "waistCm", "80,5", "hipCm", "95");
        ArgumentCaptor<ProfileForm> form = ArgumentCaptor.forClass(ProfileForm.class);
        verify(pages.users).updateProfile(eq(OnboardingPages.ATHLETE), form.capture(), any());
        assertThat(form.getValue().getWaistCm()).isEqualByComparingTo("80.5");

        OnboardingPages again = new OnboardingPages();
        String page = OnboardingPages.render(again.post("/welcome/shape", "neckCm", "34", "waistCm", "ottanta"));
        verify(again.users, never()).updateProfile(any(), any(), any());
        assertThat(OnboardingPages.field(page, "waistCm")).contains("type=\"text\"").contains("value=\"ottanta\"");
    }

    @Test
    @DisplayName("lo sport: «12,5» km su Corsa spuntata si salvano 12,5, per disciplina")
    void theKilometresTakeTheComma() {
        OnboardingPages pages = new OnboardingPages();
        pages.post("/welcome/sports", "disciplines[0].sport", "RUNNING", "disciplines[0].selected", "true",
                "disciplines[0].weeklySessions", "3", "disciplines[0].weeklyKm", "12,5");

        ArgumentCaptor<GoalsForm> form = ArgumentCaptor.forClass(GoalsForm.class);
        verify(pages.users).updateGoals(eq(OnboardingPages.ATHLETE), form.capture(), any());
        AthleteDiscipline running = form.getValue().selectedDisciplines().get(0);
        assertThat(running.sport()).isEqualTo(SportType.RUNNING);
        assertThat(running.weeklyKm()).isEqualByComparingTo("12.5");
    }

    /** I campi della disciplina stanno in una riga che si può nascondere: di testo, senza vincoli del browser. */
    @Test
    @DisplayName("lo sport: sedute, anni e km di testo, senza pattern, min, max o step")
    void theDisciplineFieldsCarryNoBrowserConstraint() {
        String page = new OnboardingPages().page(OnboardingStep.SPORTS);
        String list = TemplatePages.element(page, "class=\"discipline-list\"");

        assertThat(list).doesNotContain("type=\"number\"")
                .doesNotContainPattern("<input[^>]*\\spattern=")
                .doesNotContainPattern("<input[^>]*\\s(min|max|step)=");
        assertThat(OnboardingPages.field(page, "disciplines0.weeklySessions")).contains("inputmode=\"numeric\"");
        assertThat(OnboardingPages.field(page, "disciplines0.weeklyKm")).contains("inputmode=\"decimal\"");
    }

    /** Ventidue sedute su una disciplina spuntata: prima diventavano null in silenzio ({@code within}). */
    @Test
    @DisplayName("lo sport: 22 sedute su Corsa spuntata tornano con la frase, non spariscono")
    void tooManySessionsAreRefusedNotDropped() {
        OnboardingPages pages = new OnboardingPages();
        MvcResult result = pages.post("/welcome/sports", "disciplines[0].sport", "RUNNING",
                "disciplines[0].selected", "true", "disciplines[0].weeklySessions", "22");

        verify(pages.users, never()).updateGoals(any(), any(), any());
        String page = OnboardingPages.render(result);
        assertThat(OnboardingPages.field(page, "disciplines0.weeklySessions")).contains("value=\"22\"");
        assertThat(page).contains("Scrivi quante sedute a settimana");
    }

    /**
     * La spunta scritta a mano come la legge il binder (verifica del server del taglio 10, F4): {@code on},
     * {@code 1} e {@code yes} spuntano la disciplina quanto {@code true}, e il controllo delle sedute guardava solo
     * {@code "true"} - la riga si salvava spuntata, con le ventidue sedute diventate null in silenzio.
     */
    @org.junit.jupiter.params.ParameterizedTest(name = "selected={0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"on", "1", "yes"})
    @DisplayName("lo sport: 22 sedute con una spunta scritta a mano tornano con la frase anche loro")
    void aTickWrittenByHandIsReadAsTheBinderReadsIt(String tick) {
        OnboardingPages pages = new OnboardingPages();
        MvcResult result = pages.post("/welcome/sports", "disciplines[0].sport", "RUNNING",
                "disciplines[0].selected", tick, "disciplines[0].weeklySessions", "22");

        verify(pages.users, never()).updateGoals(any(), any(), any());
        assertThat(OnboardingPages.render(result)).contains("Scrivi quante sedute a settimana");
    }

    /** Un km illeggibile su una disciplina non spuntata non rifiuta il passo: non si salva e non si vede (E3). */
    @Test
    @DisplayName("lo sport: «abc» nei km di una disciplina non spuntata non ferma niente")
    void anUntickedRowIsIgnored() {
        OnboardingPages pages = new OnboardingPages();
        MvcResult result = pages.post("/welcome/sports",
                "disciplines[0].sport", "RUNNING", "disciplines[0].selected", "true",
                "disciplines[0].weeklySessions", "3",
                "disciplines[2].sport", "WALKING", "disciplines[2].weeklyKm", "abc",
                "disciplines[2].weeklySessions", "3,5");

        verify(pages.users).updateGoals(eq(OnboardingPages.ATHLETE), any(), any());
        assertThat(result.getResponse().getRedirectedUrl()).startsWith("/welcome/");
    }

    @Test
    @DisplayName("gli obiettivi: il peso target di testo, senza vincoli (sta nell'area che si chiude)")
    void theTargetWeightIsText() {
        String page = new OnboardingPages().page(OnboardingStep.GOALS);
        String target = OnboardingPages.field(page, "targetWeightKg");
        assertThat(target).contains("type=\"text\"").contains("inputmode=\"decimal\"")
                .doesNotContainPattern("\\s(pattern|min|max|step|required)=");
    }

    @Test
    @DisplayName("gli obiettivi: «70,5» si salva; «70,5kg» torna scritto con l'area del peso aperta")
    void theTargetWeightTakesTheComma() {
        OnboardingPages pages = new OnboardingPages();
        pages.post("/welcome/goals", "targetWeightKg", "70,5");
        ArgumentCaptor<GoalsForm> form = ArgumentCaptor.forClass(GoalsForm.class);
        verify(pages.users).updateGoals(eq(OnboardingPages.ATHLETE), form.capture(), any());
        assertThat(form.getValue().getTargetWeightKg()).isEqualByComparingTo(new BigDecimal("70.5"));

        OnboardingPages again = new OnboardingPages();
        String page = OnboardingPages.render(again.post("/welcome/goals", "targetWeightKg", "70,5kg"));
        verify(again.users, never()).updateGoals(any(), any(), any());
        assertThat(OnboardingPages.field(page, "targetWeightKg")).contains("value=\"70,5kg\"");
        assertThat(OnboardingPages.field(page, "group-weight")).as("l'area del peso si riapre").contains("checked");
    }
}
