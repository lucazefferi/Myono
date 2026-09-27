package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MvcResult;

import app.hybrx.dto.BodyMeasureField;
import app.hybrx.dto.BodyWeightField;
import app.hybrx.dto.ProfileForm;

/**
 * Il profilo prende la virgola (taglio 9, D2, 27/09; DA-FARE §23, «il peso del corpo … del profilo»).
 *
 * <p><b>Prima.</b> Peso, altezza e circonferenze erano {@code type="number"}: sull'app di prova, a 360 con la
 * tastiera vera, «62,5» nel peso diventava 625 e tornava rifiutato con «Inserisci un peso tra 25 e 400 kg» -
 * il motivo sbagliato -, «168,5» nell'altezza 1685, «80,5» nell'addome 805; e dal codice «39,5» nel peso
 * diventava 395, valido, salvato nel profilo e come pesata di oggi. Il campo mostrava «62.00».
 *
 * <p><b>Ora</b> i cinque numeri sono campi di testo con la forma del server come {@code pattern}, e il server
 * guarda la forma prima del numero: «٦٢», «+62», «6.25e1», che il convertitore dei decimali leggeva, sono
 * rifiutati con la frase della forma, e quello che era scritto torna nel campo. Dal ridisegno (27/09) i
 * campi stanno nei fogli «Peso e altezza» e «Circonferenze», e ognuno si salva per conto suo.
 */
class TheProfileTakesACommaTest {

    private static ProfileForm saved(AccountPages.Profile page, java.util.List<String> fields) {
        ArgumentCaptor<ProfileForm> form = ArgumentCaptor.forClass(ProfileForm.class);
        verify(page.users).updateProfile(eq(AccountPages.ATHLETE), form.capture(), eq(fields));
        return form.getValue();
    }

    @Test
    @DisplayName("62,5 kg e 168,5 cm, 80,5 di addome: letti come si scrivono")
    void theCommaIsRead() {
        var page = new AccountPages.Profile();

        MvcResult body = page.post("/profile/corpo", "weightKg", "62,5", "heightCm", "168,5");
        MvcResult measures = page.post("/profile/circonferenze", "waistCm", "80,5", "neckCm", "33,5",
                "hipCm", "95");

        assertThat(body.getResponse().getRedirectedUrl()).isEqualTo("/profile");
        assertThat(measures.getResponse().getRedirectedUrl()).isEqualTo("/profile");
        ProfileForm form = saved(page, java.util.List.of("weightKg", "heightCm"));
        assertThat(form.getWeightKg()).isEqualByComparingTo("62.5");
        assertThat(form.getHeightCm()).isEqualByComparingTo("168.5");
        ProfileForm around = saved(page, java.util.List.of("waistCm", "neckCm", "hipCm"));
        assertThat(around.getWaistCm()).isEqualByComparingTo("80.5");
        assertThat(around.getNeckCm()).isEqualByComparingTo("33.5");
        assertThat(around.getHipCm()).isEqualByComparingTo("95");
    }

    @Test
    @DisplayName("39,5 è 39,5 e non 395")
    void notTenTimesAsMuch() {
        var page = new AccountPages.Profile();

        page.post("/profile/corpo", "weightKg", "39,5", "heightCm", "168");

        assertThat(saved(page, java.util.List.of("weightKg", "heightCm")).getWeightKg())
                .isEqualByComparingTo(new BigDecimal("39.5"));
    }

    @Test
    @DisplayName("«abc», «٦٢», «+62», «6.25e1»: rifiutati con la frase della forma, e il testo torna nel foglio")
    void aNumberWithoutItsShapeIsRefused() {
        for (String typed : new String[] {"abc", "٦٢", "+62", "6.25e1"}) {
            var page = new AccountPages.Profile();

            MvcResult result = page.post("/profile/corpo", "weightKg", typed, "heightCm", "168");

            verify(page.users, never()).updateProfile(any(), any(), any());
            assertThat(result.getResponse().getRedirectedUrl()).as(typed)
                    .isEqualTo("/profile?corpo=true#corpo");
            String rendered = page.page(result.getFlashMap());
            String sheet = TemplatePages.element(rendered, "id=\"corpo\"");
            assertThat(sheet).as(typed).containsPattern("<dialog[^>]*\\sopen[\\s=>]");
            assertThat(AccountPages.Profile.field(rendered, "weightKg")).as(typed)
                    .contains("value=\"" + typed + "\"");
            assertThat(TemplatePages.element(sheet, "data-arrive-here")).as(typed)
                    .contains("Scrivi un numero come 62,5.");
        }
    }

    @Test
    @DisplayName("i campi sono di testo, con la forma del server e il valore come si legge")
    void theFieldsCarryTheServersShape() {
        String page = new AccountPages.Profile().page(Map.of());

        String weight = AccountPages.Profile.field(page, "weightKg");
        assertThat(weight).contains("type=\"text\"").contains("inputmode=\"decimal\"")
                .contains("pattern=\"" + BodyWeightField.PATTERN + "\"")
                .as("62.00 si legge 62").contains("value=\"62\"");
        assertThat(AccountPages.Profile.field(page, "heightCm")).contains("inputmode=\"decimal\"")
                .contains("pattern=\"" + BodyMeasureField.HEIGHT + "\"").contains("value=\"168\"");
        for (String circumference : new String[] {"waistCm", "neckCm", "hipCm"}) {
            assertThat(AccountPages.Profile.field(page, circumference)).as(circumference)
                    .contains("type=\"text\"").contains("pattern=\"" + BodyMeasureField.CIRCUMFERENCE + "\"");
        }
        assertThat(AccountPages.Profile.field(page, "maxHr")).as("la frequenza, un intero di testo")
                .contains("type=\"text\"").contains("inputmode=\"numeric\"");
        assertThat(page).as("nessun campo numerico nel profilo").doesNotContain("type=\"number\"");
    }
}
