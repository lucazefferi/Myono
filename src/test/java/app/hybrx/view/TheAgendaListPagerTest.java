package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlannedSessionView;

/**
 * Il pager di «Fuori da questa settimana», reso davvero (Luca, 28/09: <i>«paginazione di 10 elementi per
 * volta»</i>). Il taglio lo fa il controller ({@code TheAgendaListIsPagedTest}); qui c'e' quello che la pagina
 * ne fa: le frecce giuste in ogni pagina, gli indirizzi che portano la settimana e il mese che si guardano
 * (sfogliare l'elenco non deve riportare a oggi), l'ancora, e il conto scritto per intero.
 */
class TheAgendaListPagerTest {

    private static List<PlannedSessionView> rows(int n) {
        return IntStream.range(0, n).mapToObj(i -> AgendaPages.corsa(AgendaPages.LUNEDI.plusDays(7 + i))).toList();
    }

    private static String outside(int page, int lastPage, int total, String back, String forward) {
        String all = AgendaPages.planned(model -> {
            model.put("planned", rows(Math.min(10, total - page * 10)));
            model.put("plannedTotal", total);
            model.put("plannedPage", page);
            model.put("plannedLastPage", lastPage);
            model.put("plannedBack", back);
            model.put("plannedForward", forward);
        });
        return AgendaPages.element(all, "<section class=\"card agenda-outside\"");
    }

    private static String pager(String section) {
        return AgendaPages.element(section, "<nav class=\"history-pager\"");
    }

    private static List<String> hrefs(String pager) {
        Matcher found = Pattern.compile("href=\"([^\"]*)\"").matcher(pager);
        List<String> all = new java.util.ArrayList<>();
        while (found.find()) {
            all.add(found.group(1).replace("&amp;", "&"));
        }
        return all;
    }

    @Test
    @DisplayName("prima pagina: solo «Successivi» e il conto")
    void theFirstPage() {
        String section = outside(0, 2, 25, null, "/planned?pagina=1#fuori");
        assertThat(section).doesNotContainPattern("(?s)(<li class=\"record-tile agenda-row\".*){11}");
        String pager = pager(section);
        assertThat(pager).contains("25 sedute").contains("Successivi").doesNotContain("Precedenti");
        assertThat(hrefs(pager)).containsExactly("/planned?pagina=1#fuori");
    }

    @Test
    @DisplayName("una pagina di mezzo ha tutte e due le frecce, con gli indirizzi che il controller scrive")
    void theMiddlePage() {
        assertThat(hrefs(pager(outside(1, 2, 25, "/planned#fuori", "/planned?pagina=2#fuori"))))
                .containsExactly("/planned#fuori", "/planned?pagina=2#fuori");
    }

    @Test
    @DisplayName("l'ultima pagina ha solo «Precedenti»")
    void theLastPage() {
        String pager = pager(outside(2, 2, 25, "/planned?pagina=1#fuori", null));
        assertThat(pager).contains("Precedenti").doesNotContain("Successivi");
    }

    @Test
    @DisplayName("dieci righe o meno: niente pager")
    void noPagerForOnePage() {
        assertThat(outside(0, 0, 10, null, null)).doesNotContain("history-pager").doesNotContain("Successivi");
    }

    @Test
    @DisplayName("il conto concorda: una seduta, non «1 sedute»")
    void theCountAgrees() {
        assertThat(pager(outside(0, 1, 11, null, "/planned?pagina=1#fuori"))).contains("11 sedute");
        String one = AgendaPages.planned(model -> {
            model.put("planned", rows(1));
            model.put("plannedTotal", 1);
            model.put("plannedPage", 0);
            model.put("plannedLastPage", 1);
            model.put("plannedForward", "/planned?pagina=1#fuori");
        });
        assertThat(one).contains("1 seduta").doesNotContain("1 sedute");
    }
}
