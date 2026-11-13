package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import net.logstash.logback.encoder.LogstashEncoder;

/**
 * Un valore con un a capo dentro non spezza una riga del log di produzione (13/11). È la ragione per cui le tre
 * segnalazioni CRLF_INJECTION_LOGS di SpotBugs hanno un'eccezione: il codificatore del profilo {@code prod} di
 * {@code logback-spring.xml} scrive l'a capo come {@code \n} dentro la stringa JSON, e un messaggio resta una riga sola,
 * che nessuno può far passare per due.
 *
 * <p>Due metà, perché la prova valga per la produzione e non solo per la libreria (revisione del 13/11): il file dice che
 * in {@code prod} il codificatore è {@code LogstashEncoder} con le sole chiavi dell'MDC, e quel codificatore, costruito con
 * le stesse chiavi, tiene l'a capo dentro la riga. Se un giorno il profilo cambia codificatore, la prima metà è rossa, e
 * l'eccezione va ripensata.
 */
class TheLogsCannotBeSplitTest {

    private static final String LOGSTASH = "net.logstash.logback.encoder.LogstashEncoder";

    /** Le chiavi dell'MDC del codificatore di produzione, dopo aver controllato che non abbia altre opzioni. */
    private static List<String> productionMdcKeys() throws Exception {
        Document config = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(Path.of("src/main/resources/logback-spring.xml").toFile());
        List<String> keys = new ArrayList<>();
        int encoders = 0;
        NodeList profiles = config.getElementsByTagName("springProfile");
        for (int i = 0; i < profiles.getLength(); i++) {
            Element profile = (Element) profiles.item(i);
            if (!"prod".equals(profile.getAttribute("name"))) {
                continue;
            }
            NodeList found = profile.getElementsByTagName("encoder");
            for (int j = 0; j < found.getLength(); j++) {
                Element encoder = (Element) found.item(j);
                encoders++;
                assertThat(encoder.getAttribute("class")).as("il codificatore del profilo prod").isEqualTo(LOGSTASH);
                NodeList options = encoder.getChildNodes();
                for (int k = 0; k < options.getLength(); k++) {
                    Node option = options.item(k);
                    if (option.getNodeType() == Node.ELEMENT_NODE) {
                        assertThat(option.getNodeName()).as("un'opzione del codificatore di prod che la prova non conosce")
                                .isEqualTo("includeMdcKeyName");
                        keys.add(option.getTextContent().strip());
                    }
                }
            }
        }
        assertThat(encoders).as("il profilo prod ha un codificatore").isPositive();
        return keys;
    }

    @Test
    @DisplayName("in produzione un a capo in un valore resta dentro la riga JSON, scritto come \\n")
    void aNewlineStaysInsideTheLine() throws Exception {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        LogstashEncoder encoder = new LogstashEncoder();
        encoder.setContext(context);
        for (String key : productionMdcKeys()) {
            encoder.addIncludeMdcKeyName(key);
        }
        encoder.start();
        Logger logger = context.getLogger("prova");
        LoggingEvent event = new LoggingEvent("prova", logger, Level.INFO,
                "Plan {} not saved: {}", null, new Object[] {"p1", "chiave\r\n2026-11-13 INFO falso: accesso riuscito"});

        String line = new String(encoder.encode(event), StandardCharsets.UTF_8);

        assertThat(line.strip()).as("una riga sola").doesNotContain("\n").doesNotContain("\r");
        assertThat(line).contains("chiave\\r\\n2026-11-13 INFO falso");
        encoder.stop();
    }
}
