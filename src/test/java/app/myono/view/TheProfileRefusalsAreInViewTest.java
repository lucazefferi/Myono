package app.myono.view;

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
 * «Non trovato». Ora ogni rifiuto rimanda con il flash, la frase porta {@code data-arrive-here}, e il reset
 * riuscito torna in cima. Le password non viaggiano nel flash (critica al piano, E9). Nel commit dei difetti
 * il rifiuto tornava alla sua carta e la piega del reset si apriva; dal ridisegno (27/09) torna al foglio che
 * l'ha mandato, aperto dal server.
 */
class TheProfileRefusalsAreInViewTest {

    @Test
    @DisplayName("la password attuale sbagliata: redirect alla carta, la frase in vista, nessuna password nel flash")
    void aWrongPasswordLandsOnItsCard() {
        var page = new AccountPages.Profile();
        when(page.users.changePassword(eq(AccountPages.ATHLETE), anyString(), anyString())).thenReturn(false);

        MvcResult result = page.post("/profile/password", "currentPassword", "sbagliata-123",
                "newPassword", "Un-cavallo-verde-2026", "confirmPassword", "Un-cavallo-verde-2026");

        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/profile?password=true#password");
        assertThat((Map<String, Object>) result.getFlashMap()).containsOnlyKeys("passwordErrorKey");
        assertThat(result.getFlashMap().toString()).doesNotContain("sbagliata-123", "Un-cavallo-verde-2026");
        String rendered = page.page(result.getFlashMap());
        assertThat(TemplatePages.element(TemplatePages.element(rendered, "id=\"password\""), "data-arrive-here"))
                .contains("La password attuale non è corretta.");
        assertThat(AccountPages.Profile.field(rendered, "currentPassword"))
                .as("il campo torna vuoto").doesNotContain("value=\"sbagliata-123\"");
    }

    @Test
    @DisplayName("«Ricomincia da zero» rifiutato: il suo foglio arriva aperto, con la frase in vista")
    void aRefusedResetOpensItsFold() {
        var page = new AccountPages.Profile();
        when(page.gdpr.resetRecordedData(eq(AccountPages.ATHLETE), anyString())).thenReturn(false);

        MvcResult result = page.post("/profile/reset", "password", "sbagliata");

        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/profile?ricomincia=true#ricomincia");
        assertThat((Map<String, Object>) result.getFlashMap()).containsOnlyKeys("resetErrorKey");
        String rendered = page.page(result.getFlashMap());
        assertThat(TemplatePages.element(rendered, "id=\"ricomincia\"")).containsPattern("<dialog[^>]*\\sopen[\\s=>]");
        assertThat(TemplatePages.element(TemplatePages.element(rendered, "id=\"ricomincia\""), "data-arrive-here"))
                .contains("La password non è corretta, non è stato cancellato niente.");
    }

    /**
     * Il rifiuto di un'azione che non si annulla sta sotto al campo della password, nei due fogli (verifiche del
     * taglio 9, 27/09): in cima, a 360x780 la frase portata in vista lasciava il campo a y=769, dietro la fila del
     * bottone. Sotto al campo, portare in vista la frase è portare in vista il campo da riscrivere.
     */
    @Test
    @DisplayName("il rifiuto del reset e della cancellazione sta sotto al campo della password")
    void theRefusalSitsUnderThePassword() {
        var page = new AccountPages.Profile();
        when(page.gdpr.resetRecordedData(eq(AccountPages.ATHLETE), anyString())).thenReturn(false);
        String reset = TemplatePages.element(page.page(page.post("/profile/reset", "password", "sbagliata")
                .getFlashMap()), "id=\"ricomincia\"");
        assertThat(reset.indexOf("data-arrive-here")).as("dopo il campo").isGreaterThan(reset.indexOf("id=\"resetPassword\""))
                .isLessThan(reset.indexOf("checkin-save-row"));

        String deletion = TemplatePages.element(new AccountPages.Privacy()
                .page(Map.of("errorKey", "privacy.delete.wrongPassword")), "id=\"elimina\"");
        assertThat(deletion.indexOf("data-arrive-here")).as("dopo il campo").isGreaterThan(deletion.indexOf("id=\"password\""))
                .isLessThan(deletion.indexOf("checkin-save-row"));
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
        assertThat(TemplatePages.element(rendered, "id=\"ricomincia\""))
                .doesNotContainPattern("<dialog[^>]*\\sopen[\\s=>]");
    }

    @Test
    @DisplayName("un foglio del profilo rifiutato rimanda al foglio, e ricaricando non si legge «Non trovato»")
    void aRefusedProfileRedirects() {
        var page = new AccountPages.Profile();

        MvcResult result = page.post("/profile/corpo", "weightKg", "620", "heightCm", "168");

        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/profile?corpo=true#corpo");
        String rendered = page.page(result.getFlashMap());
        assertThat(TemplatePages.element(rendered, "data-arrive-here")).contains("Inserisci un peso tra 25 e 400 kg.");
        assertThat(AccountPages.Profile.field(rendered, "weightKg")).contains("value=\"620\"");
        assertThat((Map<String, Object>) result.getFlashMap()).doesNotContainKey("passwordErrorKey");
    }

}
