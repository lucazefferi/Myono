package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * I rifiuti del profilo, e la conferma del reset, si vedono all'arrivo (taglio 9, D3, 27/09).
 *
 * <p><b>Prima</b>, misurato sull'app di prova: il peso rifiutato con la frase 1.093 punti sopra lo schermo; la
 * password attuale sbagliata con la frase a 2.540 punti dall'alto; dal codice, «Ricomincia da zero» con la
 * password sbagliata tornava con la frase <b>dentro a una piega chiusa</b> in fondo a una pagina ferma in cima
 * - il rifiuto di un'azione irreversibile non si vedeva affatto -, e riuscito portava in fondo alla pagina
 * mentre «I tuoi dati sono stati azzerati» stava in cima. E le pagine rese da un POST: ricaricando si leggeva
 * «Non trovato». Ora ogni rifiuto rimanda con il flash e l'ancora della sua carta, la frase porta
 * {@code data-arrive-here}, la piega del reset arriva aperta, e il reset riuscito torna in cima. Le password
 * non viaggiano nel flash (critica al piano, E9).
 */
class TheProfileRefusalsAreInViewTest {

    @Test
    @DisplayName("la password attuale sbagliata: redirect alla carta, la frase in vista, nessuna password nel flash")
    void aWrongPasswordLandsOnItsCard() {
        var page = new AccountPages.Profile();
        when(page.users.changePassword(eq(AccountPages.ATHLETE), anyString(), anyString())).thenReturn(false);

        MvcResult result = page.post("/profile/password", "currentPassword", "sbagliata-123",
                "newPassword", "Un-cavallo-verde-2026", "confirmPassword", "Un-cavallo-verde-2026");

        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/profile#password");
        assertThat((Map<String, Object>) result.getFlashMap()).containsOnlyKeys("passwordErrorKey");
        assertThat(result.getFlashMap().toString()).doesNotContain("sbagliata-123", "Un-cavallo-verde-2026");
        String rendered = page.page(result.getFlashMap());
        assertThat(TemplatePages.element(rendered, "data-arrive-here"))
                .contains("La password attuale non è corretta.");
        assertThat(AccountPages.Profile.field(rendered, "currentPassword"))
                .as("il campo torna vuoto").doesNotContain("value=\"sbagliata-123\"");
    }

    @Test
    @DisplayName("«Ricomincia da zero» rifiutato: la piega arriva aperta, con la frase in vista")
    void aRefusedResetOpensItsFold() {
        var page = new AccountPages.Profile();
        when(page.gdpr.resetRecordedData(eq(AccountPages.ATHLETE), anyString())).thenReturn(false);

        MvcResult result = page.post("/profile/reset", "password", "sbagliata");

        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/profile#reset");
        assertThat((Map<String, Object>) result.getFlashMap()).containsOnlyKeys("resetErrorKey");
        String rendered = page.page(result.getFlashMap());
        assertThat(TemplatePages.element(rendered, "class=\"danger-zone\"")).containsPattern("<details[^>]*\\sopen");
        assertThat(TemplatePages.element(rendered, "data-arrive-here"))
                .contains("La password non è corretta, non è stato cancellato niente.");
    }

    @Test
    @DisplayName("«Ricomincia da zero» riuscito: in cima, senza ancora, con la conferma in vista")
    void aResetLandsOnTop() {
        var page = new AccountPages.Profile();
        when(page.gdpr.resetRecordedData(eq(AccountPages.ATHLETE), anyString())).thenReturn(true);

        MvcResult result = page.post("/profile/reset", "password", "giusta");

        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/profile");
        String rendered = page.page(result.getFlashMap());
        assertThat(TemplatePages.element(rendered, "data-arrive-here"))
                .contains("I tuoi dati sono stati azzerati");
        assertThat(TemplatePages.element(rendered, "class=\"danger-zone\""))
                .doesNotContainPattern("<details[^>]*\\sopen");
    }

    @Test
    @DisplayName("un profilo rifiutato rimanda alla sua sezione, e ricaricando non si legge «Non trovato»")
    void aRefusedProfileRedirects() {
        var page = new AccountPages.Profile();

        MvcResult result = page.post("/profile", "displayName", "Giulia Rossi", "weightKg", "620",
                "heightCm", "168");

        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/profile#biometrics-required");
        String rendered = page.page(result.getFlashMap());
        assertThat(TemplatePages.element(rendered, "data-arrive-here")).contains("Inserisci un peso tra 25 e 400 kg.");
        assertThat(AccountPages.Profile.field(rendered, "weightKg")).contains("value=\"620\"");
        assertThat((Map<String, Object>) result.getFlashMap()).doesNotContainKey("passwordErrorKey");
    }

}
