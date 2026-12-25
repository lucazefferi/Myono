package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * «Elimina i dati importati» c'è quando c'è qualcosa da cancellare, e funziona senza script (taglio 9, D5,
 * 27/09).
 *
 * <p><b>Prima.</b> Era un {@code type=button} che chiamava {@code fetch(DELETE)}: senza script, toccato, non
 * faceva niente. E compariva solo con un consenso al testo di oggi ({@code granted()}): Giulia sull'app di
 * prova ha ventun giorni di passi e ventun notti e nessun consenso registrato, e la pagina le diceva di usare
 * «Elimina i dati importati» - un bottone che non c'era. In produzione succede a chi ha dati arrivati prima
 * della V91, o un consenso al testo di prima (critica al piano, E5).
 *
 * <p><b>Ora</b> la riga c'è quando il server trova qualcosa da cancellare o un consenso da ritirare, con il
 * pilota acceso o spento; il comando è un modulo vero in un foglio che il server manda aperto da
 * {@code ?elimina-dati}; l'invio cancella una volta e torna con la frase. Il gettone CSRF e i dati di
 * un'altra atleta sono provati con i filtri veri, su PostgreSQL ({@code TheErasuresNeedTheTokenIT},
 * {@code HealthSyncIT}).
 */
class ErasingThePhoneDataWorksWithoutAScriptTest {

    @Test
    @DisplayName("con dati del telefono e nessun consenso la riga c'è, e porta al foglio anche senza script")
    void theRowIsThereWithDataAndNoConsent() {
        var server = new AccountPages.Connections(true);
        when(server.phoneImports.somethingToErase(AccountPages.ATHLETE)).thenReturn(true);

        String page = AccountPages.connections(server.get(Map.of()));

        assertThat(page).contains("href=\"/connections?elimina-dati=true#elimina-dati\"");
        String sheet = TemplatePages.element(page, "id=\"elimina-dati\"");
        assertThat(sheet).as("il foglio e' nella pagina, chiuso").isNotEmpty()
                .doesNotContainPattern("<dialog[^>]*\\sopen[\\s=>]");
        assertThat(sheet).as("con un modulo vero").contains("action=\"/connections/phone/erase\"")
                .contains("method=\"post\"").contains("data-send-once")
                .as("e la frase dice le notti e il battito").contains("passi, calorie, notti, battito a riposo, HRV e allenamenti").contains("ai file .FIT")
                .as("e cosa resta").contains("li allenamenti registrati con Myono");
    }

    @Test
    @DisplayName("e anche a pilota spento: ritirare un consenso non dipende da un interruttore")
    void andWithThePilotOff() {
        var server = new AccountPages.Connections(false);
        when(server.phoneImports.somethingToErase(AccountPages.ATHLETE)).thenReturn(true);

        String page = AccountPages.connections(server.get(Map.of()));

        assertThat(page).contains("action=\"/connections/phone/erase\"");
    }

    @Test
    @DisplayName("niente da cancellare, nessuna riga")
    void nothingToEraseNoRow() {
        var server = new AccountPages.Connections(true);

        String page = AccountPages.connections(server.get(Map.of()));

        assertThat(page).doesNotContain("elimina-dati").doesNotContain("/connections/phone/erase");
    }

    @Test
    @DisplayName("?elimina-dati apre il foglio dal server, con la X che torna alla pagina")
    void theServerOpensTheSheet() {
        var server = new AccountPages.Connections(true);
        when(server.phoneImports.somethingToErase(AccountPages.ATHLETE)).thenReturn(true);

        String sheet = TemplatePages.element(
                AccountPages.connections(server.get(Map.of(), "elimina-dati", "true")), "id=\"elimina-dati\"");

        assertThat(sheet).containsPattern("<dialog[^>]*\\sopen[\\s=>]")
                .contains("data-sheet-autoopen-drop=\"elimina-dati\"")
                .containsPattern("<a[^>]*class=\"orb-x\"[^>]*href=\"/connections\"");
    }

    @Test
    @DisplayName("l'invio cancella una volta e torna alla pagina con la frase in vista")
    void theFormErasesOnce() {
        var server = new AccountPages.Connections(true);

        MvcResult result = server.post("/connections/phone/erase");

        verify(server.phoneImports, times(1)).eraseAll(AccountPages.ATHLETE);
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/connections");
        assertThat((Map<String, Object>) result.getFlashMap()).containsEntry("healthErased", true);
        String page = AccountPages.connections(server.get(Map.of("healthErased", true)));
        assertThat(TemplatePages.element(page, "data-arrive-here"))
                .contains("Dati importati eliminati: passi, notti, battito a riposo, HRV e allenamenti");
    }

    @Test
    @DisplayName("il sesto invio del minuto non cancella niente, e torna al foglio con la frase")
    void theLimitRefuses() {
        var server = new AccountPages.Connections(true);
        for (int i = 0; i < 5; i++) {
            server.post("/connections/phone/erase");
        }

        MvcResult sixth = server.post("/connections/phone/erase");

        verify(server.phoneImports, times(5)).eraseAll(AccountPages.ATHLETE);
        assertThat(sixth.getResponse().getRedirectedUrl()).isEqualTo("/connections?elimina-dati=true#elimina-dati");
        assertThat((Map<String, Object>) sixth.getFlashMap()).containsEntry("healthEraseError", "health.erase.tooMany");
    }

    /**
     * A pilota spento la cancellazione funziona lo stesso (verifiche del taglio 9, 27/09, M17): cancellare non legge
     * niente e non costa niente, e il ritiro di un consenso dell'art. 9 non può dipendere da un interruttore del
     * gestore. Lo dicevano OPERAZIONI, APP-MOBILE, la SPECIFICA e le DECISIONI, e nessuna prova lo teneva.
     */
    @Test
    @DisplayName("a pilota spento l'invio cancella lo stesso, e torna alla pagina")
    void theErasureWorksWithThePilotOff() {
        var server = new AccountPages.Connections(false);

        MvcResult result = server.post("/connections/phone/erase");

        verify(server.phoneImports, times(1)).eraseAll(AccountPages.ATHLETE);
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/connections");
    }

    /**
     * «Troppe cancellazioni» si legge anche quando non c'è più niente da cancellare (verifiche del taglio 9): la
     * frase stava solo dentro al foglio, e il foglio si disegna solo con qualcosa da cancellare - dopo la prima
     * cancellazione il sesto tocco atterrava su una pagina senza una parola.
     */
    @Test
    @DisplayName("il rifiuto del limite si legge anche senza il foglio")
    void theRefusalIsReadWithoutTheSheet() {
        var server = new AccountPages.Connections(true);

        String page = AccountPages.connections(server.get(Map.of("healthEraseError", "health.erase.tooMany")));

        assertThat(page).doesNotContain("id=\"elimina-dati\"");
        assertThat(TemplatePages.element(page, "data-arrive-here")).contains("Troppe cancellazioni");
    }
}
