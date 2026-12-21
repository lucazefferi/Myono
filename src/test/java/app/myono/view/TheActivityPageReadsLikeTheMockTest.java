package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivityDetail;

/**
 * <b>La pagina di un'attività è la schermata 12 e 13 del mock, dove le richieste scritte non dicono
 * altro</b> (taglio 5, 26/09, DECISIONI 2026-09-26 (9)): la testata con l'occhiello - la disciplina e la
 * data - e il nome dell'attività come titolo; le caselle di oggi, le stesse della carta dell'ultima
 * seduta sulla home; il tempo effettivo in vista; i grafici e i lap identici; «Elimina attività» in fondo,
 * in vista, quieto, con la conferma.
 *
 * <p><b>Il titolo è il nome</b> perché lo storico taglia il nome con i puntini, e un nome tagliato si
 * può solo se aprendo si legge intero (<i>«le card devono avere tutte la stessa altezza, se titolo
 * troppo lungo … il nome lo vedi in visualizza»</i>): prima il titolo era la disciplina, «Corsa», e
 * «Corsa facile» non si leggeva da nessuna parte. Reso con il controller vero ({@link ActivityPages}).
 */
class TheActivityPageReadsLikeTheMockTest {

    private static String page(ActivityDetail activity) {
        return ActivityPages.render(new ActivityPages.Server().open(activity, Map.of()));
    }

    @Test
    @DisplayName("l'occhiello dice la disciplina e la data, e il titolo e' il nome dell'attivita'")
    void theHeadNamesTheActivity() {
        String head = TemplatePages.element(page(ActivityPages.corsa()), "<header class=\"page-top\"");
        assertThat(head).contains("<p class=\"eyebrow\">Corsa · 24/09/2026 09:10</p>")
                .contains("<h1 class=\"page-title\">Corsa facile</h1>");

        assertThat(TemplatePages.element(page(ActivityPages.senzaTitolo()), "<header class=\"page-top\""))
                .as("senza un titolo, la disciplina, come la riga dello storico")
                .contains("<h1 class=\"page-title\">Corsa</h1>");
        assertThat(page(ActivityPages.corsa())).as("la testata di prima non c'e' piu'")
                .doesNotContain("detail-head");
    }

    /**
     * <b>Il record si legge aprendo l'allenamento</b> (verifica delle regole, M1): tre posti lo dicevano,
     * e la pagina non lo mostrava da nessuna parte. Una riga sotto il titolo, la coppa con la parola e
     * la frase intera; niente su un'attivita' che non e' un record.
     */
    @Test
    @DisplayName("un record si legge sotto il titolo, con la coppa e la frase; senza record niente")
    void aRecordIsReadUnderTheTitle() {
        String head = TemplatePages.element(page(ActivityPages.record("10k")), "<header class=\"page-top\"");
        String line = TemplatePages.element(head, "class=\"activity-record\"");
        assertThat(line).as("la coppa con la parola: «mai la coppa da sola»").contains("<svg")
                .contains("Record").contains("I tuoi 10 km più veloci");
        assertThat(head.indexOf("activity-record")).as("sotto il titolo").isGreaterThan(head.indexOf("page-title"));

        assertThat(page(ActivityPages.corsa())).doesNotContain("activity-record");
    }

    @Test
    @DisplayName("le caselle sono quelle di oggi, in una carta, e la durata non si ripete")
    void theFiguresAreTodaysTiles() {
        String run = page(ActivityPages.corsa());
        String grid = TemplatePages.element(run, "class=\"metric-grid\"");
        assertThat(grid).as("le caselle della home, una definizione sola").contains("8,00 km")
                .contains("49:00").contains("6:08 /km").contains("152 bpm");
        assertThat(run.lastIndexOf("<div class=\"card\"", run.indexOf("class=\"metric-grid\"")))
                .as("dentro a una carta").isPositive();

        String gym = TemplatePages.element(page(ActivityPages.palestra()), "class=\"metric-grid\"");
        assertThat(count(gym, "50:00")).as("la durata della palestra una volta, fra le caselle").isEqualTo(1);
        assertThat(gym).doesNotContain(" km").contains("128 bpm");
    }

    @Test
    @DisplayName("il tempo effettivo resta in vista, i grafici e i lap restano quelli di prima")
    void theTimeTheChartsAndTheLapsStay() {
        ActivityPages.Server server = new ActivityPages.Server();
        ActivityDetail run = ActivityPages.corsa();
        String page = ActivityPages.render(server.open(run, Map.of(), true, ActivityPages.treLap()));

        String time = TemplatePages.element(page, "class=\"card effective-time\"");
        assertThat(time).contains("id=\"tempo\"").contains("Salva il tempo");
        assertThat(page.substring(0, page.indexOf("class=\"card effective-time\"")))
                .as("fuori da ogni piega").doesNotContain("<details");
        // 21/12, Luca: «spostalo sotto alla fine» - below the charts and the upload, above «Elimina attività».
        assertThat(page.indexOf("class=\"card effective-time\""))
                .as("in fondo, sotto i grafici e il caricamento").isGreaterThan(page.indexOf("id=\"charts\""))
                .isGreaterThan(page.indexOf("id=\"dati\"")).isLessThan(page.indexOf("/delete\""));

        String charts = TemplatePages.element(page, "id=\"charts\"");
        assertThat(charts).contains("data-activity-id=\"" + run.id() + "\"")
                .contains("data-chart-src=\"/vendor/chart.min.js\"");
        int from = 0;
        for (String canvas : List.of("chart-hr", "chart-pace", "chart-power", "chart-cadence", "chart-altitude")) {
            int at = charts.indexOf("id=\"" + canvas + "\"");
            assertThat(at).as("la tela %s, nell'ordine di prima", canvas).isGreaterThan(from);
            from = at;
        }
        String laps = TemplatePages.element(page, "class=\"card lap-card\"");
        assertThat(laps).contains("<th scope=\"col\">Lap</th>").contains("Passo medio")
                .contains("<tfoot>").contains("Totale");
    }

    @Test
    @DisplayName("un'attività scritta a mano si chiama con il suo titolo")
    void aManualActivityIsItsTitle() {
        assertThat(page(ActivityPages.altro())).contains("<h1 class=\"page-title\">Padel</h1>");
    }

    /**
     * «Elimina attività» in fondo, in vista e quieto, come «Elimina» della seduta finita (4b): era un
     * bottone rosso pieno dentro a una carta sua. Il mock lo mette nel {@code ⋯}, che non entra (il
     * default del piano); la conferma è quella di sempre.
     */
    @Test
    @DisplayName("«Elimina attivita'» in fondo alla pagina, fuori da una carta, quieto e con la conferma")
    void deleteIsAtTheFootQuietly() {
        String page = page(ActivityPages.corsa());
        String form = TemplatePages.element(page, "/delete\"");
        assertThat(form).startsWith("<form").contains("data-confirm=")
                .contains("<button class=\"btn btn-quiet\" type=\"submit\">Elimina attività</button>");
        String before = page.substring(page.indexOf("<main"), page.indexOf(form));
        assertThat(depth(before)).as("figlio di <main>, non dentro a una carta").isZero();
        assertThat(page.substring(page.indexOf(form) + form.length()))
                .as("e dopo non c'e' piu' niente").doesNotContain("<section").doesNotContain("class=\"card");
    }

    /** Quante scatole restano aperte nel pezzo di pagina dopo {@code <main>}. */
    private static int depth(String html) {
        return count(html, "<div") + count(html, "<section") + count(html, "<header")
                - count(html, "</div>") - count(html, "</section>") - count(html, "</header>");
    }

    private static int count(String text, String needle) {
        int n = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + 1)) {
            n++;
        }
        return n;
    }
}
