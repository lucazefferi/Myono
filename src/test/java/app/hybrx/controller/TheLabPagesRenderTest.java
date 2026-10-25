package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.LabLine;
import app.hybrx.dto.LabReading;
import app.hybrx.dto.LabReportRow;
import app.hybrx.dto.LabTrendView;
import app.hybrx.model.LabAnalyte;
import app.hybrx.repository.LabRepository;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.LabService;
import app.hybrx.service.LabVisionService;

/**
 * «Le tue analisi» (25/10): le tre pagine - le voci, una voce, un esame - si rendono intere con i messaggi veri, i fogli si
 * aprono dal server, ogni valore porta minimo e massimo, e il modulo del foglio arriva al servizio com'è stato scritto -
 * «14,2» compreso.
 *
 * <p>Rese e non lette: un'espressione sbagliata ferma Thymeleaf a metà pagina con uno stato 200
 * (src/main/resources/templates/CLAUDE.md).
 */
class TheLabPagesRenderTest {

    private static final UUID REPORT = UUID.randomUUID();
    private static final LocalDate DAY = LocalDate.of(2026, 10, 21);

    private static LabReading reading(String key, String name, String value, String unit, String low, String high,
            LocalDate on) {
        return new LabReading(REPORT, on, "Analisi Verona", new LabLine(key, name, new BigDecimal(value), unit,
                low == null ? null : new BigDecimal(low), high == null ? null : new BigDecimal(high)));
    }

    private static LabService.Overview overview(boolean consented) {
        return new LabService.Overview(List.of(
                new LabReportRow(REPORT, "Check-up autunno", DAY, "Analisi Verona", 9, 3),
                new LabReportRow(UUID.randomUUID(), "Ferro dopo la maratona", LocalDate.of(2026, 6, 12), null, 3, 0)),
                consented ? Optional.of(new LabRepository.Consent(Instant.parse("2026-10-21T08:00:00Z"), null))
                        : Optional.empty());
    }

    private static String page(String open, java.util.function.Consumer<org.thymeleaf.context.WebContext> extra) {
        return TheConsentsPageTest.render("labs/index", Set.of("main"), model -> {
            model.setVariable("overview", overview(false));
            model.setVariable("labScanAvailable", true);
            model.setVariable("labToday", "2026-10-25");
            model.setVariable("labMaxPages", LabVisionService.MAX_PAGES);
            model.setVariable("openSheet", open);
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
            extra.accept(model);
        });
    }

    @Test
    @DisplayName("la pagina: le voci con nome, data, valori e quanti fuori, e il foglio di caricamento")
    void thePageRenders() {
        String html = page(null, model -> { });
        assertThat(html.strip()).endsWith("</main>");
        assertThat(html).contains("Le tue analisi").contains("Carica le analisi")
                .contains("href=\"/analisi?carica=true#carica\"")
                .contains("href=\"/analisi/referto/" + REPORT + "\"")
                .contains(">Check-up autunno<").containsPattern("lab-flag\">21/10/2026 · 9 valori · 3 fuori<")
                .contains(">Ferro dopo la maratona<").contains(">12/06/2026 · 3 valori<")
                .as("i valori stanno nella pagina della voce, non qui").doesNotContain("href=\"/analisi/ferritin\"")
                .as("la prima volta, la casella del consenso è nel foglio, e obbligatoria")
                .containsPattern("name=\"consenso\" value=\"true\" required")
                .contains("action=\"/analisi/leggi\"").contains("data-photo-watch")
                .doesNotContain("id=\"controlla\"");
    }

    @Test
    @DisplayName("dato il consenso, la casella non c'è più")
    void theConsentIsAskedOnce() {
        String html = page(null, model -> model.setVariable("overview", overview(true)));
        assertThat(html).doesNotContain("name=\"consenso\"");
    }

    @Test
    @DisplayName("il foglio «Controlla i valori»: aperto, ogni riga con i suoi campi, la X che toglie, il riferimento")
    void theCheckSheetRenders() {
        var sheet = new LabService.Sheet("Analisi del 21/10/2026", "2026-10-21", "Analisi Verona", List.of(
                new LabService.Row("ferritin", "Ferritina", "Ferritina", "28", "ng/mL", "30", "400", false),
                new LabService.Row("", "Emoglobina", "Emoglobina", "14,2", "g/dL", "13,5", "17,5", true)), 2, null);
        String html = page("controlla", model -> {
            model.setVariable("labSheet", sheet);
            model.setVariable("labSaveError", "labs.save.error.value");
        });
        String dialog = html.substring(html.indexOf("id=\"controlla\""));
        assertThat(dialog).contains("open=\"open\"").contains("Letti dalla foto · 2 valori")
                .contains("Controlla i valori").contains("Un valore non è un numero")
                .contains("name=\"reportName\" required value=\"Analisi del 21/10/2026\"")
                .contains("type=\"date\" name=\"takenOn\" required value=\"2026-10-21\" max=\"2026-10-25\"")
                .contains("value=\"Analisi Verona\"")
                .contains("name=\"value\" inputmode=\"decimal\" value=\"14,2\"")
                .containsPattern("name=\"drop\" value=\"1\"[^>]*checked")
                .as("la ferritina sotto al riferimento lo dice").contains("Fuori dal riferimento")
                .contains("Salva le analisi").contains("action=\"/analisi\"");
    }

    @Test
    @DisplayName("la pagina di una voce: il nome con la penna, i valori per gruppo con minimo e massimo, e «Elimina»")
    void theReportPageRenders() {
        var report = new LabService.Report(new LabReportRow(REPORT, "Check-up autunno", DAY, "Analisi Verona", 3, 2),
                List.of(new LabService.Group(LabAnalyte.Category.IRON,
                                List.of(reading("ferritin", "Ferritina", "28", "ng/mL", "30", "400", DAY))),
                        new LabService.Group(LabAnalyte.Category.LIPIDS,
                                List.of(reading("cholesterol", "Colesterolo totale", "212", "mg/dL", null, "200", DAY))),
                        new LabService.Group(LabAnalyte.Category.OTHER,
                                List.of(reading("x-omocisteina", "Omocisteina", "11.2", "µmol/L", null, null, DAY)))));
        String html = TheConsentsPageTest.render("labs/report", Set.of("main"), model -> {
            model.setVariable("report", report);
            model.setVariable("openSheet", "rinomina");
            model.setVariable("labSaved", 3L);
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        });
        assertThat(html.strip()).endsWith("</main>");
        assertThat(html).contains(">Check-up autunno<").contains("21/10/2026 · Analisi Verona")
                .contains("href=\"/analisi/referto/" + REPORT + "?rinomina=true#rinomina\"")
                .contains("Salvati: 3 valori.")
                .contains(">Ferro<").contains(">Grassi nel sangue<").contains(">Altri esami<")
                .as("minimo e massimo, o quello che c'è, prima del giudizio")
                .containsPattern("lab-flag\">Min 30 · Max 400 · basso<")
                .containsPattern("lab-flag\">Max 200 · alto<")
                .contains(">senza riferimento<")
                .contains("href=\"/analisi/ferritin\"")
                .contains("action=\"/analisi/referto/" + REPORT + "/elimina\"").contains("data-confirm=");
        String rename = html.substring(html.indexOf("id=\"rinomina\""));
        assertThat(rename).contains("open=\"open\"").contains("action=\"/analisi/referto/" + REPORT + "/nome\"")
                .contains("name=\"name\" required value=\"Check-up autunno\"");
    }

    @Test
    @DisplayName("la pagina di un esame: la curva con la fascia, il punto fuori, la differenza e i prelievi")
    void theAnalytePageRenders() {
        LabTrendView trend = LabTrendView.of(List.of(
                reading("ferritin", "Ferritina", "28", "ng/mL", "30", "400", DAY),
                reading("ferritin", "Ferritina", "45", "ng/mL", "30", "400", LocalDate.of(2026, 6, 12)),
                reading("ferritin", "Ferritina", "62", "ng/mL", "30", "400", LocalDate.of(2026, 3, 15))));
        String html = TheConsentsPageTest.render("labs/analyte", Set.of("main"), model -> {
            model.setVariable("trend", trend);
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        });
        assertThat(html.strip()).endsWith("</main>");
        assertThat(html).contains("Ferritina").contains("Riferimento del laboratorio: 30–400 ng/mL")
                .contains("class=\"lab-band\"").contains("class=\"lab-band-edge\"")
                .contains("trend-dot is-last is-out").contains("−17").contains("ng/mL, sul prelievo prima")
                .contains("Min 30 · Max 400 · basso")
                .contains("href=\"/analisi/referto/" + REPORT + "\"")
                .doesNotContain("convertiti").doesNotContain("Sulla curva");
    }

    private static LabService.Report autumn() {
        return new LabService.Report(new LabReportRow(REPORT, "Check-up autunno", DAY, "Analisi Verona", 1, 1),
                List.of(new LabService.Group(LabAnalyte.Category.IRON,
                        List.of(reading("ferritin", "Ferritina", "28", "ng/mL", "30", "400", DAY)))));
    }

    /**
     * «+ Integra referto» (25/10, Luca: «inserire a mano o con immagine nuovi referti afferenti allo stesso referto
     * generale»): il comando sotto la data, e il foglio con le due strade.
     */
    @Test
    @DisplayName("la voce ha «+ Integra referto», e il suo foglio legge le foto o porta a scrivere a mano")
    void anEntryCanBeAddedTo() {
        String html = TheConsentsPageTest.render("labs/report", Set.of("main"), model -> {
            model.setVariable("report", autumn());
            model.setVariable("openSheet", "integra");
            model.setVariable("labScanAvailable", true);
            model.setVariable("labMaxPages", LabVisionService.MAX_PAGES);
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        });
        assertThat(html).contains("href=\"/analisi/referto/" + REPORT + "?integra=true#integra\"")
                .contains(">Integra referto<");
        String sheet = html.substring(html.indexOf("id=\"integra\""));
        assertThat(sheet).contains("open=\"open\"").contains("Integra il referto")
                .contains("action=\"/analisi/referto/" + REPORT + "/leggi\"").contains("name=\"photo\"")
                .contains("data-photo-watch").contains("Leggi le foto")
                .contains("href=\"/analisi/referto/" + REPORT + "?amano=true#controlla\"").contains("Scrivi a mano");
    }

    @Test
    @DisplayName("il foglio per aggiungere: niente nome né data, dice cosa sostituisce, e a mano ha «+ Un altro esame»")
    void theAddingSheetRenders() {
        var sheet = new LabService.Sheet("", "", "", List.of(
                new LabService.Row("", "", "Ferritina", "31", "ng/mL", "30", "400", false),
                LabService.Row.empty()), 0, REPORT);
        String html = TheConsentsPageTest.render("labs/report", Set.of("main"), model -> {
            model.setVariable("report", autumn());
            model.setVariable("openSheet", "controlla");
            model.setVariable("labSheet", sheet);
            model.setVariable("labScanAvailable", true);
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        });
        String check = html.substring(html.indexOf("id=\"controlla\""));
        assertThat(check).contains("open=\"open\"").contains("Aggiungi a «Check-up autunno»")
                .contains("action=\"/analisi/referto/" + REPORT + "/integra\"")
                .contains("Un esame che c’è già viene sostituito")
                .as("la ferritina c'è già nella voce").contains("Sostituisce 28 ng/mL")
                .doesNotContain("name=\"reportName\"").doesNotContain("name=\"takenOn\"")
                .contains("formaction=\"/analisi/referto/" + REPORT + "/riga\"").contains("+ Un altro esame");
        assertThat(check.split("name=\"value\"", -1)).as("due righe").hasSize(3);
    }

    /**
     * Il testosterone di giugno in ng/mL e quello di settembre in nmol/L (25/10, Luca: «non li mette assieme in un
     * grafico, perché?»): giugno si converte e va sulla curva, e la sua riga dice il numero del referto e quello
     * convertito. Uno che non si sa convertire resta nell'elenco, con la frase che dice che sta lì.
     */
    @Test
    @DisplayName("due unità: il prelievo convertito sta sulla curva e nell'elenco; quello che non si converte è nell'elenco")
    void anotherUnitIsOnTheCurveAndInTheList() {
        LabTrendView trend = LabTrendView.of(List.of(
                reading("testosterone", "Testosterone", "14.11", "nmol/L", "1.63", "34", LocalDate.of(2026, 9, 29)),
                reading("testosterone", "Testosterone", "3.61", "ng/mL", "2.8", "8", LocalDate.of(2026, 6, 10)),
                reading("testosterone", "Testosterone", "12", "U", null, null, LocalDate.of(2026, 1, 10))));
        String html = TheConsentsPageTest.render("labs/analyte", Set.of("main"), model -> {
            model.setVariable("trend", trend);
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        });
        assertThat(html).as("due punti: la curva c'è").contains("class=\"trend-line\"")
                .contains("convertiti in nmol/L")
                .contains(">10/06/2026<").contains(">3,61<").contains("Sulla curva: 12,52 nmol/L")
                .contains(">10/01/2026<").contains("Unità che non so convertire: fuori dalla curva")
                .contains("1 prelievo in un’unità che non so convertire non è sulla curva: lo trovi qui sotto.");
    }

    @Test
    @DisplayName("«I tuoi consensi»: «Analisi al coach» con il suo interruttore, e il ritiro con la conferma")
    void theConsentsPageHasTheLabs() {
        String given = TheConsentsPageTest.render("user/consents", Set.of("main"), model -> {
            model.setVariable("rows", List.of());
            model.setVariable("back", "/connections#salute");
            model.setVariable("policyVersion", "1.24");
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
            model.setVariable("labConsent", new LabRepository.Consent(Instant.parse("2026-10-21T08:00:00Z"), null));
        });
        assertThat(given).contains("Analisi al coach").contains("Concesso il 21/10/2026")
                .containsPattern("action=\"/analisi/coach\"[\\s\\S]*?name=\"acceso\" value=\"false\"[\\s\\S]*?aria-checked=\"true\"")
                .contains("action=\"/analisi/ritira\"").contains("Ritira il consenso");
        String none = TheConsentsPageTest.render("user/consents", Set.of("main"), model -> {
            model.setVariable("rows", List.of());
            model.setVariable("back", "/connections#salute");
            model.setVariable("policyVersion", "1.24");
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        });
        assertThat(none).contains("Si chiede al primo caricamento").doesNotContain("action=\"/analisi/coach\"")
                .doesNotContain("action=\"/analisi/ritira\"");
    }

    /**
     * Un campo ripetuto con un valore solo, letto come {@code List<String>}, Spring lo spezza sulla virgola: «14,2»
     * diventava «14» e «2», due righe. Il modulo si legge come mappa di elenchi, e arriva intero.
     */
    @Test
    @DisplayName("il modulo del foglio arriva com'è scritto: «14,2» in una riga sola, la riga tolta segnata")
    void theFormArrivesAsWritten() throws Exception {
        LabService labs = mock(LabService.class);
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        UUID athlete = UUID.randomUUID();
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "A", app.hybrx.model.Role.USER));
        CurrentAthlete now = mock(CurrentAthlete.class);
        when(now.now()).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(2026, 10, 25),
                java.time.LocalTime.of(10, 0)));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new LabController(labs, mock(LabVisionService.class),
                mock(PhotoUploadLimit.class), mock(PhotoIntake.class), current, now,
                mock(org.springframework.context.MessageSource.class))).build();
        when(labs.save(any(), any(), any(), any(), any(), any(), any())).thenReturn(new LabService.Saved(REPORT, null));

        mvc.perform(post("/analisi").param("reportName", "Check-up, autunno").param("takenOn", "2026-10-21")
                        .param("lab", "Analisi, Verona")
                        .param("key", "").param("read", "Emoglobina").param("name", "Emoglobina")
                        .param("value", "14,2").param("unit", "g/dL").param("low", "13,5").param("high", "17,5"))
                .andExpect(redirectedUrl("/analisi/referto/" + REPORT));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<LabService.Row>> rows = ArgumentCaptor.forClass(List.class);
        verify(labs).save(eq(athlete), eq("Check-up, autunno"), eq("2026-10-21"), eq("Analisi, Verona"), rows.capture(),
                eq(LocalDate.of(2026, 10, 25)), any());
        assertThat(rows.getValue()).containsExactly(
                new LabService.Row("", "Emoglobina", "Emoglobina", "14,2", "g/dL", "13,5", "17,5", false));
    }
}
