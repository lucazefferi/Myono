package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il comando che cancella un allenamento non si prende per sbaglio (Luca, 29/09: <i>«spesso toccando l'icona del
 * grafico per vedere i dettagli pesca invece l'icona elimina, non va bene: non vogliamo che uno per sbaglio elimini un
 * allenamento fatto, azione irreversibile»</i>). Prima i bersagli da 44 punti di grafici e X si toccavano; ora fra la X e
 * il comando accanto ci sono otto punti dove il dito non prende niente ({@code --destructive-gap}; dieci fino al 29/10, poi la scala degli 8) sulle date (penna e
 * X); sulla carta «Ultima sessione» c'erano fino al 13/10, quando i comandi sono diventati quattro e equidistanti (sotto). Lo storico allenamenti no: li' condividi e la X, e la colonna
 * e' piena per prova - vedi {@code TheHistoryTakesAFingerTest} - e si e' lasciata com'e'.
 */
class ADestructiveIconHasAirAroundItTest {

    private static String css() throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("otto punti fra la X e il comando accanto, sulle date")
    void theXHasEightPointsOfAir() throws IOException {
        String css = css();
        assertThat(css).contains("--destructive-gap: 8px;");
        // Sulla carta «Ultima sessione» l'aria non c'e' piu' dal 13/10: quattro comandi, e Luca li vuole equidistanti
        // («il bottone elimina è troppo staccato dagli altri»). Resta la conferma prima di cancellare, sotto.
        assertThat(css).as("le date: la penna sta otto punti piu' a sinistra, e il nome le lascia il posto")
                .contains("right: calc(14px + var(--destructive-gap));")
                .contains("padding-right: calc(62px + var(--destructive-gap));");
    }

    /**
     * <b>Sulla carta «Ultima sessione» la X e' equidistante dal 13/10</b>: Luca, sulla prima versione, <i>«metti la X
     * equidistante dalle altre icone»</i> e poi <i>«il bottone elimina è troppo staccato dagli altri»</i>; dal 24/10 (mock A)
     * e' di nuovo nella riga, l'ultima dopo condividi e i grafici, alla stessa distanza. I dieci punti del 29/09 se ne vanno
     * da li', e quello che resta fra un tocco sbagliato e un allenamento cancellato e' la conferma che nomina la cosa: il
     * modulo la porta, e la porta il frammento della carta.
     */
    @Test
    @DisplayName("ultima sessione: la X accanto agli altri, e cancellare chiede prima")
    void onTheLastSessionTheConfirmationGuardsTheX() throws IOException {
        String card = Files.readString(Path.of("src/main/resources/templates/fragments/last-session.html"),
                StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
        int form = card.indexOf("<form class=\"session-delete\"");
        assertThat(form).isPositive();
        assertThat(card.substring(form, card.indexOf('>', form)))
                .contains("data-confirm=#{lastSession.deleteConfirm(${keptDays})}").contains("data-send-once");
        assertThat(css()).doesNotContainPattern("\\.last-session-tools > \\.session-delete \\{[^}]*destructive-gap");
    }

    @Test
    @DisplayName("toccata la penna di una gara si stringe la penna, non tutta la riga")
    void thePenIsAnIconOfItsOwn() throws IOException {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).contains(".event-row-edit, .memory-row-edit");
    }

    @Test
    @DisplayName("la X prende sei punti in meno del bersaglio da 44: `clip-path: inset(3px)` sulle X che cancellano e che chiudono")
    void theXIsALittleHarderToHit() throws IOException {
        String css = css();
        assertThat(css).containsPattern("\\.delete-x,\\s*\\.record-erase \\.orb-x,\\s*\\.orb-x\\[data-sheet-close\\] \\{ clip-path: inset\\(3px\\); \\}");
    }

    @Test
    @DisplayName("tutte le penne si stringono da sole: quelle a maschera e quelle disegnate come segno")
    void everyPenIsAnIconOfItsOwn() throws IOException {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).contains(".event-row-edit, .memory-row-edit")
                .as("le penne che sono un segno (`icon('edit')`, un svg) sono coperte da `svg`, e quelle sul segno di una riga da `.record-ico`")
                .contains("var ICON = 'svg, .ico,").contains(".record-ico");
    }
}
