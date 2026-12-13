package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.thymeleaf.context.WebContext;

import app.myono.dto.MedicalReport;
import app.myono.dto.ReportDraft;
import app.myono.model.BodyArea;
import app.myono.repository.MedicalReportRepository;
import app.myono.service.MedicalReportService;
import app.myono.service.MedicalPaperReader;

/**
 * «Referti» (20/11): la pagina per zona, il foglio per leggere, il foglio «Controlla cosa ho letto» e la pagina di un referto si
 * rendono interi con i messaggi veri. Rese e non lette: un'espressione sbagliata ferma Thymeleaf a metà pagina con uno
 * stato 200 (src/main/resources/templates/CLAUDE.md).
 */
class TheReportPagesRenderTest {

    private static final UUID MRI = UUID.randomUUID();
    private static final UUID VISIT = UUID.randomUUID();
    private static final LocalDate DAY = LocalDate.of(2026, 11, 16);
    private static final String BODY = "NOTIZIE CLINICHE: algie atraumatiche\n\nREFERTO: verosimili esiti di meniscectomia.";

    private static MedicalReport report(UUID id, String name, MedicalReport.Kind kind, BodyArea area, BodyArea.Side side,
            LocalDate on, String center, String explanation) {
        return new MedicalReport(id, name, kind, area, side, on, null, center, BODY, explanation,
                explanation == null ? null : Instant.parse("2026-11-20T09:00:00Z"), Instant.parse("2026-11-19T09:00:00Z"));
    }

    private static MedicalReportService.Overview overview(boolean consent) {
        return new MedicalReportService.Overview(List.of(
                new MedicalReportService.Group("Ginocchio destro", List.of(
                        report(MRI, "RM ginocchio destro", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT, DAY,
                                "CDS Genova Multedo", null),
                        report(VISIT, "Visita ortopedica", MedicalReport.Kind.VISIT, BodyArea.KNEE, BodyArea.Side.RIGHT,
                                LocalDate.of(2026, 10, 2), null, null))),
                new MedicalReportService.Group("Spalla sinistra", List.of(
                        report(UUID.randomUUID(), "RM spalla sinistra", MedicalReport.Kind.MRI, BodyArea.SHOULDER,
                                BodyArea.Side.LEFT, LocalDate.of(2026, 6, 9), null, null)))), consent, 3,
                consent ? Instant.parse("2026-11-24T10:00:00Z") : null);
    }

    private static final List<MedicalReportService.AreaOption> AREAS = List.of(
            new MedicalReportService.AreaOption("KNEE", "Ginocchio"), new MedicalReportService.AreaOption("SHOULDER", "Spalla"));

    private static void sheetModel(WebContext model, String open, ReportDraft draft, UUID id) {
        model.setVariable("reportToday", "2026-11-20");
        model.setVariable("reportAreas", AREAS);
        model.setVariable("openSheet", open);
        model.setVariable("reportSheet", draft);
        model.setVariable("reportSheetId", id);
        model.setVariable("reportSheetAction", id == null ? "/referti" : "/referti/" + id + "/modifica");
        model.setVariable("reportSheetBack", id == null ? "/referti" : "/referti/" + id);
    }

    private static String index(boolean consent, String open, ReportDraft draft, Consumer<WebContext> extra) {
        return TheConsentsPageTest.render("reports/index", Set.of("main"), model -> {
            model.setVariable("overview", overview(consent));
            model.setVariable("reportScanAvailable", true);
            model.setVariable("reportMaxPages", MedicalPaperReader.MAX_PAGES);
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
            sheetModel(model, open, draft, null);
            extra.accept(model);
        });
    }

    @Test
    @DisplayName("la pagina: una sezione per zona con i suoi referti, il più recente per primo, e se il coach li vede")
    void theReportsAreGroupedByZone() {
        String html = index(true, null, null, model -> { });

        assertThat(html.strip()).endsWith("</main>");
        assertThat(html).contains(">Referti<").contains("Carica foto o screenshot")
                .contains("href=\"/referti?carica=true#carica\"")
                .contains("Ginocchio destro").contains("2 referti").contains("Spalla sinistra").contains("1 referto")
                .contains("href=\"/referti/" + MRI + "\"").contains(">RM ginocchio destro<")
                .contains("16/11/2026 · Risonanza magnetica · CDS Genova Multedo").contains("02/10/2026 · Visita");
        assertThat(html.indexOf("Ginocchio destro")).isLessThan(html.indexOf("Spalla sinistra"));
        assertThat(html.indexOf("RM ginocchio destro")).as("il più recente per primo").isLessThan(html.indexOf("Visita ortopedica"));
        assertThat(html).as("acceso: il coach ne tiene conto; l'interruttore sta in «I tuoi consensi», non qui")
                .contains("Il coach ne tiene conto").doesNotContain("sempre conto").doesNotContain("role=\"switch\"")
                .doesNotContain("consenso ai referti è spento");
        // 29/11, revisione: con il consenso spento la pagina diceva ancora «il coach ne tiene sempre conto».
        assertThat(index(false, null, null, model -> { })).as("spento, con dei referti salvati: lo dice e porta dove si riaccende")
                .contains("Il consenso ai referti è spento").contains("href=\"/consensi?consenso=referti#consenso-referti\"")
                .doesNotContain("Il coach ne tiene conto");
    }

    @Test
    @DisplayName("il foglio per leggere: le foto, il costo, la privacy, e la casella del consenso solo la prima volta")
    void theUploadSheet() {
        String first = index(false, "carica", null, model -> { });
        assertThat(first).contains("id=\"carica\"").contains("name=\"photo\"").contains("name=\"consenso\"")
                .contains("Accetto che Myono legga i miei referti medici")
                .contains("nome, codice fiscale e data di nascita del foglio no");
        String later = index(true, "carica", null, model -> { });
        assertThat(later).contains("id=\"carica\"").doesNotContain("name=\"consenso\"");
        // Con il consenso già dato, al posto della casella il giorno e dove si gestisce (29/11, Luca sceglie la riga).
        assertThat(later).contains("Hai dato il consenso ai referti il 24/11/2026.")
                .containsPattern("<a href=\"/consensi\">Lo gestisci da «I tuoi consensi».</a>");
        assertThat(first).doesNotContain("Hai dato il consenso ai referti");
        // Dal 29/11 il foglio dice solo i referti (Luca: «il titolo [...] non deve scrivere analisi»); la lettura resta una.
        assertThat(first).as("il titolo dice i referti").contains("Carica i referti").doesNotContain("Carica referti o analisi")
                .contains("action=\"/referti/leggi\"");
        // Un rifiuto dice il motivo vero (DA-FARE §107 punto 8): cosa c'è nella foto, non «una foto più luminosa».
        String refused = index(true, "carica", null, model -> model.setVariable("reportScanError", "paper.scan.error.seen.FOOD"));
        assertThat(refused).contains("Nella foto c&#39;è del cibo, non un referto né delle analisi")
                .contains("Le foto vanno scelte di nuovo");
    }

    @Test
    @DisplayName("il foglio «Controlla cosa ho letto»: nome, tipo, zona, lato, date, centro e testo da correggere")
    void theCheckSheet() {
        ReportDraft draft = new ReportDraft("RM ginocchio destro", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT,
                DAY, LocalDate.of(2026, 11, 18), "CDS Genova Multedo", BODY);
        String html = index(true, "controlla", draft, model -> { });

        assertThat(html).contains("id=\"controlla\"").contains("action=\"/referti\"")
                .contains("Non conservo nome, codice fiscale e data di nascita del foglio")
                .contains("value=\"RM ginocchio destro\"").contains("value=\"CDS Genova Multedo\"")
                .contains("value=\"2026-11-16\"").contains("value=\"2026-11-18\"").contains("max=\"2026-11-20\"")
                .containsPattern("(?s)<option value=\"MRI\"\\s+selected[^>]*>\\s*Risonanza magnetica")
                .containsPattern("(?s)<option value=\"KNEE\"\\s+selected[^>]*>\\s*Ginocchio")
                .containsPattern("(?s)<option value=\"RIGHT\"\\s+selected[^>]*>\\s*Destro")
                .contains("NOTIZIE CLINICHE: algie atraumatiche").contains("Salva il referto");
        // Il caricamento è uno per analisi e referti (24/11): il foglio dice dove va il testo, e da dove arriva.
        assertThat(html).contains("Questo testo va in «Referti».").doesNotContain("Era un referto scritto");
        String moved = index(true, "controlla", draft, model -> model.setVariable("paperMoved", true));
        assertThat(moved).contains("Era un referto scritto, non una tabella di valori: lo salvo in «Referti».");
    }

    private static String page(MedicalReport report, ReportDraft sheet, String error) {
        return page(report, sheet, error, true);
    }

    private static String page(MedicalReport report, ReportDraft sheet, String error, boolean consentOn) {
        return TheConsentsPageTest.render("reports/report", Set.of("main"), model -> {
            model.setVariable("report", report);
            model.setVariable("zone", "Ginocchio destro");
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
            model.setVariable("reportExplainError", error);
            model.setVariable("reportConsentOn", consentOn);
            model.setVariable("coachNote", app.myono.service.CoachTopicPolicy.diagnosisNote(
                    app.myono.model.SupportedLanguage.ITALIAN));
            sheetModel(model, sheet == null ? null : "modifica", sheet, report.id());
        });
    }

    @Test
    @DisplayName("la pagina di un referto: il testo, «Spiegamelo in parole semplici», e nessun commento suo; spiegato, «di nuovo»")
    void theReportPage() {
        MedicalReport plain = report(MRI, "RM ginocchio destro", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT, DAY,
                "CDS Genova Multedo", null);
        String html = page(plain, null, null);

        assertThat(html.strip()).endsWith("</main>");
        assertThat(html).contains("RM ginocchio destro").contains("16/11/2026 · CDS Genova Multedo").contains("Referti · Ginocchio destro")
                .contains("action=\"/referti/" + MRI + "/spiega\"").contains("Spiegamelo in parole semplici")
                .contains("NOTIZIE CLINICHE: algie atraumatiche").contains("action=\"/referti/" + MRI + "/elimina\"")
                .contains("Il coach ne tiene conto").doesNotContain("In parole semplici</p>");

        MedicalReport explained = report(MRI, "RM ginocchio destro", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT, DAY,
                "CDS Genova Multedo", "<p>Il ginocchio porta i segni di un vecchio intervento.</p>");
        String again = page(explained, null, null);
        assertThat(again).contains("Spiegamelo di nuovo").contains("<p>Il ginocchio porta i segni di un vecchio intervento.</p>")
                .contains("Scritta il 20/11/2026 · si riscrive solo se lo chiedi").contains(">In parole semplici<");

        // La nota sotto la lettura del referto, sempre (01/12): una spiegazione scritta prima non la porta nel suo HTML, e
        // la pagina la mette; una scritta dopo ce l'ha già, e non si vede due volte. Senza spiegazione niente.
        assertThat(again.split("class=\"coach-note\"", -1)).as("una spiegazione di prima: la nota la mette la pagina").hasSize(2);
        assertThat(again).contains("A scopo puramente informativo. Ricorda che non sono un dispositivo medico");
        MedicalReport withTheNote = report(MRI, "RM ginocchio destro", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT,
                DAY, "CDS Genova Multedo", "<p>Il ginocchio porta i segni.</p>" + app.myono.service.CoachTopicPolicy
                        .noteParagraph(app.myono.model.SupportedLanguage.ITALIAN));
        assertThat(page(withTheNote, null, null).split("class=\"coach-note\"", -1)).as("una volta sola").hasSize(2);
        assertThat(html).doesNotContain("coach-note");

        assertThat(page(plain, null, "reports.explain.error.busy")).contains("Myono è occupato");

        // Con il consenso spento (29/11, revisione): niente «Spiegamelo», che rispondeva «Questo referto non c'è più», e la
        // frase che dice perché, con il collegamento a «I tuoi consensi».
        assertThat(page(plain, null, null, false)).contains("RM ginocchio destro").contains("Il consenso ai referti è spento")
                .contains("href=\"/consensi?consenso=referti#consenso-referti\"")
                .doesNotContain("/spiega\"").doesNotContain("Il coach ne tiene conto");
    }

    @Test
    @DisplayName("«Modifica» apre lo stesso foglio sul referto, con il suo indirizzo")
    void theEditSheet() {
        MedicalReport plain = report(MRI, "RM ginocchio destro", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT, DAY,
                "CDS Genova Multedo", null);
        String html = page(plain, new ReportDraft(plain.name(), plain.kind(), plain.area(), plain.side(), plain.takenOn(), null,
                plain.center(), plain.body()), null);

        assertThat(html).contains("id=\"controlla\"").contains("action=\"/referti/" + MRI + "/modifica\"")
                .contains("Modifica il referto").doesNotContain("Correggi quello che non torna");
    }

    @Test
    @DisplayName("collegato a un infortunio: il nome sulla pagina, e nel foglio la tendina con quello scelto")
    void theInjuryLink() {
        UUID injury = UUID.randomUUID();
        MedicalReport linked = new MedicalReport(MRI, "RM ginocchio destro", MedicalReport.Kind.MRI, BodyArea.KNEE,
                BodyArea.Side.RIGHT, DAY, null, null, BODY, null, null, Instant.parse("2026-11-19T09:00:00Z"), injury,
                "Menisco destro");
        ReportDraft draft = new ReportDraft(linked.name(), linked.kind(), linked.area(), linked.side(), linked.takenOn(), null,
                null, linked.body(), injury);
        List<MedicalReportRepository.InjuryChoice> choices = List.of(
                new MedicalReportRepository.InjuryChoice(injury, "Menisco destro", false),
                new MedicalReportRepository.InjuryChoice(UUID.randomUUID(), "Spalla vecchia", true));

        String html = TheConsentsPageTest.render("reports/report", Set.of("main"), model -> {
            model.setVariable("report", linked);
            model.setVariable("zone", "Ginocchio destro");
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
            model.setVariable("reportInjuries", choices);
            sheetModel(model, "modifica", draft, linked.id());
        });

        assertThat(html).containsPattern("Infortunio:\\s*<a href=\"/storico/infortuni\">Menisco destro</a>")
                .contains("Infortunio collegato")
                .containsPattern("<option value=\"" + injury + "\"\\s+selected=\"selected\">Menisco destro</option>")
                .contains("Spalla vecchia (guarito)");
        assertThat(page(report(MRI, "RM", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT, DAY, null, null), null, null))
                .doesNotContain("report-injury").doesNotContain("Infortunio collegato");
    }

    /** Il riepilogo di una seduta finita, reso con il frammento vero e la nota della pagina. */
    private static String summary(String aiSummary) {
        return TheConsentsPageTest.render("fragments/workout-tracker", Set.of("summaryBox"), model -> {
            model.setVariable("workout", new app.myono.dto.WorkoutSessionView(UUID.randomUUID(), "Forza A",
                    Instant.parse("2026-11-30T17:00:00Z"), Instant.parse("2026-11-30T18:00:00Z"), null, aiSummary, List.of(),
                    null, app.myono.model.SportType.STRENGTH, List.of()));
            model.setVariable("coachNote", app.myono.service.CoachTopicPolicy.diagnosisNote(
                    app.myono.model.SupportedLanguage.ITALIAN));
        });
    }

    @Test
    @DisplayName("il riepilogo di una seduta scritto prima del 01/12 riceve la nota dalla pagina, una volta sola")
    void anOldSessionSummaryHasTheNote() {
        assertThat(summary("<p>Buona seduta.</p>").split("class=\"coach-note\"", -1)).as("scritto prima").hasSize(2);
        assertThat(summary("<p>Buona seduta.</p>" + app.myono.service.CoachTopicPolicy.noteParagraph(
                app.myono.model.SupportedLanguage.ITALIAN)).split("class=\"coach-note\"", -1)).as("scritto dopo").hasSize(2);
        assertThat(summary(null)).as("senza riepilogo").doesNotContain("coach-note");
    }

    /**
     * A suspected C6 fracture left the condition at 100 (13/12): the reading names the injury, and the sheet starts with
     * «Segna come infortunio» ticked and the name written, both editable. A report already linked to an injury has no box.
     */
    @Test
    @DisplayName("«Segna come infortunio» spuntato con il nome letto, vuoto se non ne ha letto uno, assente se è già collegato")
    void theNewInjuryBox() {
        ReportDraft neck = new ReportDraft("Visita ortopedica cervicale", MedicalReport.Kind.VISIT, BodyArea.NECK,
                BodyArea.Side.NONE, DAY, null, null, BODY, null, "Sospetta infrazione C6");
        String ticked = index(true, "controlla", neck, model -> { });
        assertThat(ticked).containsPattern("name=\"newInjury\" value=\"true\"\\s+checked=\"checked\"")
                .contains("Segna come infortunio").contains("value=\"Sospetta infrazione C6\"")
                .contains("placeholder=\"La zona del referto\"");

        ReportDraft normal = new ReportDraft("RM ginocchio destro", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT,
                DAY, null, null, BODY);
        assertThat(index(true, "controlla", normal, model -> { })).contains("Segna come infortunio")
                .doesNotContainPattern("name=\"newInjury\" value=\"true\"\\s+checked");

        ReportDraft linked = new ReportDraft("RM", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT, DAY, null, null,
                BODY, UUID.randomUUID(), "Menisco");
        assertThat(index(true, "controlla", linked, model -> { })).doesNotContain("Segna come infortunio");
    }

    @Test
    @DisplayName("salvato con l'infortunio, la pagina del referto lo dice; con dieci aperti dice perché non c'è")
    void theReportSaysTheInjury() {
        MedicalReport plain = report(MRI, "RM ginocchio destro", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT, DAY,
                null, null);
        String opened = TheConsentsPageTest.render("reports/report", Set.of("main"), model -> {
            model.setVariable("report", plain);
            model.setVariable("zone", "Ginocchio destro");
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
            model.setVariable("reportInjury", "reports.injury.opened");
        });
        assertThat(opened).contains("Segnato anche come infortunio: condizione e sedute ne tengono conto.");
        String full = TheConsentsPageTest.render("reports/report", Set.of("main"), model -> {
            model.setVariable("report", plain);
            model.setVariable("zone", "Ginocchio destro");
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
            model.setVariable("reportInjury", "reports.injury.full");
        });
        assertThat(full).contains("ne hai già dieci aperti");
        assertThat(page(plain, null, null)).doesNotContain("Segnato anche come infortunio");
    }

    @Test
    @DisplayName("il modulo: spuntato apre l'infortunio con il nome scritto, o con la zona se è vuoto; non spuntato nessuno")
    void theFormSaysTheInjury() {
        assertThat(MedicalReportController.newInjuryOf(Map.of("newInjury", "true", "newInjuryName", " Sospetta  infrazione C6 ")))
                .isEqualTo("Sospetta infrazione C6");
        assertThat(MedicalReportController.newInjuryOf(Map.of("newInjury", "true"))).isEmpty();
        assertThat(MedicalReportController.newInjuryOf(Map.of("newInjuryName", "Sospetta infrazione C6"))).isNull();
        assertThat(MedicalReportController.newInjuryOf(Map.of("newInjury", "true", "newInjuryName", "x".repeat(500))))
                .hasSize(app.myono.dto.TextLimits.INJURY_NAME);
    }
}
