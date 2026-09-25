package app.hybrx.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un account sa a quale testo dell'informativa ha detto di sì.
 *
 * <p><b>Scan S-034.</b> {@code users.health_consent_at} diceva <i>quando</i>, non <i>a cosa</i>:
 * l'informativa promette di chiedere di nuovo il consenso quando il testo cambia, e non c'era modo
 * di sapere chi avesse accettato quale versione. Adesso l'account nasce con la versione in vigore, e
 * la versione in vigore è quella che le due pagine dell'informativa scrivono in cima: chi aggiorna
 * il testo e dimentica la costante, o il contrario, trova questa prova rossa. Che la registrazione
 * la scriva davvero lo prova {@code RegistrationIT}, sul database.
 */
class TheConsentNamesTheTextItWasGivenToTest {

    @Test
    @DisplayName("la versione in vigore è quella che le due pagine scrivono")
    void theVersionIsTheOneThePagesShow() throws IOException {
        assertThat(Files.readString(Path.of("src/main/resources/templates/legal/privacy-policy-it.html")))
                .contains("· versione " + UserAccount.POLICY_VERSION + "</p>");
        assertThat(Files.readString(Path.of("src/main/resources/templates/legal/privacy-policy-en.html")))
                .contains("· version " + UserAccount.POLICY_VERSION + "</p>");
    }
}
