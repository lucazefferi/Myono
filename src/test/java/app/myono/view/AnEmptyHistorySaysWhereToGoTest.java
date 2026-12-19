package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Una pagina dello storico oltre la fine non dice «nessun allenamento» a chi ne ha diciassette</b>
 * (taglio 5, D4, 26/09).
 *
 * <p>Riprodotto sull'app di prova: {@code /sessions?page=2} diceva «Nessun allenamento registrato.
 * Premi «Esegui scheda» su una delle tue schede per iniziare.» sopra il pager «Più recenti · 17
 * allenamenti in totale». Ci si arriva cancellando l'ultima riga dell'ultima pagina - lo dice il
 * javadoc di {@code delete} - o a mano. La frase guardava le righe della pagina, non il totale. E
 * da {@code ?page=5} «Più recenti» portava a {@code page=4}, vuota anche lei (critiche del piano).
 *
 * <p>Resa con il controller vero ({@link HistoryPages}).
 */
class AnEmptyHistorySaysWhereToGoTest {

    @Test
    @DisplayName("senza nessun allenamento, la frase del vuoto")
    void nothingAtAllSaysSo() {
        String page = HistoryPages.render(new HistoryPages.Server().list(0, 0, List.of(), Map.of()));

        assertThat(page).contains("Nessun allenamento registrato");
        assertThat(page).as("niente pager per zero righe").doesNotContain("history-pager");
        // E la porta: «Schede» stava nella testata e faceva da collegamento per il vuoto. Uscita dalla
        // testata (taglio 5), la schermata vuota lo porta lei - la regola della schermata vuota.
        String empty = TemplatePages.element(page, "Nessun allenamento registrato");
        // Dal 24/10 la porta e' «Scegli la scheda», da dove si comincia.
        assertThat(empty).containsPattern("<a[^>]*href=\"/allenamento\"[^>]*>Scegli la scheda</a>");
    }

    @Test
    @DisplayName("una pagina oltre la fine lo dice, e porta all'ultima pagina con righe")
    void aPagePastTheEndSaysSo() {
        for (int page : new int[] {2, 5, 400}) {
            String html = HistoryPages.render(new HistoryPages.Server().list(page, 17, List.of(), Map.of()));

            assertThat(html).as("?page=%d: chi ne ha diciassette non ha «nessun allenamento»", page)
                    .doesNotContain("Nessun allenamento registrato");
            String empty = TemplatePages.element(html, "class=\"empty-note history-page-empty\"");
            assertThat(empty).as("?page=%d: la frase sua", page).contains("Niente in questa pagina");
            assertThat(link(empty)).as("?page=%d: e il collegamento all'ultima pagina con righe", page)
                    .isEqualTo("/sessions?page=1");

            String pager = TemplatePages.element(html, "class=\"history-pager\"");
            assertThat(pager).contains("17 allenamenti in totale");
            assertThat(link(pager)).as("?page=%d: «Più recenti» porta dove ci sono righe, non a %d",
                    page, page - 1).isEqualTo("/sessions?page=1");
            assertThat(pager).doesNotContain("Più vecchi");
        }
    }

    /**
     * <b>Un totale che è un multiplo della pagina</b> (verifica delle prove, V10): è proprio lì che
     * cancellare l'ultima riga lascia una pagina vuota, e un conto dell'ultima pagina fatto con
     * {@code total / pageSize} porterebbe da una pagina vuota a un'altra pagina vuota.
     */
    @Test
    @DisplayName("con dieci o venti allenamenti, l'ultima pagina con righe e' la giusta")
    void aTotalThatFillsThePagesExactly() {
        int[][] cases = {{10, 1, 0}, {10, 3, 0}, {20, 2, 1}, {20, 7, 1}, {11, 2, 1}, {30, 3, 2}};
        for (int[] c : cases) {
            String html = HistoryPages.render(new HistoryPages.Server().list(c[1], c[0], List.of(), Map.of()));
            String expected = "/sessions?page=" + c[2];
            assertThat(link(TemplatePages.element(html, "class=\"empty-note history-page-empty\"")))
                    .as("%d allenamenti, ?page=%d: l'ultima con righe", c[0], c[1]).isEqualTo(expected);
            assertThat(link(TemplatePages.element(html, "class=\"history-pager\"")))
                    .as("%d allenamenti, ?page=%d: «Più recenti»", c[0], c[1]).isEqualTo(expected);
        }
    }

    @Test
    @DisplayName("una pagina dentro la fine sfoglia come prima")
    void aPageInsideTheEndPagesAsBefore() {
        String html = HistoryPages.render(new HistoryPages.Server().list(1, 17, HistoryPages.giulia(), Map.of()));

        assertThat(html).doesNotContain("history-page-empty").doesNotContain("Nessun allenamento");
        assertThat(link(TemplatePages.element(html, "class=\"history-pager\"")))
                .isEqualTo("/sessions?page=0");
    }

    private static String link(String html) {
        Matcher m = Pattern.compile("<a[^>]*href=\"([^\"]*)\"").matcher(html);
        return m.find() ? m.group(1) : "";
    }
}
