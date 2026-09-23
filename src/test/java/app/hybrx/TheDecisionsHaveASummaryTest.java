package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il registro delle decisioni ha un sommario per tema, e il sommario elenca tutte le sezioni.
 *
 * <p>Deciso il 24/09: il registro aveva 258 sezioni in 17.000 righe, in ordine di data e basta, e
 * nessuno lo apriva per cercare qualcosa. Un sommario che si aggiorna a mano smette di dire il vero
 * alla prima sezione dimenticata - è la forma di «un numero scritto in prosa» già pagata con il
 * memo dello scan - quindi lo tiene questa prova: ogni titolo di sezione compare nel sommario, e
 * ogni voce del sommario è il titolo di una sezione che c'è.
 */
class TheDecisionsHaveASummaryTest {

    private static final Path DECISIONS = Path.of("docs/DECISIONI.md");
    private static final String SUMMARY = "## Sommario per tema";

    @Test
    @DisplayName("ogni sezione di DECISIONI.md è nel sommario per tema, e ogni voce del sommario esiste")
    void everySectionIsInTheSummary() throws IOException {
        List<String> lines = Files.readAllLines(DECISIONS, StandardCharsets.UTF_8);
        int start = lines.indexOf(SUMMARY);
        assertThat(start).as("il sommario per tema esiste").isGreaterThan(-1);

        Set<String> listed = new LinkedHashSet<>();
        int i = start + 1;
        while (i < lines.size() && !lines.get(i).startsWith("## ") && !lines.get(i).equals("---")) {
            if (lines.get(i).startsWith("- ")) {
                listed.add(lines.get(i).substring(2).strip());
            }
            i++;
        }
        Set<String> sections = new LinkedHashSet<>();
        for (String line : lines) {
            if (line.startsWith("## ") && !line.equals(SUMMARY)) {
                sections.add(line.substring(3).strip());
            }
        }

        List<String> missing = new ArrayList<>(sections);
        missing.removeAll(listed);
        assertThat(missing).as("sezioni che il sommario per tema non elenca: aggiungile sotto il loro tema")
                .isEmpty();
        List<String> ghosts = new ArrayList<>(listed);
        ghosts.removeAll(sections);
        assertThat(ghosts).as("voci del sommario che non sono il titolo di nessuna sezione").isEmpty();
    }
}
