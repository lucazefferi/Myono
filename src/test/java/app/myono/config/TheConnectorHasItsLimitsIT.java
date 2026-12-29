package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.tomcat.TomcatWebServer;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;

/**
 * Il connettore di Tomcat ha i limiti che {@code application.properties} gli scrive, letti dal connettore vero (14/11).
 *
 * <p>Uno solo non deve tenere le connessioni: 20 secondi per mandare i byte di una richiesta e 20 di attesa fra due (il
 * default di Tomcat incorporato è 60, e una connessione che manda un byte ogni 59 secondi resta aperta per sempre),
 * molte connessioni insieme - dietro al proxy di Railway non si contano per rete, e un tetto basso lo riempie uno solo -
 * e al più 30 parti in un multipart. Come {@code AFormHasASizeIT}: il numero che conta è quello che Tomcat usa, non la
 * riga del file, che scritta male non cambia niente.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@RequiresDocker
class TheConnectorHasItsLimitsIT extends DatabaseIntegrationTestBase {

    @Autowired
    private ServletWebServerApplicationContext context;

    @Test
    @DisplayName("i tempi, le connessioni e le parti del connettore vero")
    void theConnectorHasTheLimits() {
        var connector = ((TomcatWebServer) context.getWebServer()).getTomcat().getConnector();
        var protocol = (AbstractHttp11Protocol<?>) connector.getProtocolHandler();

        assertThat(protocol.getConnectionTimeout()).as("connection-timeout, in ms").isEqualTo(20_000);
        assertThat(protocol.getKeepAliveTimeout()).as("keep-alive-timeout, in ms").isEqualTo(20_000);
        assertThat(protocol.getMaxConnections()).as("max-connections: alto, di proposito").isEqualTo(8192);
        assertThat(connector.getMaxPartCount()).as("max-part-count").isEqualTo(30);
        assertThat(connector.getMaxParameterCount()).as("i campi di una scheda di 30 esercizi da 12 serie")
                .isEqualTo(2000).isGreaterThan(30 * (8 + 12 * 4));
    }
}
