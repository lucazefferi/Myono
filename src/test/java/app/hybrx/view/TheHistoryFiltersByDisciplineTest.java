package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.HistoryRow;
import app.hybrx.model.SportType;

/**
 * <b>Lo storico ha le pastiglie delle discipline in alto, come «Scegli la scheda»</b> (24/10, Luca, con la cattura
 * dello storico: <i>«Migliora questa interfaccia, deve essere come la pagina schede, quindi pillole in alto per
 * filtrare»</i>). Collegamenti a {@code ?sport=}, con il numero di ognuna; la scelta resta accesa sfogliando e
 * cancellando, perche' il pager e la X la portano con se'. Resa con il controller vero ({@link HistoryPages}).
 */
class TheHistoryFiltersByDisciplineTest {

    private static final Map<SportType, Long> COUNTS = Map.of(SportType.STRENGTH, 30L, SportType.RUNNING, 12L);

    @Test
    @DisplayName("«Tutti» e una pastiglia per disciplina, con il numero, sopra all'elenco; «Tutti» accesa")
    void thePills() {
        String page = HistoryPages.render(new HistoryPages.Server().list(0, COUNTS, HistoryPages.giulia(), Map.of()));
        String pills = TemplatePages.element(page, "class=\"programme-kinds sport-chips history-chips\"");
        assertThat(pills).contains("aria-label=\"Discipline\"");
        int all = pills.indexOf("href=\"/sessions\""), gym = pills.indexOf("href=\"/sessions?sport=STRENGTH\""),
                run = pills.indexOf("href=\"/sessions?sport=RUNNING\"");
        assertThat(all).isPositive().isLessThan(gym);
        assertThat(gym).isLessThan(run);
        assertThat(TemplatePages.element(pills, "href=\"/sessions\"")).contains(">Tutti<").contains(">42<")
                .contains("aria-current=\"page\"");
        assertThat(TemplatePages.element(pills, "href=\"/sessions?sport=RUNNING\"")).contains(">Corsa<")
                .contains(">12<").contains("<svg").doesNotContain("aria-current");
        assertThat(pills).doesNotContain("SWIMMING");
        assertThat(page.indexOf("sport-chips")).as("sopra all'elenco").isLessThan(page.indexOf("class=\"record-list\""));
        assertThat(page).as("dentro alla regione che la X ridisegna")
                .containsPattern("id=\"workout-history\"[^>]*>\\s*<nav class=\"programme-kinds sport-chips");
    }

    @Test
    @DisplayName("una disciplina scelta: la sua pastiglia accesa, il pager e la X la portano con se'")
    void oneDisciplineStaysChosen() {
        List<HistoryRow> rows = List.of(
                HistoryPages.palestra("Gambe", Instant.parse("2026-10-20T16:00:00Z"), 12, 12));
        String page = HistoryPages.render(new HistoryPages.Server().list(1, COUNTS, rows, Map.of(), "sport", "STRENGTH"));
        String pills = TemplatePages.element(page, "class=\"programme-kinds sport-chips history-chips\"");
        assertThat(TemplatePages.element(pills, "href=\"/sessions?sport=STRENGTH\"")).contains("aria-current=\"page\"");
        assertThat(TemplatePages.element(pills, "href=\"/sessions\"")).doesNotContain("aria-current");

        String pager = TemplatePages.element(page, "class=\"history-pager\"");
        assertThat(pager).as("30 di palestra, la pagina 2 di 3").contains("30 allenamenti in totale")
                .contains("href=\"/sessions?page=0&amp;sport=STRENGTH\"")
                .contains("href=\"/sessions?page=2&amp;sport=STRENGTH\"");
        assertThat(page).contains("action=\"/sessions/" + rows.get(0).id() + "/delete?page=1&amp;sport=STRENGTH\"")
                .contains("hx-post=\"/sessions/" + rows.get(0).id() + "/delete?page=1&amp;sport=STRENGTH\"");
    }

    @Test
    @DisplayName("con una disciplina sola niente pastiglie, e gli indirizzi senza ?sport=")
    void oneDisciplineHasNoRow() {
        List<HistoryRow> rows = List.of(
                HistoryPages.palestra("Gambe", Instant.parse("2026-10-20T16:00:00Z"), 12, 12));
        String page = HistoryPages.render(new HistoryPages.Server().list(0, 25, rows, Map.of()));
        assertThat(page).doesNotContain("sport-chips").doesNotContain("?sport=").doesNotContain("&amp;sport=");
    }
}
