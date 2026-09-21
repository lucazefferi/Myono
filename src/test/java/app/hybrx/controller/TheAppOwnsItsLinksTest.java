package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Chi possiede i link https di questo sito, detto in modo che un telefono possa verificarlo.
 *
 * <p>Il ritorno dell'autorizzazione Strava passava per uno schema inventato, {@code hybrx://}, e
 * uno schema inventato è di chi lo registra per primo: qualunque applicazione può dichiararlo e
 * ricevere il codice. Spenderlo richiede comunque il nostro client secret e la sessione che ha
 * aperto il giro, quindi il danno è limitato — ma «limitato» non è una proprietà su cui appoggiarsi
 * quando l'alternativa la verifica il sistema operativo.
 *
 * <p>Quello che questo test tiene fermo è il default: finché non c'è una build firmata da nominare,
 * i due file non esistono. Pubblicare un'associazione che nomina un'impronta che nessuno possiede è
 * un invito a indovinarla.
 */
class TheAppOwnsItsLinksTest {

    @Test
    @DisplayName("senza una build firmata da nominare, i due file non esistono")
    void nothingIsPublishedUntilThereIsAnAppToName() {
        var unconfigured = new AppAssociationController("", "", "");

        assertThat(unconfigured.assetLinks().getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(unconfigured.appleAppSiteAssociation().getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        // E un pacchetto senza impronta non basta: sarebbe un'associazione che non verifica nulla.
        assertThat(new AppAssociationController("app.hybrx.mobile", "", "").assetLinks()
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("configurato, Android riceve pacchetto e impronte nel formato che verifica")
    void androidGetsWhatItVerifies() {
        ResponseEntity<?> response = new AppAssociationController(
                "app.hybrx.mobile", "AA:BB , CC:DD ", "").assetLinks();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        @SuppressWarnings("unchecked")
        Map<String, Object> statement = ((List<Map<String, Object>>) response.getBody()).get(0);
        assertThat(statement.get("relation"))
                .isEqualTo(List.of("delegate_permission/common.handle_all_urls"));
        @SuppressWarnings("unchecked")
        Map<String, Object> target = (Map<String, Object>) statement.get("target");
        assertThat(target.get("package_name")).isEqualTo("app.hybrx.mobile");
        assertThat(target.get("sha256_cert_fingerprints")).isEqualTo(List.of("AA:BB", "CC:DD"));
    }

    @Test
    @DisplayName("e Apple riceve solo il percorso del ritorno OAuth, non tutto il sito")
    void appleGetsOnlyTheCallbackPath() {
        ResponseEntity<?> response =
                new AppAssociationController("", "", "TEAMID.app.hybrx.mobile")
                        .appleAppSiteAssociation();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = String.valueOf(response.getBody());
        assertThat(body).contains("TEAMID.app.hybrx.mobile")
                .contains("/connections/strava/callback");
        // Un jolly qui manderebbe nell'app ogni pagina di questo sito per chi ce l'ha installata,
        // comprese quelle aperte da un risultato di ricerca.
        assertThat(body).doesNotContain("*");
    }
}
