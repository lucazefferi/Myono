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
 * «Le tue analisi» (25/10): le due pagine si rendono intere con i messaggi veri, i tre fogli si aprono dal server, e il
 * modulo del foglio arriva al servizio com'è stato scritto - «14,2» compreso.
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
                new LabService.Group(LabAnalyte.Category.IRON,
                        List.of(reading("ferritin", "Ferritina", "28", "ng/mL", "30", "400", DAY))),
                new LabService.Group(LabAnalyte.Category.BLOOD_COUNT,
                        List.of(reading("hemoglobin", "Emoglobina", "14.2", "g/dL", "13.5", "17.5", DAY)))),
                List.of(new LabReportRow(REPORT, DAY, "Analisi Verona", 2)),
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
    @DisplayName("la pagina: i gruppi, il valore fuori nel colore dell'avviso, i referti, e il foglio di caricamento")
    void thePageRenders() {
        String html = page(null, model -> { });
        assertThat(html.strip()).endsWith("</main>");
        assertThat(html).contains("Le tue analisi").contains("Carica le analisi")
                .contains("href=\"/analisi?carica=true#carica\"")
                .contains(">Ferro<").contains(">Emocromo<")
                .contains("href=\"/analisi/ferritin\"")
                .containsPattern("lab-flag\">21/10/2026 · basso<")
                .containsPattern("lab-value is-out\">28<small>ng/mL</small>")
                .contains("21/10/2026 · nei limiti").contains(">14,2<")
                .contains("Prelievo del 21/10/2026").contains("2 valori · Analisi Verona")
                .as("la prima volta, la casella del consenso è nel foglio, e obbligatoria")
                .containsPattern("name=\"consenso\" value=\"true\" required")
                .contains("action=\"/analisi/leggi\"").contains("data-photo-watch")
                .doesNotContain("id=\"controlla\"").doesNotContain("id=\"referto\"");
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
        var sheet = new LabService.Sheet("2026-10-21", "Analisi Verona", List.of(
                new LabService.Row("ferritin", "Ferritina", "Ferritina", "28", "ng/mL", "30", "400", false),
                new LabService.Row("", "Emoglobina", "Emoglobina", "14,2", "g/dL", "13,5", "17,5", true)), 2);
        String html = page("controlla", model -> {
            model.setVariable("labSheet", sheet);
            model.setVariable("labSaveError", "labs.save.error.value");
        });
        String dialog = html.substring(html.indexOf("id=\"controlla\""));
        assertThat(dialog).contains("open=\"open\"").contains("Letti dalla foto · 2 valori")
                .contains("Controlla i valori").contains("Un valore non è un numero")
                .contains("type=\"date\" name=\"takenOn\" required value=\"2026-10-21\" max=\"2026-10-25\"")
                .contains("value=\"Analisi Verona\"")
                .contains("name=\"value\" inputmode=\"decimal\" value=\"14,2\"")
                .containsPattern("name=\"drop\" value=\"1\"[^>]*checked")
                .as("la ferritina sotto al riferimento lo dice").contains("Fuori dal riferimento")
                .contains("Salva le analisi").contains("action=\"/analisi\"");
    }

    @Test
    @DisplayName("il foglio di un referto: i valori con il riferimento, e «Elimina il referto» con la conferma")
    void theReportSheetRenders() {
        String html = page("referto", model -> model.setVariable("labReport", List.of(
                reading("ferritin", "Ferritina", "28", "ng/mL", "30", "400", DAY))));
        String dialog = html.substring(html.indexOf("id=\"referto\""));
        assertThat(dialog).contains("open=\"open\"").contains("Prelievo del 21/10/2026")
                .contains("Rif. 30–400 · basso")
                .contains("action=\"/analisi/referto/" + REPORT + "/elimina\"").contains("data-confirm=");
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
                .contains("href=\"/analisi?referto=" + REPORT + "#referto\"");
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
                mock(PhotoUploadLimit.class), mock(PhotoIntake.class), current, now)).build();

        mvc.perform(post("/analisi").param("takenOn", "2026-10-21").param("lab", "Analisi, Verona")
                        .param("key", "").param("read", "Emoglobina").param("name", "Emoglobina")
                        .param("value", "14,2").param("unit", "g/dL").param("low", "13,5").param("high", "17,5"))
                .andExpect(redirectedUrl("/analisi"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<LabService.Row>> rows = ArgumentCaptor.forClass(List.class);
        verify(labs).save(eq(athlete), eq("2026-10-21"), eq("Analisi, Verona"), rows.capture(), eq(LocalDate.of(2026, 10, 25)),
                any());
        assertThat(rows.getValue()).containsExactly(
                new LabService.Row("", "Emoglobina", "Emoglobina", "14,2", "g/dL", "13,5", "17,5", false));
    }
}
