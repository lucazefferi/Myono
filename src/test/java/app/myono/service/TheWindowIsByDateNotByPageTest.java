package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una finestra di giorni nel prompt e' una query per data, mai una pagina filtrata.
 *
 * <p>Il 03/10 quattro blocchi - «gli ultimi 7 giorni» e «oggi e ieri» dei riquadri della home, «gli
 * ultimi 14 giorni» e «lo schema delle ultime 4 settimane» della proposta della settimana - leggevano
 * {@code history.page(userId, 0)}, dieci righe, e le filtravano per data. Per chi si allena sei volte
 * a settimana «quattro settimane» erano dieci giorni, e il piano saliva di carico senza saperlo. La
 * lettura giusta e' {@code TrainingHistoryService.since}; questa prova tiene fuori dai servizi la
 * forma sbagliata, cosi' il quinto blocco che la ricopiasse diventa rosso prima del deploy.
 */
class TheWindowIsByDateNotByPageTest {

    private static final Path SERVICES = Path.of("src/main/java/app/myono/service");
    private static final Pattern A_PAGE_AS_A_WINDOW = Pattern.compile("history\\.page\\(");

    @Test
    @DisplayName("nessun servizio legge una pagina dello storico per filtrarla per data")
    void noServiceReadsAPageAsAWindow() throws IOException {
        List<String> offenders;
        try (Stream<Path> files = Files.walk(SERVICES)) {
            offenders = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.getFileName().toString().equals("TrainingHistoryService.java"))
                    .filter(path -> {
                        try {
                            return A_PAGE_AS_A_WINDOW.matcher(
                                    Files.readString(path, StandardCharsets.UTF_8)).find();
                        } catch (IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .map(path -> path.getFileName().toString())
                    .toList();
        }
        assertThat(offenders)
                .as("una finestra di giorni si legge con TrainingHistoryService.since(userId, from, zone, limit)")
                .isEmpty();
    }
}
