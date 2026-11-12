package app.myono.service;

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
 * Il prefisso «non contato» sta accanto a un embedding, e a nient'altro.
 *
 * <p><b>L'invariante</b> è scritta in un commento di {@code MemoryService}: un embedding può non
 * essere contato perché sta sempre dentro a una completion che il tetto ha già contato — «scoperto va
 * bene solo perché sta dietro qualcosa di coperto». Nessun meccanismo la imponeva, e l'audit di
 * sicurezza di settembre 2026 (C-1) ha trovato chi la rompeva: {@code SelfReportNotes} registrava una
 * <em>completion</em> vera sotto {@code UNCAPPED_PREFIX}, dietro un endpoint senza limite. Una
 * chiamata a pagamento che né il tetto dell'atleta, né quello di piattaforma, né alcun limitatore
 * potevano vedere.
 *
 * <p>La regola diventa meccanica: ogni {@code UNCAPPED_PREFIX} nel codice dei servizi deve stare a
 * pochi righe da un {@code model.embed(}, e mai in un file che chiama {@code .prompt()}. Sorgente e
 * non runtime, di proposito: la proprietà è «chi usa il prefisso», che è un fatto sul codice.
 */
class UncappedIsOnlyForEmbeddingsTest {

    private static final Path SERVICES = Path.of("src/main/java/app/myono/service");

    /** Quante righe dopo il prefisso deve comparire l'embedding perché sia «accanto». */
    private static final int WITHIN_LINES = 12;

    @Test
    @DisplayName("ogni uso di UNCAPPED_PREFIX sta accanto a model.embed, mai a una completion")
    void uncappedMeansEmbedding() throws IOException {
        List<String> abusi = new ArrayList<>();

        try (Stream<Path> sources = Files.walk(SERVICES)) {
            for (Path source : sources.filter(p -> p.toString().endsWith(".java")).toList()) {
                String name = source.getFileName().toString();
                if (name.equals("AiBudgetGuard.java")) {
                    continue; // e' dove il prefisso e' definito e contato, non usato
                }
                List<String> lines = Files.readAllLines(source, StandardCharsets.UTF_8);
                String whole = String.join("\n", lines);
                for (int i = 0; i < lines.size(); i++) {
                    if (!lines.get(i).contains("UNCAPPED_PREFIX") || lines.get(i).trim().startsWith("//")
                            || lines.get(i).trim().startsWith("*")) {
                        continue;
                    }
                    if (whole.contains(".prompt()")) {
                        abusi.add(name + ":" + (i + 1) + " - il file chiama .prompt(), quindi la sua "
                                + "chiamata e' una completion e va prenotata, non scoperta");
                        continue;
                    }
                    boolean embed = false;
                    for (int j = i; j < Math.min(lines.size(), i + WITHIN_LINES); j++) {
                        if (lines.get(j).contains("model.embed(")) {
                            embed = true;
                        }
                    }
                    if (!embed) {
                        abusi.add(name + ":" + (i + 1) + " - nessun model.embed( nelle "
                                + WITHIN_LINES + " righe successive");
                    }
                }
            }
        }

        assertThat(abusi)
                .as("il prefisso non contato e' per gli embedding: una completion registrata cosi' "
                        + "sfugge a tutti i tetti insieme")
                .isEmpty();
    }

    /** Una scansione che non trova gli embedding passerebbe trovando niente. */
    @Test
    @DisplayName("la scansione vede davvero gli embedding di MemoryService")
    void theScanSeesTheEmbeddings() throws IOException {
        String memory = Files.readString(SERVICES.resolve("MemoryService.java"), StandardCharsets.UTF_8);
        assertThat(memory.split("UNCAPPED_PREFIX", -1).length - 1)
                .as("il richiamo e le due scritture")
                .isGreaterThanOrEqualTo(3);
    }
}
