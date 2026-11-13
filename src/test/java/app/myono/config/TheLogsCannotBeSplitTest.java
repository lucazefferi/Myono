package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import net.logstash.logback.encoder.LogstashEncoder;

/**
 * Un valore con un a capo dentro non spezza una riga del log di produzione (13/11). È la ragione per cui le tre
 * segnalazioni CRLF_INJECTION_LOGS di SpotBugs hanno un'eccezione: il codificatore JSON di produzione
 * ({@code logback-spring.xml}, profilo {@code prod}) scrive l'a capo come {@code \n} dentro la stringa, e un messaggio
 * resta una riga sola, che nessuno può far passare per due.
 */
class TheLogsCannotBeSplitTest {

    @Test
    @DisplayName("un a capo in un valore resta dentro la riga JSON, scritto come \\n")
    void aNewlineStaysInsideTheLine() {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        LogstashEncoder encoder = new LogstashEncoder();
        encoder.setContext(context);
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
