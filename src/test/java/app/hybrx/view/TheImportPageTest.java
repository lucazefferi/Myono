package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.ModelAndView;

import app.hybrx.controller.ImportController;
import app.hybrx.dto.ImportJobView;
import app.hybrx.dto.UploadResult;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.ImportJobService;
import app.hybrx.service.UploadService;
import app.hybrx.util.RateLimiter;

/**
 * <b>{@code /import} è la schermata 26 del mock</b> dove le richieste scritte non dicono altro (taglio
 * 5, 26/09, DECISIONI 2026-09-26 (9)): la testata con il {@code ?} e una riga; l'area grande da
 * toccare, che è l'{@code <label>} del campo dei file, come la carta della foto di {@code /plans/new};
 * la riga che dice che il file si cancella quando l'importazione finisce (<i>«una volta che l'abbiamo letto perché
 * non scartare?»</i>); gli import recenti come righe della casa, con lo stato in coda alla riga piccola.
 *
 * <p>La pagina con il controller vero ({@code MockMvc}, il modello e il flash di un redirect), e
 * l'elenco reso <b>per nome di vista</b>, come lo chiede il polling ({@code
 * fragments/import-jobs :: jobList}): un frammento che si rende a mano non prova che il controller lo
 * possa restituire.
 */
class TheImportPageTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID ACTIVITY = UUID.randomUUID();
    private static final Instant WHEN = Instant.parse("2026-09-25T14:02:00Z");

    private final ImportJobService jobs = mock(ImportJobService.class);
    private final MockMvc mvc;

    TheImportPageTest() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        mvc = MockMvcBuilders.standaloneSetup(new ImportController(mock(UploadService.class), jobs,
                current, mock(RateLimiter.class), 10)).build();
    }

    private static final List<ImportJobView> RECENT = List.of(
            new ImportJobView("corsa_1009.fit", "RUNNING", null, null, WHEN, true),
            new ImportJobView("lungo_1209.fit", "PENDING", null, null, WHEN, true),
            new ImportJobView("rip_2209.fit", "COMPLETED", null, ACTIVITY, WHEN, false),
            new ImportJobView("export<b>.fit", "FAILED", "import.error.damaged", null, WHEN, false));

    /** {@code /import} dopo un redirect con questo flash, reso. */
    private String page(List<ImportJobView> recent, Map<String, Object> flash) throws Exception {
        when(jobs.recentFor(ATHLETE)).thenReturn(recent);
        MockHttpServletRequestBuilder get = MockMvcRequestBuilders.get("/import");
        if (!flash.isEmpty()) {
            get = get.flashAttrs(new HashMap<>(flash));
        }
        ModelAndView view = mvc.perform(get).andReturn().getModelAndView();
        assertThat(view.getViewName()).isEqualTo("importer/index");
        Map<String, Object> model = new HashMap<>(view.getModel());
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        return TemplatePages.main("importer/index", model);
    }

    /** L'elenco come lo manda il polling. */
    private static String polled(List<ImportJobView> recent) {
        Map<String, Object> model = new HashMap<>();
        model.put("jobs", recent);
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        return TemplatePages.view("fragments/import-jobs :: jobList", model);
    }

    @Test
    @DisplayName("la testata ha il ? e una riga, e il numero dei file nella riga")
    void theHeadIsATitleAndOneLine() throws Exception {
        String head = TemplatePages.element(page(List.of(), Map.of()), "<header class=\"page-top\"");
        assertThat(head).contains("<details class=\"explain\">").contains("Importa attività")
                .as("l'apostrofo e il numero: un messaggio con un argomento passa da MessageFormat")
                .contains("Dall&#39;orologio o dal ciclocomputer, fino a 20 file per volta.");
    }

    @Test
    @DisplayName("l'area da toccare e' l'etichetta del campo dei file, e il salva dice che carica")
    void theDropIsTheLabelOfTheField() throws Exception {
        String page = page(List.of(), Map.of());

        String drop = TemplatePages.element(page, "class=\"magic-fill-drop import-drop\"");
        assertThat(drop).startsWith("<label").contains("for=\"files\"")
                .containsPattern("<input type=\"file\" id=\"files\" name=\"files\" accept=\".fit\" multiple required")
                .contains("Scegli i file .FIT");
        String chosen = TemplatePages.element(page, "class=\"magic-fill-chosen\"");
        assertThat(chosen).as("il conto dei file scelti, con la parola della pagina")
                .contains("hidden").contains("data-many=\"{0} file scelti\"")
                .as("lo script sostituisce {0} e basta: una formula con choice uscirebbe com'e'")
                .doesNotContain("choice");
        String save = TemplatePages.element(page, "data-sheet-save");
        assertThat(save).startsWith("<button").contains("btn btn-primary")
                .contains("data-saving-label=\"Caricamento…\"").contains("Carica");
        assertThat(TemplatePages.element(page, "class=\"import-kept\""))
                .contains("Si leggono anche se esci dalla pagina, e ogni file si cancella quando l&#39;importazione finisce.");
        assertThat(page).as("nessun avviso di successo che nessuno mette").doesNotContain("alert-success");
    }

    @Test
    @DisplayName("un caricamento respinto si porta in vista, e i risultati per file restano")
    void aRefusalIsBroughtIntoView() throws Exception {
        String refused = page(List.of(), Map.of("errorKey", "import.upload.too-many"));
        assertThat(refused).containsPattern("<div class=\"alert alert-error\" data-arrive-here[^>]*>Troppi file");

        String results = page(List.of(), Map.of("results", List.of(UploadResult.queued("a.fit"),
                UploadResult.duplicate("b.fit"))));
        assertThat(TemplatePages.element(results, "class=\"upload-results\""))
                .contains("a.fit").contains("In coda").contains("b.fit").contains("Già importato");
    }

    @Test
    @DisplayName("gli import recenti sono righe: lo stato in coda, l'attivita' a un tocco, l'errore sotto")
    void theJobsAreRows() throws Exception {
        for (String html : new String[] {page(RECENT, Map.of()), polled(RECENT)}) {
            List<String> rows = rows(html);
            assertThat(rows).hasSize(4);

            assertThat(rows.get(0)).contains("record-ico").contains("corsa_1009.fit")
                    .contains("job-state job-state-running").contains("In elaborazione")
                    .contains("25/09/2026 16:02");
            assertThat(rows.get(1)).contains("job-state job-state-pending").contains("In coda");

            String done = rows.get(2);
            assertThat(done).as("un import con l'attivita' e' un collegamento, con «Vedi attività» in coda")
                    .containsPattern("<a class=\"record-open\" href=\"/activities/" + ACTIVITY + "\"")
                    .contains("Vedi attività");
            assertThat(rows.get(0)).as("uno senza, no").doesNotContain("<a ")
                    .contains("<div class=\"record-open\"");

            String failed = rows.get(3);
            assertThat(failed).contains("job-state job-state-failed").contains("Non riuscita")
                    .contains("<p class=\"job-error\">Il file è danneggiato")
                    .as("il nome viene da chi carica: escapato")
                    .contains("export&lt;b&gt;.fit").doesNotContain("export<b>");
        }
    }

    @Test
    @DisplayName("l'elenco chiede ogni 3 secondi solo finche' un import e' in corso")
    void itPollsOnlyWhileSomethingRuns() {
        String running = TemplatePages.element(polled(RECENT), "id=\"jobs\"");
        assertThat(running.substring(0, running.indexOf('>')))
                .contains("hx-get=\"/import/jobs-fragment\"").contains("hx-trigger=\"every 3s\"")
                .contains("hx-swap=\"outerHTML\"");
        String quiet = TemplatePages.element(polled(RECENT.subList(2, 4)), "id=\"jobs\"");
        assertThat(quiet.substring(0, quiet.indexOf('>'))).isNotEmpty().doesNotContain("hx-trigger");
    }

    private static List<String> rows(String html) {
        List<String> rows = new java.util.ArrayList<>();
        Matcher m = Pattern.compile("<li class=\"record-tile job-row\"").matcher(html);
        while (m.find()) {
            rows.add(TemplatePages.whole(html, m.start()));
        }
        return rows;
    }
}
