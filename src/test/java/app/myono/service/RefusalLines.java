package app.myono.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.slf4j.LoggerFactory;

/**
 * Le righe che {@link AiBudgetGuard} scrive nel registro quando rifiuta, contate per motivo.
 *
 * <p>Fino al 12/11 le prove chiedevano il numero a un contatore, {@code ai.refusals}; il contatore è andato con le
 * pagine di Actuator che nessuno poteva leggere, e quello che resta di un rifiuto è una riga nel registro del deploy.
 * La regola è la stessa - un tetto che rifiuta senza lasciare traccia è una convinzione - e si prova dove la traccia
 * sta adesso. Un'estensione, così l'ascolto si stacca alla fine di ogni prova e una classe non conta le righe di
 * un'altra.
 */
final class RefusalLines implements BeforeEachCallback, AfterEachCallback {

    private static final String LINE = "AI request refused: ";

    private final Logger guard = (Logger) LoggerFactory.getLogger(AiBudgetGuard.class);
    private final ListAppender<ILoggingEvent> lines = new ListAppender<>();

    @Override
    public void beforeEach(ExtensionContext context) {
        lines.start();
        guard.addAppender(lines);
    }

    @Override
    public void afterEach(ExtensionContext context) {
        guard.detachAppender(lines);
        lines.stop();
    }

    /** Quante volte è stato rifiutato per questo motivo, in questa prova. */
    long of(String reason) {
        return lines.list.stream().map(ILoggingEvent::getFormattedMessage).filter((LINE + reason)::equals).count();
    }
}
