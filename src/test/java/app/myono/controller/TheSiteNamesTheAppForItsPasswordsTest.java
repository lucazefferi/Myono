package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * La metà del sito del collegamento fra l'app iPhone e www.myono.it (§92, 22/11): iOS propone di salvare e di riempire
 * dentro l'app la password del sito solo se l'app nomina il sito (Associated Domains, {@code webcredentials:}) e il sito
 * nomina l'app, in questo file.
 */
class TheSiteNamesTheAppForItsPasswordsTest {

    @Test
    @DisplayName("il sito nomina l'app per le password, e per nient'altro")
    void theAppIsNamedForThePasswordsOnly() {
        ResponseEntity<?> response = new AppAssociationController("TEAMID.app.myono.mobile").appleAppSiteAssociation();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(
                Map.of("webcredentials", Map.of("apps", List.of("TEAMID.app.myono.mobile"))));
        // Niente applinks: con quelli ogni link di www.myono.it si aprirebbe nell'app per chi ce l'ha, compreso quello
        // di un'email o di un risultato di ricerca. Il 19/10 se ne sono andati con l'unico link che servivano.
        assertThat(String.valueOf(response.getBody())).doesNotContain("applinks");
    }

    @Test
    @DisplayName("senza un'app da nominare il file non c'è")
    void nothingIsPublishedWithoutAnApp() {
        assertThat(new AppAssociationController(" ").appleAppSiteAssociation().getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("e l'app nominata è quella firmata dal workflow: il Team ID e app.myono.mobile")
    void theDefaultIsTheSignedApp() throws IOException {
        Properties properties = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/application.properties")) {
            properties.load(in);
        }
        assertThat(properties.getProperty("app.mobile.apple-app-id"))
                .isEqualTo("${MOBILE_APPLE_APP_ID:X83GFRVSRX.app.myono.mobile}");
    }
}
