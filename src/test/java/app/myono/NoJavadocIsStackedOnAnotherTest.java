package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un javadoc sopra un altro javadoc non documenta niente.
 *
 * <p>Il compilatore attacca a una dichiarazione solo il commento {@code /**} che la precede, quindi
 * il primo di due impilati resta sospeso: non compare da nessuna parte, e chi legge il file lo
 * prende per la descrizione del metodo sotto. Lo scan di produzione del 23/09 (S-084) ne ha trovati
 * trenta: metodi spostati o tolti che avevano lasciato indietro il loro javadoc, e in un caso su
 * tre quello che restava descriveva un comportamento che non c'era piu' - la lettura degli upload
 * con {@code getBytes()} in cinque controller, un conteggio di serie la cui query era stata tolta.
 *
 * <p>Un fatto sul sorgente, e una lettura del sorgente e' il modo giusto di guardarlo. Quello che
 * si cerca e' un commento che si apre con {@code /**} subito dopo la chiusura di un altro, con al
 * piu' righe vuote in mezzo; un blocco {@code /* ... *}{@code /} normale davanti a un javadoc e' un
 * altro discorso, e non conta.
 */
class NoJavadocIsStackedOnAnotherTest {

    private static final Path MAIN = Path.of("src/main/java");

    @Test
    @DisplayName("nessun javadoc e' impilato su un altro: il primo non documenterebbe niente")
    void everyJavadocBelongsToWhatFollowsIt() throws IOException {
        List<String> stacked = new ArrayList<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path java : files.filter(f -> f.toString().endsWith(".java")).sorted().toList()) {
                List<String> lines = Files.readAllLines(java, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    if (!lines.get(i).strip().startsWith("/**")) {
                        continue;
                    }
                    int end = i;
                    while (end < lines.size() && !lines.get(end).strip().endsWith("*/")) {
                        end++;
                    }
                    int next = end + 1;
                    while (next < lines.size() && lines.get(next).isBlank()) {
                        next++;
                    }
                    if (next < lines.size() && lines.get(next).strip().startsWith("/**")) {
                        stacked.add(MAIN.relativize(java) + ":" + (i + 1) + " "
                                + lines.get(i).strip() + " " + (i + 1 < lines.size() && i != end
                                        ? lines.get(i + 1).strip() : ""));
                    }
                    i = end;
                }
            }
        }
        assertThat(stacked)
                .as("javadoc che non documentano niente: spostali sul membro che descrivono, o"
                        + " toglili se quel membro non esiste piu'")
                .isEmpty();
    }
}
