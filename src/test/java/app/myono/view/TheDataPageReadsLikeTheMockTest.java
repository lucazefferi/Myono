package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import app.myono.service.GdprService;

/**
 * «I tuoi dati» si legge come la schermata 28 del mock (taglio 9, 27/09).
 *
 * <p><b>Prima</b>: un collegamento all'informativa e, subito sotto, il modulo con la password e il bottone rosso
 * in vista; «Indietro» portava alla home, e un rifiuto tornava in cima alla pagina con la frase sopra al
 * modulo. <b>Ora</b>: «Indietro» verso il profilo (T9-D9), le righe per quello che si fa con i propri dati (la
 * copia chiesta per email all'indirizzo dell'informativa, T9-D11; l'informativa; i termini, T9-D16), la carta
 * dell'abbonamento, e in fondo la riga rossa che apre il foglio - anche dal server, e con il rifiuto.
 */
class TheDataPageReadsLikeTheMockTest {

    @Test
    @DisplayName("indietro al profilo, le tre righe, la riga rossa in fondo, il foglio chiuso")
    void theRows() {
        String page = new AccountPages.Privacy().page(Map.of());

        assertThat(page).contains("I tuoi dati").doesNotContain("Sono tuoi: puoi averne una copia o cancellarli.");
        assertThat(TemplatePages.element(page, "class=\"back-link")).contains("href=\"/profile\"");
        assertThat(page).contains("href=\"mailto:privacy@example.com?subject=Richiesta%20di%20una%20copia%20dei%20miei%20dati\"")
                .contains("href=\"/privacy-policy\"").contains("href=\"/terms\"");
        assertThat(page.lastIndexOf("record-tile")).as("la riga rossa è l'ultima")
                .isEqualTo(page.indexOf("record-tile body-row is-danger"));
        assertThat(TemplatePages.element(page, "is-danger")).contains("Elimina l&#39;account")
                .contains("href=\"/privacy?elimina=true#elimina\"");
        assertThat(TemplatePages.element(page, "id=\"elimina\"")).doesNotContainPattern("<dialog[^>]*\\sopen[\\s=>]")
                .contains("action=\"/privacy/delete-account\"").contains("data-send-once")
                .contains("data-confirm-yes=\"Sì, eliminalo\"").contains("data-confirm-no=\"No, tienilo\"")
                .as("e dice tutto quello che se ne va").contains("passi, notti, battito a riposo, HRV e allenamenti dal telefono");
    }

    @Test
    @DisplayName("?elimina apre il foglio dal server, con la X che torna alla pagina")
    void theServerOpensTheSheet() {
        String sheet = TemplatePages.element(new AccountPages.Privacy().page(Map.of(), "elimina", "true"),
                "id=\"elimina\"");

        assertThat(sheet).containsPattern("<dialog[^>]*\\sopen[\\s=>]")
                .contains("data-sheet-autoopen-drop=\"elimina\"").contains("href=\"/privacy\"");
    }

    @Test
    @DisplayName("la password sbagliata torna al foglio aperto, con la frase in vista e senza la password")
    void aRefusalComesBackToTheSheet() {
        var privacy = new AccountPages.Privacy();
        when(privacy.gdpr.deleteAccount(any(), anyString())).thenReturn(GdprService.Deletion.WRONG_PASSWORD);

        MvcResult result = privacy.post("/privacy/delete-account", "password", "sbagliata-123");

        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/privacy?elimina=true#elimina");
        assertThat(result.getFlashMap().toString()).doesNotContain("sbagliata-123");
        String sheet = TemplatePages.element(privacy.page(result.getFlashMap()), "id=\"elimina\"");
        assertThat(sheet).containsPattern("<dialog[^>]*\\sopen[\\s=>]");
        assertThat(TemplatePages.element(sheet, "data-arrive-here")).contains("Password non corretta.");
    }
}
