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
 * rifiutati con la frase della forma, e quello che era scritto torna nel campo.
 */
class TheProfileTakesACommaTest {

    private static final String[] GIULIA = {"displayName", "Giulia Rossi", "birthDate", "1993-04-12",
        "sex", "female", "lifestyle", "active", "preferredLanguage", "it"};

    private static String[] with(String... more) {
        String[] all = new String[GIULIA.length + more.length];
        System.arraycopy(GIULIA, 0, all, 0, GIULIA.length);
        System.arraycopy(more, 0, all, GIULIA.length, more.length);
        return all;
    }

    private static ProfileForm saved(AccountPages.Profile page) {
        ArgumentCaptor<ProfileForm> form = ArgumentCaptor.forClass(ProfileForm.class);
        verify(page.users).updateProfile(eq(AccountPages.ATHLETE), form.capture());
        return form.getValue();
    }

    @Test
    @DisplayName("62,5 kg, 168,5 cm, 80,5 di addome: letti come si scrivono")
    void theCommaIsRead() {
        var page = new AccountPages.Profile();

        MvcResult result = page.post("/profile", with("weightKg", "62,5", "heightCm", "168,5",
                "waistCm", "80,5", "neckCm", "33,5", "hipCm", "95"));

        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/profile");
        ProfileForm form = saved(page);
        assertThat(form.getWeightKg()).isEqualByComparingTo("62.5");
        assertThat(form.getHeightCm()).isEqualByComparingTo("168.5");
        assertThat(form.getWaistCm()).isEqualByComparingTo("80.5");
        assertThat(form.getNeckCm()).isEqualByComparingTo("33.5");
        assertThat(form.getHipCm()).isEqualByComparingTo("95");
    }

    @Test
    @DisplayName("39,5 è 39,5 e non 395")
    void notTenTimesAsMuch() {
        var page = new AccountPages.Profile();

        page.post("/profile", with("weightKg", "39,5", "heightCm", "168"));

        assertThat(saved(page).getWeightKg()).isEqualByComparingTo(new BigDecimal("39.5"));
    }

    @Test
    @DisplayName("«abc», «٦٢», «+62», «6.25e1»: rifiutati con la frase della forma, e il testo torna nel campo")
    void aNumberWithoutItsShapeIsRefused() {
        for (String typed : new String[] {"abc", "٦٢", "+62", "6.25e1"}) {
            var page = new AccountPages.Profile();

            MvcResult result = page.post("/profile", with("weightKg", typed, "heightCm", "168"));

            verify(page.users, never()).updateProfile(any(), any());
            assertThat(result.getResponse().getRedirectedUrl()).as(typed)
                    .isEqualTo("/profile#biometrics-required");
            String field = AccountPages.Profile.field(page.page(result.getFlashMap()), "weightKg");
            assertThat(field).as(typed).contains("value=\"" + typed + "\"");
            String rendered = page.page(result.getFlashMap());
            assertThat(TemplatePages.element(rendered, "data-arrive-here")).as(typed)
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
    }
}
