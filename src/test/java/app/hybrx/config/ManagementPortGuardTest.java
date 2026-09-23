package app.hybrx.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'actuator non può finire sulla porta pubblica, e non è più solo una frase in OPERAZIONI.md.
 *
 * <p>Audit di sicurezza di settembre 2026, M-13: il {@code permitAll} della catena di management
 * reggeva interamente su una variabile d'ambiente, e {@code MANAGEMENT_SERVER_PORT=${PORT}} è la
 * scorciatoia naturale quando una piattaforma vuole l'health check sulla porta pubblica.
 */
class ManagementPortGuardTest {

    @Test
    @DisplayName("la porta di management uguale a quella pubblica ferma l'avvio")
    void theSamePortRefusesToStart() {
        assertThatThrownBy(() -> ManagementPortGuard.check(8080, 8080))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("public");
    }

    @Test
    @DisplayName("una porta di management assente ferma l'avvio")
    void anUnsetPortRefusesToStart() {
        assertThatThrownBy(() -> ManagementPortGuard.check(8080, -1))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("due porte diverse vanno bene")
    void twoDifferentPortsAreFine() {
        assertThatCode(() -> ManagementPortGuard.check(8080, 9091)).doesNotThrowAnyException();
    }

    /**
     * E il file delle proprietà, che è quello che parte in produzione, rispetta la regola: porta
     * impostata, diversa da quella pubblica, e nessun asterisco nell'elenco degli endpoint esposti.
     */
    @Test
    @DisplayName("le proprieta' committate rispettano la regola, senza asterischi")
    void theCommittedPropertiesFollowTheRule() throws IOException {
        Properties properties = new Properties();
        try (var in = Files.newBufferedReader(
                Path.of("src/main/resources/application.properties"), StandardCharsets.UTF_8)) {
            properties.load(in);
        }

        String management = properties.getProperty("management.server.port");
        assertThat(management).as("impostata").isNotBlank();
        assertThat(management).as("e diversa dal default della porta pubblica").isNotEqualTo("8080");
        assertThat(properties.getProperty("server.port")).doesNotContain(management);
        assertThat(properties.getProperty("management.endpoints.web.exposure.include"))
                .as("un asterisco esporrebbe env, heapdump e loggers")
                .doesNotContain("*");
    }
}
