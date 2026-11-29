package app.myono.controller;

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

import app.myono.dto.AthleteNow;
import app.myono.dto.LabLine;
import app.myono.dto.LabReading;
import app.myono.dto.LabReportRow;
import app.myono.dto.LabTrendView;
import app.myono.model.LabAnalyte;
import app.myono.repository.LabRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.LabService;
import app.myono.service.MedicalPaperReader;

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
                low == null ? null : new BigDecimal(low), high == null ? null : new BigDecimal(high)),
                UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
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
            model.setVariable("labMaxPages", MedicalPaperReader.MAX_PAGES);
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
                // Dal 29/11 il foglio dice solo le analisi (Luca: «qua sto caricando solo analisi»).
                .containsPattern("<h2>Carica le analisi</h2>").doesNotContain("Carica referti o analisi")
                .contains("Fotografa le pagine delle analisi")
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
    @DisplayName("dato il consenso, al posto della casella il giorno e dove si gestisce")
    void theConsentIsAskedOnce() {
        String html = page(null, model -> model.setVariable("overview", overview(true)));
        assertThat(html).doesNotContain("name=\"consenso\"");
        // 29/11, Luca: con il consenso già dato una riga lo dice, invece di niente.
        assertThat(html).contains("Hai dato il consenso alle analisi il 21/10/2026.")
                .containsPattern("<a href=\"/consensi\">Lo gestisci da «I tuoi consensi».</a>");
    }

    /**
     * Il caricamento è uno per analisi e referti (24/11, DA-FARE §107 punto 7): il foglio dice dove vanno i valori prima
     * di salvarli, e che cosa è successo all'altra parte delle stesse foto.
     */
    @Test
    @DisplayName("il foglio dei valori letti dice dove vanno, se arrivano da «Referti», e se c'è anche un referto da controllare dopo")
    void theCheckSheetSaysWhereTheValuesGo() {
        var read = new LabService.Sheet("Analisi del 21/10/2026", "2026-10-21", "", List.of(
                new LabService.Row("ferritin", "Ferritina", "Ferritina", "28", "ng/mL", "30", "400", false)), 1, null);
        String plain = page("controlla", model -> model.setVariable("labSheet", read));
        assertThat(plain).contains("Questi valori vanno in «Le tue analisi».")
                .doesNotContain("Erano valori di analisi").doesNotContain("c&#39;è anche un referto scritto");

        String moved = page("controlla", model -> {
            model.setVariable("labSheet", read);
            model.setVariable("paperMoved", true);
            model.setVariable("paperAlso", true);
        });
        assertThat(moved).contains("Erano valori di analisi, non un referto scritto: li salvo in «Le tue analisi».")
                .contains("Nelle foto c&#39;è anche un referto scritto: lo controlli subito dopo aver salvato questi valori.");

        String second = page("controlla", model -> {
            model.setVariable("labSheet", read);
            model.setVariable("paperSecond", true);
        });
        assertThat(second).contains("Il referto è salvato. Ora i valori di analisi delle stesse foto.");

        var byHand = new LabService.Sheet("", "", "", List.of(), 0, null);
        assertThat(page("controlla", model -> model.setVariable("labSheet", byHand)))
                .as("scritto a mano non viene da una lettura: niente da dire").doesNotContain("Questi valori vanno in");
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
            model.setVariable("labLeftOut", 7);
        });
        String dialog = html.substring(html.indexOf("id=\"controlla\""));
        assertThat(dialog).contains("open=\"open\"").contains("Letti dalla foto · 2 valori")
                .contains("Controlla i valori").contains("Un valore non è un numero")
                .contains("name=\"reportName\" required value=\"Analisi del 21/10/2026\"")
                .contains("type=\"date\" name=\"takenOn\" required value=\"2026-10-21\" max=\"2026-10-25\"")
                .contains("value=\"Analisi Verona\"")
                .contains("name=\"value\" inputmode=\"decimal\" value=\"14,2\"")
                .containsPattern("name=\"drop\" value=\"1\"[^>]*checked")
                .as("gli esami sensibili lasciati fuori, contati e non nominati")
                .contains("7 esami li ho lasciati fuori: sostanze, infezioni, gravidanza, genetica e farmaci Myono non li tiene.")
                .as("la ferritina sotto al riferimento lo dice").contains("Fuori dal riferimento")
                .contains("Salva le analisi").contains("action=\"/analisi\"");
    }

    /**
     * La data che il referto non dice (25/10, Luca: «Ha sbagliato a leggere la data»): il foglio metteva oggi senza
     * dirlo, e la voce finiva in cima all'elenco. Ora il campo arriva vuoto, la frase dice di sceglierla dal calendario,
     * e una data letta dice da dove viene.
     */
    @Test
    @DisplayName("la data non letta arriva vuota con la frase del calendario; quella letta dice che viene dal referto")
    void theDateThatWasNotReadIsAsked() {
        var draft = new app.myono.dto.LabDraft(null, null, List.of(new app.myono.dto.LabLine("cortisol", "Cortisolo",
                new java.math.BigDecimal("1.0"), "ug/dl", new java.math.BigDecimal("3.7"),
                new java.math.BigDecimal("19.4"), "<")));
        var sheet = LabService.Sheet.of(draft, "Le mie analisi", Locale.ITALIAN);
        assertThat(sheet.takenOn()).as("niente oggi di nascosto").isEmpty();
        String missing = page("controlla", model -> model.setVariable("labSheet", sheet));
        assertThat(missing.substring(missing.indexOf("id=\"controlla\"")))
                .contains("type=\"date\" name=\"takenOn\" required value=\"\"")
                .contains("Non ho trovato la data sul referto: sceglila dal calendario.")
                .as("il cortisolo con il suo segno").contains("name=\"value\" inputmode=\"decimal\" value=\"&lt; 1\"");
        var read = LabService.Sheet.of(new app.myono.dto.LabDraft(DAY, null, draft.lines()), "Analisi del 21/10/2026",
                Locale.ITALIAN);
        String found = page("controlla", model -> model.setVariable("labSheet", read));
        assertThat(found).contains("Letta dal referto: controlla che sia il giorno del prelievo.")
                .doesNotContain("sceglila dal calendario");
    }

    @Test
    @DisplayName("la pagina di una voce: il nome con la penna, i valori per gruppo con minimo e massimo, e «Elimina»")
    void theReportPageRenders() {
        var report = new LabService.Report(new LabReportRow(REPORT, "Check-up autunno", DAY, "Analisi Verona", 3, 2,
                "Dopo la maratona.\nStanco."),
                List.of(new LabService.Group(LabAnalyte.Category.IRON,
                                List.of(reading("ferritin", "Ferritina", "28", "ng/mL", "30", "400", DAY))),
                        new LabService.Group(LabAnalyte.Category.LIPIDS,
                                List.of(reading("cholesterol", "Colesterolo totale", "212", "mg/dL", null, "200", DAY))),
                        new LabService.Group(LabAnalyte.Category.OTHER,
                                List.of(reading("x-omocisteina", "Omocisteina", "11.2", "µmol/L", null, null, DAY)))));
        String html = TheConsentsPageTest.render("labs/report", Set.of("main"), model -> {
            model.setVariable("report", report);
            model.setVariable("openSheet", "modifica");
            model.setVariable("labSaved", 3L);
            model.setVariable("labToday", "2026-10-25");
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        });
        assertThat(html.strip()).endsWith("</main>");
        assertThat(html).contains(">Check-up autunno<").contains("21/10/2026 · Analisi Verona")
                .contains("href=\"/analisi/referto/" + REPORT + "?modifica=true#modifica\"")
                .contains("Salvati: 3 valori.")
                .contains(">Ferro<").contains(">Grassi nel sangue<").contains(">Altri esami<")
                .as("minimo e massimo, o quello che c'è, prima del giudizio")
                .containsPattern("lab-flag\">Min 30 · Max 400 · basso<")
                .containsPattern("lab-flag\">Max 200 · alto<")
                .contains(">senza riferimento<")
                .contains("href=\"/analisi/ferritin\"")
                .as("il cestino in testata, con la conferma; niente bottone in fondo")
                .containsPattern("action=\"/analisi/referto/" + REPORT + "/elimina\">\\s*<button class=\"orb-x lab-erase\"")
                .contains("data-confirm=").doesNotContain("class=\"lab-delete\"")
                .as("la penna di ogni valore").contains("valore=" + UUID.nameUUIDFromBytes(
                        "Ferritina".getBytes(java.nio.charset.StandardCharsets.UTF_8)) + "#valore");
        String edit = html.substring(html.indexOf("id=\"modifica\""));
        assertThat(edit).contains("open=\"open\"").contains("action=\"/analisi/referto/" + REPORT + "/modifica\"")
                .contains("name=\"name\" required value=\"Check-up autunno\"")
                .as("la data dal calendario").contains("type=\"date\" name=\"takenOn\" required value=\"2026-10-21\" max=\"2026-10-25\"")
                .contains("value=\"Analisi Verona\"")
                .as("gli appunti nel foglio, con il loro limite").containsPattern("<textarea name=\"notes\" rows=\"4\"[^>]*"
                        + "maxlength=\"" + app.myono.dto.TextLimits.LAB_NOTES + "\">Dopo la maratona.\nStanco.</textarea>");
        assertThat(html).as("e nella pagina, sotto alla data").contains("class=\"card lab-notes\"")
                .contains(">Dopo la maratona.\nStanco.<");
    }

    @Test
    @DisplayName("la penna di un valore: il foglio con il risultato e il suo segno, il riferimento, ed «Elimina questo valore»")
    void aValueOpensItsSheet() {
        LabReading vitamin = new LabReading(REPORT, DAY, null, new LabLine("cortisol", "CORTISOLO", new BigDecimal("1"),
                "ug/dl", new BigDecimal("3.7"), new BigDecimal("19.4"), "<"), UUID.randomUUID());
        var report = new LabService.Report(new LabReportRow(REPORT, "Check-up autunno", DAY, null, 1, 1),
                List.of(new LabService.Group(LabAnalyte.Category.HORMONES, List.of(vitamin))));
        String html = TheConsentsPageTest.render("labs/report", Set.of("main"), model -> {
            model.setVariable("report", report);
            model.setVariable("openSheet", "valore");
            model.setVariable("labValue", vitamin);
            model.setVariable("labValueRow", LabService.Row.of(vitamin.line(), Locale.ITALIAN));
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        });
        assertThat(html.strip()).endsWith("</main>");
        String sheet = html.substring(html.indexOf("id=\"valore\""));
        assertThat(sheet).contains("open=\"open\"")
                .contains("action=\"/analisi/referto/" + REPORT + "/valore/" + vitamin.id() + "\"")
                .contains("name=\"value\" inputmode=\"decimal\" required value=\"&lt; 1\"")
                .contains("value=\"3,7\"").contains("value=\"19,4\"")
                .contains("form=\"valore-elimina\"").contains("Elimina questo valore")
                .contains("id=\"valore-elimina\" method=\"post\" hidden")
                .contains("action=\"/analisi/referto/" + REPORT + "/valore/" + vitamin.id() + "/elimina\"");
        assertThat(html).as("il cortisolo con il suo segno, basso").contains("&lt; 1");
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
            model.setVariable("labSteps", new LabService.Steps(new LabService.Step("ferritin", "Ferritina sierica"),
                    new LabService.Step("hematocrit", "Ematocrito (HCT)")));
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        });
        assertThat(html).as("l'esame prima e quello dopo, in alto, con il gesto e senza passo per «Indietro»")
                .containsPattern("class=\"lab-step is-prev\" data-lab-step=\"prev\" data-back-replaces\\s+href=\"/analisi/ferritin\"")
                .contains(">Ferritina sierica<")
                .containsPattern("class=\"lab-step is-next\" data-lab-step=\"next\" data-back-replaces\\s+href=\"/analisi/hematocrit\"")
                .contains(">Ematocrito (HCT)<");
        assertThat(html.strip()).endsWith("</main>");
        assertThat(html).contains("Ferritina").contains("Riferimento del laboratorio: 30–400 ng/mL")
                .contains("class=\"lab-band\"").contains("class=\"lab-band-edge\"")
                .contains("trend-dot is-last is-out").contains("−17").contains("ng/mL, sul prelievo prima")
                .contains("Min 30 · Max 400 · basso")
                .contains("href=\"/analisi/referto/" + REPORT + "\"")
                .doesNotContain("convertiti").doesNotContain("Sulla curva");
        assertThat(html).as("il dito (22/11): il contenitore, il fumetto, il grafico che prende il fuoco, la riga e il punto acceso, i punti")
                .contains("data-chart-touch").contains("class=\"chart-bubble\"").contains("tabindex=\"0\"")
                .contains("class=\"chart-guide\"").contains("class=\"chart-hit\"").contains("<ol class=\"chart-points\" hidden>")
                .as("tre prelievi, tre punti, con la data, il valore e il giudizio")
                .containsPattern("(?s)<ol class=\"chart-points\" hidden>(.*?<li data-x){3}")
                .contains("<span data-value>28 ng/mL</span>").contains("<span data-sub>basso</span>");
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
            model.setVariable("labMaxPages", MedicalPaperReader.MAX_PAGES);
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
        // Il foglio solo, fino alla sua chiusura: dopo c'è «Modifica», che il nome e la data li ha.
        String check = html.substring(html.indexOf("id=\"controlla\""));
        check = check.substring(0, check.indexOf("</dialog>"));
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
     * grafico, perché?»): giugno si converte e va sulla curva, e la carta dei convertiti dice il numero del referto e
     * quello sulla curva. Uno che non si sa convertire va fra le misure diverse, con la frase che dice che sta lì.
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
                .contains("Convertiti in nmol/L")
                .contains(">10/06/2026<").contains("3,61 ng/mL → 12,52 nmol/L")
                .contains(">10/01/2026<").contains("Misure diverse, fuori dal grafico")
                .contains("Un’unità che non so convertire")
                .contains("1 misura diversa non è sulla curva: la trovi in fondo.");
    }

    @Test
    @DisplayName("«I tuoi consensi»: le analisi con il loro interruttore, e mai concesse il pop-up del primo consenso")
    void theConsentsPageHasTheLabs() {
        String given = TheConsentsPageTest.render("user/consents", Set.of("main"), model -> {
            model.setVariable("rows", List.of());
            model.setVariable("back", "/connections#salute");
            model.setVariable("policyVersion", "1.24");
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
            model.setVariable("labConsent", new LabRepository.Consent(Instant.parse("2026-10-21T08:00:00Z"), null));
        });
        assertThat(given).contains(">Analisi<").contains("Concesso il 21/10/2026")
                .containsPattern("action=\"/analisi/coach\"[\\s\\S]*?name=\"acceso\" value=\"false\"[\\s\\S]*?aria-checked=\"true\"")
                .doesNotContain("/analisi/ritira");
        String none = TheConsentsPageTest.render("user/consents", Set.of("main"), model -> {
            model.setVariable("rows", List.of());
            model.setVariable("back", "/connections#salute");
            model.setVariable("policyVersion", "1.24");
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        });
        String labs = none.substring(none.indexOf("id=\"consensi-analisi-referti\""));
        labs = labs.substring(0, labs.indexOf("id=\"consenso-referti\"")) + labs.substring(labs.indexOf("id=\"consenso-chiedi-analisi\""));
        assertThat(labs).as("mai concesso: si tocca come le letture del telefono, e apre il suo pop-up (29/11)")
                .contains("Non ancora concesso: tocca per accenderlo")
                .containsPattern("<a class=\"consent-switch\"\\s+role=\"switch\"\\s+aria-checked=\"false\"\\s+"
                        + "href=\"/consensi\\?consenso=analisi#consenso-chiedi-analisi\"\\s+data-consent-first\\s+"
                        + "data-consent-dialog=\"consenso-chiedi-analisi\"")
                .doesNotContain("is-locked").doesNotContain("action=\"/analisi/coach\"");
        String dialog = labs.substring(labs.indexOf("id=\"consenso-chiedi-analisi\""));
        dialog = dialog.substring(0, dialog.indexOf("</dialog>"));
        assertThat(dialog).as("il testo della casella del foglio, che è quello a cui si dice sì")
                .contains("Acconsento che Myono legga le foto delle mie analisi")
                .contains("action=\"/analisi/consenso\"").contains("data-consent-first-cancel").contains("href=\"/privacy-policy\"")
                .as("chiuso finché non lo si tocca").doesNotContain("open=");
        String asked = TheConsentsPageTest.render("user/consents", Set.of("main"), model -> {
            model.setVariable("rows", List.of());
            model.setVariable("back", "/connections#salute");
            model.setVariable("policyVersion", "1.24");
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
            model.setVariable("asking", "analisi");
        });
        assertThat(asked).as("senza script l'indirizzo lo fa disegnare aperto")
                .containsPattern("id=\"consenso-chiedi-analisi\"\\s+open=\"open\"");
        assertThat(given).as("con il consenso dato non c'è il pop-up").doesNotContain("consenso-chiedi-analisi");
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
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "A", app.myono.model.Role.USER));
        CurrentAthlete now = mock(CurrentAthlete.class);
        when(now.now()).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(2026, 10, 25),
                java.time.LocalTime.of(10, 0)));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new LabController(labs, mock(MedicalPaperReader.class),
                mock(PaperUpload.class), mock(PhotoUploadLimit.class), mock(PhotoIntake.class), current, now)).build();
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
