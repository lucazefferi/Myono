package app.myono.view;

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
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.ModelAndView;

import app.myono.controller.ImportController;
import app.myono.dto.ImportJobView;
import app.myono.dto.UploadResult;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ImportJobService;
import app.myono.service.UploadService;
import app.myono.util.RateLimiter;

/**
 * <b>{@code /import} è la schermata 26 del mock</b> dove le richieste scritte non dicono altro (taglio
 * 5, 26/09, DECISIONI 2026-09-26 (9)): la testata con il {@code ?} e una riga; l'area grande da
 * toccare, che è l'{@code <label>} del campo dei file, come la carta della foto di {@code /plans/new};
 * la riga che dice che il file si cancella quando l'importazione finisce (<i>«una volta che l'abbiamo letto perché
 * non scartare?»</i>); gli import recenti come righe della casa, con lo stato in coda alla riga piccola.
 *
 * <p>La pagina con il controller vero ({@code MockMvc}, il modello e il flash di un redirect), e
 * l'elenco <b>chiesto per HTTP a {@code /import/jobs-fragment}, come lo chiede il polling, e reso con il
 * nome di vista che il controller restituisce</b>: un frammento che si rende a mano non prova che il
 * controller lo possa restituire. Fino alla verifica delle prove del 26/09 il nome lo scriveva la prova,
 * e un controller che restituiva {@code jobsList} restava verde mentre il polling rimandava un errore ogni
 * tre secondi.
 */
class TheImportPageTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID ACTIVITY = UUID.randomUUID();
    private static final Instant WHEN = Instant.parse("2026-09-25T14:02:00Z");
    private static final Instant WORKOUT = Instant.parse("2026-09-22T16:30:00Z");

    private final ImportJobService jobs = mock(ImportJobService.class);
    private final MockMvc mvc;

    TheImportPageTest() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        mvc = MockMvcBuilders.standaloneSetup(new ImportController(mock(UploadService.class), jobs,
                current, mock(RateLimiter.class), 10, mock(app.myono.service.ActivityService.class))).build();
    }

    private static final List<ImportJobView> RECENT = List.of(
            new ImportJobView("corsa_1009.fit", "RUNNING", null, null, WHEN, null, true),
            new ImportJobView("lungo_1209.fit", "PENDING", null, null, WHEN, null, true),
            new ImportJobView("rip_2209.fit", "COMPLETED", null, ACTIVITY, WHEN, WORKOUT, false),
            new ImportJobView("export<b>.fit", "FAILED", "import.error.damaged", null, WHEN, null, false));

    /** {@code /import} dopo un redirect con questo flash, reso. */
    private String page(List<ImportJobView> recent, Map<String, Object> flash) throws Exception {
        when(jobs.recentFor(ATHLETE)).thenReturn(recent);
        AbstractMockHttpServletRequestBuilder<?> get = MockMvcRequestBuilders.get("/import");
        if (!flash.isEmpty()) {
            get = get.flashAttrs(new HashMap<>(flash));
        }
        ModelAndView view = mvc.perform(get).andReturn().getModelAndView();
        assertThat(view.getViewName()).isEqualTo("importer/index");
        Map<String, Object> model = new HashMap<>(view.getModel());
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        return TemplatePages.main("importer/index", model);
    }

    /** L'elenco come lo manda il polling: chiesto al controller, e reso con il nome che restituisce. */
    private String polled(List<ImportJobView> recent) throws Exception {
        when(jobs.recentFor(ATHLETE)).thenReturn(recent);
        ModelAndView view = mvc.perform(MockMvcRequestBuilders.get("/import/jobs-fragment")).andReturn()
                .getModelAndView();
        Map<String, Object> model = new HashMap<>(view.getModel());
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        return TemplatePages.view(view.getViewName(), model);
    }

    @Test
    @DisplayName("la testata ha il ? e una riga, e il numero dei file nella riga")
    void theHeadIsATitleAndOneLine() throws Exception {
        String head = TemplatePages.element(page(List.of(), Map.of()), "<header class=\"page-top\"");
        assertThat(head).contains("<details class=\"explain\">").contains("Importa attività")
                .as("il numero: un messaggio con un argomento passa da MessageFormat (l'apostrofo, che andava raddoppiato, se ne e' andato"
                        + " con «dall'orologio» il 30/09)")
                .contains("Dal dispositivo indossabile o dal ciclocomputer, fino a 20 file per volta.");
    }

    /**
     * <b>Il «?» della testata prende il dito</b> (verifica nel browser, D3): fuori dalla carta il riassunto
     * era alto 33, sotto i 44 di ogni altro {@code details.explain} dell'app - la regola che lo alza stava
     * solo su quelli dentro a una carta. Chi vince per il riassunto vero, dentro la testata.
     */
    @Test
    @DisplayName("il «?» della testata e' alto 44, come ogni spiegazione dell'app")
    void theQuestionMarkTakesAFinger() throws Exception {
        Cascade css = Cascade.app();
        List<Cascade.El> summary = Cascade.chain("html", "body", "main.app-shell", "header.page-top",
                "details.explain", "summary");
        for (Cascade.Context context : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(Cascade.px(css.winner(summary, "min-height", context))).as("alto almeno 44")
                    .isNotNull().isGreaterThanOrEqualTo(44);
        }
        assertThat(TemplatePages.element(page(List.of(), Map.of()), "<header class=\"page-top\""))
                .as("ed e' proprio quella la forma della testata")
                .containsPattern("<details class=\"explain\">\\s*<summary>");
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
    @DisplayName("un caricamento respinto si porta in vista")
    void aRefusalIsBroughtIntoView() throws Exception {
        String refused = page(List.of(), Map.of("errorKey", "import.upload.too-many"));
        assertThat(refused).containsPattern("<div class=\"alert alert-error\" data-arrive-here[^>]*>Troppi file");
    }

    /**
     * <b>L'esito di ogni file non resta indietro rispetto all'elenco sotto</b> (verifica nel browser, D4).
     * In cima restava «IN CODA», a pastiglia, per un file che sotto era già «NON RIUSCITA» o «VEDI
     * ATTIVITÀ»: lo stato di un job scritto una volta sola, al caricamento, mentre il suo stato vero
     * cambia sotto. E il doppione era la pastiglia rossa del disegno di prima, mentre la riga sopra dice
     * che ricaricare è innocuo. Ora la riga dice quello che è successo al caricamento, e non cambia:
     * «Caricato» (lo stato vero è negli import recenti), «Già importato» quieto, e un file respinto «Non
     * caricato» con il perché sotto, come l'errore di un import. Nel colore e nella forma della riga dello
     * stato, niente pastiglie.
     */
    @Test
    @DisplayName("gli esiti del caricamento dicono cosa e' successo al caricamento, come la riga dello stato")
    void theOutcomesSayWhatTheUploadDid() throws Exception {
        String results = TemplatePages.element(page(List.of(), Map.of("results", List.of(UploadResult.queued("a.fit"),
                UploadResult.duplicate("b.fit"), UploadResult.overTheDailyLimit("c.fit")))), "class=\"upload-results\"");

        assertThat(results).as("nessuno stato di un job che sotto cambia, e nessuna pastiglia")
                .doesNotContain("In coda").doesNotContain("badge");
        assertThat(results).containsPattern("a\\.fit</span>\\s*<span class=\"upload-outcome upload-outcome-queued\">Caricato</span>")
                .containsPattern("b\\.fit</span>\\s*<span class=\"upload-outcome upload-outcome-duplicate\">Già importato</span>")
                .containsPattern("c\\.fit</span>\\s*<span class=\"upload-outcome upload-outcome-rejected\">Non caricato</span>")
                .contains("<p class=\"upload-reason\">Hai caricato il massimo di file per oggi");
        assertThat(results.indexOf("upload-reason")).as("il perche' sotto al suo file").isGreaterThan(results.indexOf("c.fit"));

        Cascade css = Cascade.app();
        List<Cascade.El> list = Cascade.chain("html", "body", "main.app-shell", "ul.upload-results", "li");
        for (String[] outcome : new String[][] {{"queued", "var(--ink-2)"}, {"duplicate", "var(--mut)"},
                {"rejected", "var(--danger-ink)"}}) {
            List<Cascade.El> state = new java.util.ArrayList<>(list);
            state.add(Cascade.El.of("span.upload-outcome.upload-outcome-" + outcome[0]));
            assertThat(css.winner(state, "color", Cascade.Context.PHONE).value()).as(outcome[0])
                    .isEqualTo(outcome[1]);
            assertThat(css.winner(state, "text-transform", Cascade.Context.PHONE).value())
                    .as("%s: il maiuscolo condensato della riga dello stato", outcome[0]).isEqualTo("uppercase");
        }
    }

    @Test
    @DisplayName("gli import recenti sono righe: lo stato in coda, l'attivita' a un tocco, l'errore sotto")
    void theJobsAreRows() throws Exception {
        for (String html : new String[] {page(RECENT, Map.of()), polled(RECENT)}) {
            List<String> rows = rows(html);
            assertThat(rows).hasSize(4);

            assertThat(rows.get(0)).contains("record-ico").contains("corsa_1009.fit")
                    .contains("job-state job-state-running").contains("In elaborazione")
                    .contains("Caricato 25/09/2026 16:02");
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

    /**
     * <b>Sotto al nome, la data dell'allenamento oltre a quella del caricamento</b> (Luca, 04/10: <i>«sotto la
     * card del file fit devi mettere oltre la data caricamento anche data allenamento»</i>). Caricando un
     * anno di storia a lotti il giorno del caricamento e' lo stesso per tutti, e quello che distingue un file
     * dall'altro e' il giorno in cui si e' corso. Le due date hanno ciascuna la sua parola, perche' due date
     * nude una sotto l'altra non dicono quale e' quale - corta, «Allenamento» e «Caricato» senza «del» e
     * «il», perche' con l'articolo a 360 l'ora andava a capo da sola. L'allenamento sopra, il caricamento
     * sotto con lo stato in coda, cosi' lo stato resta sull'ultima riga anche quando l'import finisce e
     * la riga dell'allenamento compare. Un import senza attivita' (in coda, in corso, non riuscito) non ha un
     * allenamento da datare, e non scrive la riga. Le ore nel fuso dell'atleta, come ogni ora della pagina.
     */
    @Test
    @DisplayName("un import con l'attivita' dice il giorno dell'allenamento sopra quello del caricamento")
    void theWorkoutDateSitsAboveTheUploadDate() throws Exception {
        for (String html : new String[] {page(RECENT, Map.of()), polled(RECENT)}) {
            List<String> rows = rows(html);

            String done = rows.get(2);
            assertThat(done).contains("Allenamento 22/09/2026 18:30").contains("Caricato 25/09/2026 16:02");
            assertThat(done.indexOf("Allenamento ")).as("l'allenamento sopra, il caricamento sotto")
                    .isLessThan(done.indexOf("Caricato "));
            assertThat(done.indexOf("Vedi attività")).as("lo stato in coda alla riga del caricamento")
                    .isGreaterThan(done.indexOf("Caricato "));

            for (int other : new int[] {0, 1, 3}) {
                assertThat(rows.get(other)).as("senza attivita' non c'e' un allenamento da datare")
                        .doesNotContain("Allenamento").contains("Caricato 25/09/2026 16:02");
            }
        }
    }

    /**
     * <b>Una riga {@code DUPLICATE} di prima si legge nel suo colore</b> (verifica delle regole, M3). Oggi
     * nessuno scrive quello stato - un doppione non fa nascere un job - ma righe vecchie possono esserci
     * finché il conteggio di S-162 J12 non è fatto, e la riga prendeva {@code job-state-duplicate}, una
     * classe senza regola: lo stato usciva nel colore del testo.
     */
    @Test
    @DisplayName("una riga DUPLICATE di prima dice «Duplicato», quieta")
    void anOldDuplicateRowIsQuiet() throws Exception {
        String row = rows(page(List.of(new ImportJobView("vecchio.fit", "DUPLICATE", null, null, WHEN, null, false)),
                Map.of())).get(0);
        assertThat(row).contains("job-state job-state-duplicate").contains("Duplicato");
        List<Cascade.El> state = Cascade.chain("html", "body", "main.app-shell", "div.card", "div#jobs",
                "ul.record-list", "li.record-tile.job-row", "div.record-open", "span.record-head",
                "span.record-sub.job-line", "span.job-state.job-state-duplicate");
        assertThat(Cascade.app().winner(state, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--mut2)");
    }

    @Test
    @DisplayName("l'elenco chiede ogni 3 secondi solo finche' un import e' in corso")
    void itPollsOnlyWhileSomethingRuns() throws Exception {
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
