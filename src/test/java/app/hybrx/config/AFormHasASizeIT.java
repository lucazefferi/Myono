package app.hybrx.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.embedded.tomcat.TomcatWebServer;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;

/**
 * Un modulo, non un file, ha la sua misura: Tomcat legge al massimo 256 KB di corpo urlencoded.
 *
 * <p>Il default di Spring Boot è 2 MB, e 2 MB li legge anche per chi non ha fatto l'accesso, prima che
 * il controllo del token lo rifiuti; e un campo di testo finiva intero in un flash in sessione (scan,
 * giro 5). Il modulo più grande dell'applicazione sta sotto i 50 KB anche con ogni campo pieno. Letto
 * dal connettore vero, non dal file delle proprietà: è il numero che Tomcat usa.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@RequiresDocker
class AFormHasASizeIT extends DatabaseIntegrationTestBase {

    @Autowired
    private ServletWebServerApplicationContext context;

    /** Il server vero vuole la porta di management, e ManagementPortGuard non accetta lo 0. */
    @DynamicPropertySource
    static void managementPort(DynamicPropertyRegistry registry) throws java.io.IOException {
        try (var socket = new java.net.ServerSocket(0)) {
            int free = socket.getLocalPort();
            registry.add("management.server.port", () -> free);
        }
    }

    @Test
    @DisplayName("il connettore legge al massimo 256 KB di un modulo")
    void theConnectorHasTheLimit() {
        var connector = ((TomcatWebServer) context.getWebServer()).getTomcat().getConnector();
        assertThat(connector.getMaxPostSize()).isEqualTo(256 * 1024);
    }
}
