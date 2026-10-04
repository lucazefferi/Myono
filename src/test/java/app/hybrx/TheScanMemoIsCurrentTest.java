package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il memo sullo scan di produzione dice quante voci sono aperte, e lo dice giusto.
 *
 * <p>Chiesto così: <i>«mettilo in future impl come memo da fare per Luca»</i>, e subito dopo
 * <i>«ovviamente aggiornalo nel caso qualcosa cambi»</i>. Un numero scritto in prosa è una costante
 * che nessuna prova raggiunge - la regola è in {@code CLAUDE.md}, dopo «there are 43 of them» che
 * erano 66 - quindi il numero lo tiene questa prova: ricalcola dal registro le voci aperte, per
 * gravità, e pretende che {@code docs/lavoro/DA-FARE.md} §16 dica le stesse.
 *
 * <p>Un fatto sui documenti, e leggere i documenti è il modo giusto di guardarlo. Una voce è chiusa
 * quando la riga di stato sotto al titolo dice {@code · CORRETTO}, o {@code · NON CORREGGO} con il
 * perché - una decisione presa, come i piani d'abbonamento ancora in costruzione (S-028, S-083).
 * Tutto il resto è aperto, compresa quella «mitigata, non corretta» (S-048), che mitigata non è
 * chiusa, e quella {@code IN SOSPESO}, che aspetta una decisione e quindi non è presa.
 */
class TheScanMemoIsCurrentTest {

    private static final Path SCAN = Path.of("docs/lavoro/SCAN-PRODUZIONE.md");
    private static final Path MEMO = Path.of("docs/lavoro/DA-FARE.md");
    private static final List<String> SEVERITIES = List.of("CRITICO", "ALTO", "MEDIO", "BASSO");

    @Test
    @DisplayName("il memo per Luca conta le voci aperte dello scan come le conta il registro")
    void theMemoCountsWhatTheRegisterSays() throws IOException {
        String scan = Files.readString(SCAN, StandardCharsets.UTF_8);
        Map<String, Integer> open = new LinkedHashMap<>();
        SEVERITIES.forEach(severity -> open.put(severity, 0));
        open.put("altre", 0);
        List<String> urgent = new ArrayList<>();
        Matcher entry = Pattern.compile("\\n### (S-\\d+) — [^\\n]*\\n\\*\\*([^\\n]*?)\\*\\*").matcher(scan);
        while (entry.find()) {
            String status = entry.group(2);
            if (status.contains(" · CORRETTO") || status.contains(" · NON CORREGGO")) {
                continue;
            }
            String first = status.split(" ", 2)[0];
            String severity = SEVERITIES.contains(first) ? first : "altre";
            open.merge(severity, 1, Integer::sum);
            if (severity.equals("CRITICO") || severity.equals("ALTO")) {
                urgent.add(entry.group(1));
            }
        }
        int total = open.values().stream().mapToInt(Integer::intValue).sum();
        String expected = "**Aperte: " + total + "** — CRITICO " + open.get("CRITICO")
                + " · ALTO " + open.get("ALTO") + " · MEDIO " + open.get("MEDIO")
                + " · BASSO " + open.get("BASSO") + " · altre " + open.get("altre") + "\n"
                // «nessuna» quando sono chiuse tutte: una riga che finisce con i due punti e niente
                // dopo si legge come un elenco perso, non come un traguardo.
                + "**Critiche e alte ancora aperte:** "
                + (urgent.isEmpty() ? "nessuna" : String.join(", ", urgent));

        String memo = Files.readString(MEMO, StandardCharsets.UTF_8);
        int start = memo.indexOf("<!-- scan-memo:start -->");
        int end = memo.indexOf("<!-- scan-memo:end -->");
        assertThat(start).as("il blocco del memo esiste").isGreaterThan(-1);
        assertThat(end).isGreaterThan(start);
        // I fine riga normalizzati: su un checkout Windows con autocrlf il file e' CRLF e il confronto
        // qui sotto e' con "\n" - la prova era rossa per i fine riga e fermava l'hook del commit (03/10).
        String block = memo.substring(start + "<!-- scan-memo:start -->".length(), end).strip()
                .replace("\r\n", "\n");

        assertThat(block)
                .as("docs/lavoro/DA-FARE.md §16 non dice più lo stato del registro: aggiorna le due"
                        + " righe fra i marcatori con queste")
                .isEqualTo(expected);
    }
}
